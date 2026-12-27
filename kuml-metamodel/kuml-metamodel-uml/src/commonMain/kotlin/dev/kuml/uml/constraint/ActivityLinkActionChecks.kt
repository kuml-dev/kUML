package dev.kuml.uml.constraint

import dev.kuml.core.model.KumlElement
import dev.kuml.uml.UmlActivityNode
import dev.kuml.uml.UmlActivityNodeKind
import dev.kuml.uml.UmlAssociation
import dev.kuml.uml.UmlClassifier
import dev.kuml.uml.UmlLinkEndData
import dev.kuml.uml.UmlPin
import dev.kuml.uml.UmlPinDirection
import dev.kuml.uml.isAssociationAction
import dev.kuml.uml.resolveEnd

/**
 * Checks for the link actions of wave D6 (UML 2.5.1, link actions): read link, create link, destroy link and clear
 * association. The association and its ends are named, not referenced; they are resolved against the associations of the
 * same model where possible. kUML association ends know neither `isOrdered` nor `isUnique`, so no rule demands `insertAt` or
 * `destroyAt` for an end.
 *
 * Errors:
 *  - `KUML-UML-E081`: the association name is missing, blank or longer than [UmlActivityNode.MAX_EVENT_TEXT_CHARS]; link data
 *    on a node of another kind or on a clear association; a blank, repeated or too many ([UmlLinkEndData.MAX_PER_ACTION]) ends;
 *    an end named `result` on a read link; a flag on the wrong kind; a position pin on a read link; with a resolved
 *    association: an end that does not exist, or that two entries name, or a set of ends that differs from its two ends.
 *  - `KUML-UML-E082`: wrong pin set (an end value pin that is no input pin of the action, an input pin that belongs to no end,
 *    a read link without exactly one open end and one output pin `result`, output pins on a create, destroy or clear action,
 *    clear without exactly one input pin `object`), a multiplicity other than 1..1, or a type that differs from the classifier
 *    of the end (only if the association is resolved and both are set).
 *  - `KUML-UML-E083`: a position pin (`insertAt` or `destroyAt`) that is no input pin of the action or not typed `UnlimitedNatural`.
 *
 * Warnings:
 *  - `KUML-UML-W040`: the association cannot be resolved in the model (missing, or the name is not unique); only the structure was checked.
 *  - `KUML-UML-W041`: the resolved association has an end with qualifiers; qualifier values are not supported.
 *  - `KUML-UML-W042`: a create link end with `isReplaceAll` and a position pin (the pin is ignored).
 *
 * Messages name IDs only, shortened.
 */
public object ActivityLinkActionChecks {
    public const val LINK_REFERENCE_INVALID: String = "KUML-UML-E081"
    public const val LINK_PINS_INVALID: String = "KUML-UML-E082"
    public const val LINK_POSITION_INVALID: String = "KUML-UML-E083"
    public const val LINK_UNRESOLVED: String = "KUML-UML-W040"
    public const val LINK_QUALIFIER_UNSUPPORTED: String = "KUML-UML-W041"
    public const val LINK_INSERT_IGNORED: String = "KUML-UML-W042"

    private const val MAX_NAME = 80
    private const val UNLIMITED_NATURAL = "UnlimitedNatural"
    private const val PIN_OBJECT = "object"
    private const val PIN_RESULT = "result"

    /** Runs on a flattened element list. */
    public fun check(flat: List<KumlElement>): List<UmlReferenceFinding> {
        val nodes =
            flat.filterIsInstance<UmlActivityNode>().filter {
                it.kind.isAssociationAction || it.associationName != null || it.linkEnds.isNotEmpty()
            }
        if (nodes.isEmpty()) return emptyList()
        val associations = flat.filterIsInstance<UmlAssociation>().filter { !it.name.isNullOrBlank() }.groupBy { it.name }
        val classifierNames = flat.filterIsInstance<UmlClassifier>().associate { it.id to it.name }
        val errors = mutableListOf<UmlReferenceFinding>()
        val warnings = mutableListOf<UmlReferenceFinding>()
        val sink =
            Sink(
                error = { code, subject, message ->
                    errors +=
                        UmlReferenceFinding(code = code, subjectId = subject, message = message, isError = true)
                },
                warn = { code, subject, message ->
                    warnings +=
                        UmlReferenceFinding(code = code, subjectId = subject, message = message, isError = false)
                },
            )
        for (n in nodes) {
            val id = n.id.take(MAX_NAME)
            if (!n.kind.isAssociationAction) {
                sink.error(LINK_REFERENCE_INVALID, n.id, "Node '$id' has link data, but is no association action.")
                continue
            }
            val association = checkReference(node = n, id = id, associations = associations, sink = sink)
            val ends = checkEnds(node = n, id = id, association = association, classifierNames = classifierNames, sink = sink)
            val endClassifiers = association?.ends?.mapNotNull { classifierNames[it.typeId] }.orEmpty()
            checkPins(node = n, id = id, ends = ends, endClassifiers = endClassifiers, sink = sink)
        }
        return UmlReferenceChecks.capped(findings = errors, code = LINK_REFERENCE_INVALID) +
            UmlReferenceChecks.capped(findings = warnings, code = LINK_UNRESOLVED)
    }

    private class Sink(
        val error: (String, String, String) -> Unit,
        val warn: (String, String, String) -> Unit,
    )

    /** An end of a link action with the classifier name its association end resolves to (`null` if unresolved). */
    private class ResolvedEnd(
        val data: UmlLinkEndData,
        val classifier: String?,
    )

    private fun checkReference(
        node: UmlActivityNode,
        id: String,
        associations: Map<String?, List<UmlAssociation>>,
        sink: Sink,
    ): UmlAssociation? {
        val name = node.associationName
        val max = UmlActivityNode.MAX_EVENT_TEXT_CHARS
        if (name.isNullOrBlank()) {
            sink.error(LINK_REFERENCE_INVALID, node.id, "Association action '$id' names no association.")
            return null
        }
        if (name.length > max) {
            sink.error(LINK_REFERENCE_INVALID, node.id, "Association action '$id' has an association name longer than $max characters.")
            return null
        }
        val found = associations[name.trim()].orEmpty()
        if (found.size != 1) {
            val why = if (found.isEmpty()) "is not in the model" else "is not unique in the model"
            sink.warn(
                LINK_UNRESOLVED,
                node.id,
                "Association '${name.take(MAX_NAME)}' of action '$id' $why; only the structure was checked.",
            )
            return null
        }
        return found.single()
    }

    private fun checkEnds(
        node: UmlActivityNode,
        id: String,
        association: UmlAssociation?,
        classifierNames: Map<String, String>,
        sink: Sink,
    ): List<ResolvedEnd> {
        val kind = node.kind
        val ends = node.linkEnds
        if (kind == UmlActivityNodeKind.CLEAR_ASSOCIATION) {
            if (ends.isNotEmpty()) sink.error(LINK_REFERENCE_INVALID, node.id, "Clear association action '$id' must have no link ends.")
            return emptyList()
        }
        if (ends.size > UmlLinkEndData.MAX_PER_ACTION) {
            sink.error(LINK_REFERENCE_INVALID, node.id, "Link action '$id' has more than ${UmlLinkEndData.MAX_PER_ACTION} ends.")
            return emptyList()
        }
        val max = UmlActivityNode.MAX_EVENT_TEXT_CHARS
        val seen = mutableSetOf<String>()
        for (end in ends) {
            val label = end.endName.take(MAX_NAME)
            when {
                end.endName.isBlank() || end.endName.length > max ->
                    sink.error(
                        LINK_REFERENCE_INVALID,
                        node.id,
                        "Link action '$id' has an end name that is blank or longer than $max characters.",
                    )
                !seen.add(end.endName) -> sink.error(LINK_REFERENCE_INVALID, node.id, "Link action '$id' names the end '$label' twice.")
            }
            if (kind == UmlActivityNodeKind.READ_LINK && end.endName == PIN_RESULT) {
                sink.error(
                    LINK_REFERENCE_INVALID,
                    node.id,
                    "Read link action '$id' has an end named '$PIN_RESULT', the name of its output pin.",
                )
            }
            if (kind == UmlActivityNodeKind.READ_LINK && end.positionPinId != null) {
                sink.error(LINK_REFERENCE_INVALID, node.id, "Read link action '$id' has a position pin at the end '$label'.")
            }
            if (end.isReplaceAll && kind != UmlActivityNodeKind.CREATE_LINK) {
                sink.error(
                    LINK_REFERENCE_INVALID,
                    node.id,
                    "End '$label' of '$id' has isReplaceAll, but the action is no create link action.",
                )
            }
            if (end.isDestroyDuplicates && kind != UmlActivityNodeKind.DESTROY_LINK) {
                sink.error(
                    LINK_REFERENCE_INVALID,
                    node.id,
                    "End '$label' of '$id' has isDestroyDuplicates, but the action is no destroy link action.",
                )
            }
            if (end.isReplaceAll && end.positionPinId != null) {
                sink.warn(LINK_INSERT_IGNORED, node.id, "End '$label' of '$id' has a position pin, which isReplaceAll ignores.")
            }
        }
        if (association == null) return ends.map { ResolvedEnd(data = it, classifier = null) }
        return resolve(node = node, id = id, association = association, classifierNames = classifierNames, sink = sink)
    }

    private fun resolve(
        node: UmlActivityNode,
        id: String,
        association: UmlAssociation,
        classifierNames: Map<String, String>,
        sink: Sink,
    ): List<ResolvedEnd> {
        val resolved = mutableListOf<ResolvedEnd>()
        val used = mutableSetOf<Int>()
        for (end in node.linkEnds) {
            val member = association.resolveEnd(endName = end.endName, classifierNamesById = classifierNames)
            val index = association.ends.indexOfFirst { it === member }
            if (member == null) {
                sink.error(
                    LINK_REFERENCE_INVALID,
                    node.id,
                    "End '${end.endName.take(MAX_NAME)}' of action '$id' matches no single end of the association.",
                )
                resolved += ResolvedEnd(data = end, classifier = null)
                continue
            }
            if (!used.add(index)) {
                sink.error(LINK_REFERENCE_INVALID, node.id, "Two ends of action '$id' name the same end of the association.")
            }
            if (member.qualifiers.isNotEmpty()) {
                sink.warn(
                    LINK_QUALIFIER_UNSUPPORTED,
                    node.id,
                    "An end of the association of action '$id' has qualifiers; qualifier values are not supported.",
                )
            }
            resolved += ResolvedEnd(data = end, classifier = classifierNames[member.typeId])
        }
        if (node.linkEnds.size != association.ends.size) {
            sink.error(
                LINK_REFERENCE_INVALID,
                node.id,
                "Link action '$id' has ${node.linkEnds.size} ends, but the association has ${association.ends.size}.",
            )
        }
        return resolved
    }

    private fun checkPins(
        node: UmlActivityNode,
        id: String,
        ends: List<ResolvedEnd>,
        endClassifiers: List<String>,
        sink: Sink,
    ) {
        val pins = node.pins
        if (pins.size > UmlPin.MAX_PER_ACTION) {
            sink.error(LINK_PINS_INVALID, node.id, "Link action '$id' has more than ${UmlPin.MAX_PER_ACTION} pins.")
            return
        }
        val inputs = pins.filter { it.direction == UmlPinDirection.IN }
        val outputs = pins.filter { it.direction == UmlPinDirection.OUT }
        val claimed = mutableSetOf<String>()
        if (node.kind == UmlActivityNodeKind.CLEAR_ASSOCIATION) {
            checkClear(node = node, id = id, inputs = inputs, outputs = outputs, endClassifiers = endClassifiers, sink = sink)
            return
        }
        for (end in ends) {
            val label = end.data.endName.take(MAX_NAME)
            val valueId = end.data.valuePinId
            if (valueId == null) {
                if (node.kind != UmlActivityNodeKind.READ_LINK) {
                    sink.error(LINK_PINS_INVALID, node.id, "End '$label' of '$id' has no value pin.")
                }
            } else {
                val pin = inputs.firstOrNull { it.id == valueId }
                if (pin == null || !claimed.add(valueId)) {
                    sink.error(
                        LINK_PINS_INVALID,
                        node.id,
                        "The value pin of end '$label' of '$id' is no input pin of the action, or used twice.",
                    )
                } else {
                    checkValuePin(pin = pin, end = end, id = id, node = node, sink = sink)
                }
            }
            end.data.positionPinId?.let { positionId ->
                val pin = inputs.firstOrNull { it.id == positionId }
                if (pin == null || !claimed.add(positionId)) {
                    sink.error(
                        LINK_POSITION_INVALID,
                        node.id,
                        "The position pin of end '$label' of '$id' is no input pin of the action, or used twice.",
                    )
                } else if (pin.type != UNLIMITED_NATURAL) {
                    sink.error(
                        LINK_POSITION_INVALID,
                        node.id,
                        "The position pin of end '$label' of '$id' must be typed $UNLIMITED_NATURAL.",
                    )
                }
            }
        }
        if (inputs.any { it.id !in claimed }) {
            sink.error(LINK_PINS_INVALID, node.id, "Link action '$id' has an input pin that belongs to no end.")
        }
        if (node.kind == UmlActivityNodeKind.READ_LINK) {
            val open = ends.filter { it.data.valuePinId == null }
            if (open.size != 1) sink.error(LINK_PINS_INVALID, node.id, "Read link action '$id' needs exactly one open end.")
            val result = outputs.singleOrNull { it.name == PIN_RESULT }
            if (outputs.size != 1 || result == null) {
                sink.error(LINK_PINS_INVALID, node.id, "Read link action '$id' needs exactly one output pin '$PIN_RESULT'.")
            } else {
                val expected = open.singleOrNull()?.classifier
                val type = result.type
                if (!type.isNullOrBlank() && !expected.isNullOrBlank() && type != expected) {
                    sink.error(
                        LINK_PINS_INVALID,
                        node.id,
                        "Pin '$PIN_RESULT' of '$id' is typed '${type.take(MAX_NAME)}', but the open end is '${expected.take(MAX_NAME)}'.",
                    )
                }
            }
        } else if (outputs.isNotEmpty()) {
            sink.error(LINK_PINS_INVALID, node.id, "Link action '$id' (${node.kind}) must have no output pin.")
        }
    }

    private fun checkValuePin(
        pin: UmlPin,
        end: ResolvedEnd,
        id: String,
        node: UmlActivityNode,
        sink: Sink,
    ) {
        if (!PinMultiplicityText.isExactlyOne(pin.multiplicity)) {
            sink.error(LINK_PINS_INVALID, node.id, "Pin '${pin.name.take(MAX_NAME)}' of link action '$id' must have multiplicity 1..1.")
        }
        val type = pin.type
        val expected = end.classifier
        if (!type.isNullOrBlank() && !expected.isNullOrBlank() && type != expected) {
            sink.error(
                LINK_PINS_INVALID,
                node.id,
                "Pin '${pin.name.take(MAX_NAME)}' of '$id' is typed '${type.take(MAX_NAME)}', but its end is '${expected.take(MAX_NAME)}'.",
            )
        }
    }

    private fun checkClear(
        node: UmlActivityNode,
        id: String,
        inputs: List<UmlPin>,
        outputs: List<UmlPin>,
        endClassifiers: List<String>,
        sink: Sink,
    ) {
        val obj = inputs.singleOrNull { it.name == PIN_OBJECT }
        if (inputs.size != 1 || obj == null || outputs.isNotEmpty()) {
            sink.error(
                LINK_PINS_INVALID,
                node.id,
                "Clear association action '$id' needs exactly one input pin '$PIN_OBJECT' and no other pin.",
            )
            return
        }
        if (!PinMultiplicityText.isExactlyOne(obj.multiplicity)) {
            sink.error(LINK_PINS_INVALID, node.id, "Pin '$PIN_OBJECT' of '$id' must have multiplicity 1..1.")
        }
        val type = obj.type
        if (!type.isNullOrBlank() && endClassifiers.isNotEmpty() && type !in endClassifiers) {
            sink.error(
                LINK_PINS_INVALID,
                node.id,
                "Pin '$PIN_OBJECT' of '$id' is typed '${type.take(MAX_NAME)}', which is no classifier of an end of the association.",
            )
        }
    }
}
