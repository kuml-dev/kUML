package dev.kuml.uml.constraint

import dev.kuml.core.model.KumlElement
import dev.kuml.uml.UmlActivityNode
import dev.kuml.uml.UmlActivityNodeKind
import dev.kuml.uml.UmlClass
import dev.kuml.uml.UmlPin
import dev.kuml.uml.UmlPinDirection
import dev.kuml.uml.UmlProperty
import dev.kuml.uml.isStructuralFeatureAction
import dev.kuml.uml.structuralFeatureOf

/**
 * Checks for the four structural feature actions of wave D5 (UML 2.5.1, structural feature actions): read, clear, add
 * value and remove value. The feature is named (`featuringClassifierName` + `structuralFeatureName`), not referenced;
 * it is resolved against the classes of the same model where possible.
 *
 * Errors:
 *  - `KUML-UML-E078`: the class or feature name is missing or blank; feature data on a node of another kind; a flag on the
 *    wrong kind (`isReplaceAll` only on add, `isRemoveDuplicates` only on remove); a name longer than
 *    [UmlActivityNode.MAX_EVENT_TEXT_CHARS]; a resolved feature that is static.
 *  - `KUML-UML-E079`: wrong pin set (`object` input exactly 1..1; read: output `result`; clear: optional `result`; add:
 *    `value`, optional `insertAt`, optional `result`; remove: `value` or `removeAt`, optional `result`), an unknown pin
 *    name, a wrong direction, or a type that differs from the class or the feature type (only if both are set).
 *  - `KUML-UML-E080`: `insertAt` / `removeAt` does not fit the feature (ordered, unique) and the flags, or a remove action
 *    with both or none of `value` and `removeAt`.
 *
 * Warnings:
 *  - `KUML-UML-W038`: the feature cannot be resolved in the model (only the structure was checked).
 *  - `KUML-UML-W039`: a write on a read-only feature, or `insertAt` together with `isReplaceAll` (the pin is ignored).
 *
 * Messages name IDs only, shortened.
 */
public object ActivityStructuralFeatureActionChecks {
    public const val FEATURE_REFERENCE_INVALID: String = "KUML-UML-E078"
    public const val FEATURE_PINS_INVALID: String = "KUML-UML-E079"
    public const val FEATURE_POSITION_INVALID: String = "KUML-UML-E080"
    public const val FEATURE_UNRESOLVED: String = "KUML-UML-W038"
    public const val FEATURE_WRITE_QUESTIONABLE: String = "KUML-UML-W039"

    private const val MAX_NAME = 80
    private const val UNLIMITED_NATURAL = "UnlimitedNatural"
    private const val PIN_OBJECT = "object"
    private const val PIN_VALUE = "value"
    private const val PIN_INSERT_AT = "insertAt"
    private const val PIN_REMOVE_AT = "removeAt"
    private const val PIN_RESULT = "result"

    /** Runs on a flattened element list. */
    public fun check(flat: List<KumlElement>): List<UmlReferenceFinding> {
        val nodes =
            flat.filterIsInstance<UmlActivityNode>().filter {
                it.kind.isStructuralFeatureAction || it.featuringClassifierName != null || it.structuralFeatureName != null
            }
        if (nodes.isEmpty()) return emptyList()
        val classes = flat.filterIsInstance<UmlClass>().associateBy { it.name }
        val errors = mutableListOf<UmlReferenceFinding>()
        val warnings = mutableListOf<UmlReferenceFinding>()

        fun error(
            code: String,
            subject: String,
            message: String,
        ) {
            errors += UmlReferenceFinding(code = code, subjectId = subject, message = message, isError = true)
        }

        fun warn(
            code: String,
            subject: String,
            message: String,
        ) {
            warnings += UmlReferenceFinding(code = code, subjectId = subject, message = message, isError = false)
        }
        for (n in nodes) {
            val id = n.id.take(MAX_NAME)
            if (!n.kind.isStructuralFeatureAction) {
                error(FEATURE_REFERENCE_INVALID, n.id, "Node '$id' has structural feature data, but is no structural feature action.")
                continue
            }
            val property = checkFeature(node = n, id = id, classes = classes, error = ::error, warn = ::warn)
            checkPins(node = n, id = id, property = property, error = ::error, warn = ::warn)
        }
        return UmlReferenceChecks.capped(findings = errors, code = FEATURE_REFERENCE_INVALID) +
            UmlReferenceChecks.capped(findings = warnings, code = FEATURE_UNRESOLVED)
    }

    private fun checkFeature(
        node: UmlActivityNode,
        id: String,
        classes: Map<String, UmlClass>,
        error: (String, String, String) -> Unit,
        warn: (String, String, String) -> Unit,
    ): UmlProperty? {
        val cls = node.featuringClassifierName
        val feature = node.structuralFeatureName
        val max = UmlActivityNode.MAX_EVENT_TEXT_CHARS
        if (cls.isNullOrBlank() || feature.isNullOrBlank()) {
            error(FEATURE_REFERENCE_INVALID, node.id, "Structural feature action '$id' names no class and feature.")
        }
        if ((cls?.length ?: 0) > max || (feature?.length ?: 0) > max) {
            error(
                FEATURE_REFERENCE_INVALID,
                node.id,
                "Structural feature action '$id' has a class or feature name longer than $max characters.",
            )
        }
        if (node.isReplaceAll && node.kind != UmlActivityNodeKind.ADD_STRUCTURAL_FEATURE_VALUE) {
            error(FEATURE_REFERENCE_INVALID, node.id, "Node '$id' has isReplaceAll, but is no add structural feature value action.")
        }
        if (node.isRemoveDuplicates && node.kind != UmlActivityNodeKind.REMOVE_STRUCTURAL_FEATURE_VALUE) {
            error(
                FEATURE_REFERENCE_INVALID,
                node.id,
                "Node '$id' has isRemoveDuplicates, but is no remove structural feature value action.",
            )
        }
        if (cls.isNullOrBlank() || feature.isNullOrBlank()) return null
        val property = node.structuralFeatureOf(classes)
        if (property == null) {
            warn(
                FEATURE_UNRESOLVED,
                node.id,
                "Feature '${cls.take(
                    MAX_NAME,
                )}::${feature.take(MAX_NAME)}' of action '$id' is not in the model; only the structure was checked.",
            )
            return null
        }
        if (property.isStatic) {
            error(
                FEATURE_REFERENCE_INVALID,
                node.id,
                "Feature of action '$id' is static; a structural feature action needs an instance feature.",
            )
        }
        if (property.isReadOnly && node.kind.isWrite()) {
            warn(FEATURE_WRITE_QUESTIONABLE, node.id, "Action '$id' writes a read-only feature.")
        }
        return property
    }

    private fun UmlActivityNodeKind.isWrite(): Boolean =
        this == UmlActivityNodeKind.ADD_STRUCTURAL_FEATURE_VALUE || this == UmlActivityNodeKind.REMOVE_STRUCTURAL_FEATURE_VALUE

    private fun checkPins(
        node: UmlActivityNode,
        id: String,
        property: UmlProperty?,
        error: (String, String, String) -> Unit,
        warn: (String, String, String) -> Unit,
    ) {
        val pins = node.pins
        if (pins.size > UmlPin.MAX_PER_ACTION) {
            error(FEATURE_PINS_INVALID, node.id, "Structural feature action '$id' has more than ${UmlPin.MAX_PER_ACTION} pins.")
            return
        }
        val inputs =
            when (node.kind) {
                UmlActivityNodeKind.ADD_STRUCTURAL_FEATURE_VALUE -> setOf(PIN_OBJECT, PIN_VALUE, PIN_INSERT_AT)
                UmlActivityNodeKind.REMOVE_STRUCTURAL_FEATURE_VALUE -> setOf(PIN_OBJECT, PIN_VALUE, PIN_REMOVE_AT)
                else -> setOf(PIN_OBJECT)
            }
        for (pin in pins) {
            val ok =
                if (pin.direction == UmlPinDirection.IN) pin.name in inputs else pin.name == PIN_RESULT
            if (!ok) {
                error(
                    FEATURE_PINS_INVALID,
                    node.id,
                    "Pin '${pin.name.take(MAX_NAME)}' of structural feature action '$id' (${node.kind}) is not allowed.",
                )
            }
        }
        val valid = pins.filter { if (it.direction == UmlPinDirection.IN) it.name in inputs else it.name == PIN_RESULT }
        for ((name, group) in valid.groupBy { it.direction to it.name }) {
            if (group.size >
                1
            ) {
                error(FEATURE_PINS_INVALID, node.id, "Structural feature action '$id' has the pin '${name.second}' more than once.")
            }
        }
        val single = valid.associateBy { it.name }
        if (single[PIN_OBJECT] == null || single[PIN_OBJECT]?.direction != UmlPinDirection.IN) {
            error(FEATURE_PINS_INVALID, node.id, "Structural feature action '$id' needs an input pin 'object'.")
        }
        if (node.kind == UmlActivityNodeKind.READ_STRUCTURAL_FEATURE && single[PIN_RESULT] == null) {
            error(FEATURE_PINS_INVALID, node.id, "Read structural feature action '$id' needs an output pin 'result'.")
        }
        for (name in listOf(PIN_OBJECT, PIN_VALUE, PIN_INSERT_AT, PIN_REMOVE_AT)) {
            val pin = single[name] ?: continue
            if (!PinMultiplicityText.isExactlyOne(pin.multiplicity)) {
                error(FEATURE_PINS_INVALID, node.id, "Pin '$name' of structural feature action '$id' must have multiplicity 1..1.")
            }
            if ((name == PIN_INSERT_AT || name == PIN_REMOVE_AT) && pin.type != UNLIMITED_NATURAL) {
                error(FEATURE_PINS_INVALID, node.id, "Pin '$name' of structural feature action '$id' must be typed $UNLIMITED_NATURAL.")
            }
        }
        if (node.kind == UmlActivityNodeKind.ADD_STRUCTURAL_FEATURE_VALUE && single[PIN_VALUE] == null) {
            error(FEATURE_PINS_INVALID, node.id, "Add structural feature value action '$id' needs an input pin 'value'.")
        }
        checkTypes(node = node, id = id, single = single, property = property, error = error)
        checkPosition(node = node, id = id, single = single, property = property, error = error, warn = warn)
    }

    private fun checkTypes(
        node: UmlActivityNode,
        id: String,
        single: Map<String, UmlPin>,
        property: UmlProperty?,
        error: (String, String, String) -> Unit,
    ) {
        fun mismatch(
            pin: UmlPin?,
            expected: String?,
            what: String,
        ) {
            val type = pin?.type
            if (pin != null && !type.isNullOrBlank() && !expected.isNullOrBlank() && type != expected) {
                error(
                    FEATURE_PINS_INVALID,
                    node.id,
                    "Pin '${pin.name}' of structural feature action '$id' is typed '${type.take(
                        MAX_NAME,
                    )}', but $what is '${expected.take(MAX_NAME)}'.",
                )
            }
        }
        val cls = node.featuringClassifierName
        mismatch(single[PIN_OBJECT], cls, "the class")
        mismatch(single[PIN_RESULT]?.takeIf { node.kind != UmlActivityNodeKind.READ_STRUCTURAL_FEATURE }, cls, "the class")
        val featureType = property?.type?.name
        mismatch(single[PIN_VALUE], featureType, "the feature type")
        mismatch(single[PIN_RESULT]?.takeIf { node.kind == UmlActivityNodeKind.READ_STRUCTURAL_FEATURE }, featureType, "the feature type")
    }

    private fun checkPosition(
        node: UmlActivityNode,
        id: String,
        single: Map<String, UmlPin>,
        property: UmlProperty?,
        error: (String, String, String) -> Unit,
        warn: (String, String, String) -> Unit,
    ) {
        when (node.kind) {
            UmlActivityNodeKind.ADD_STRUCTURAL_FEATURE_VALUE -> {
                val hasInsert = PIN_INSERT_AT in single
                if (property != null) {
                    when {
                        property.isOrdered && !node.isReplaceAll && !hasInsert ->
                            error(
                                FEATURE_POSITION_INVALID,
                                node.id,
                                "Add structural feature value action '$id' on an ordered feature needs the pin 'insertAt' unless isReplaceAll is set.",
                            )
                        !property.isOrdered && hasInsert ->
                            error(
                                FEATURE_POSITION_INVALID,
                                node.id,
                                "Add structural feature value action '$id' has the pin 'insertAt', but the feature is not ordered.",
                            )
                    }
                }
                if (hasInsert && node.isReplaceAll) {
                    warn(
                        FEATURE_WRITE_QUESTIONABLE,
                        node.id,
                        "Add structural feature value action '$id' has the pin 'insertAt', which isReplaceAll ignores.",
                    )
                }
            }
            UmlActivityNodeKind.REMOVE_STRUCTURAL_FEATURE_VALUE -> {
                val hasValue = PIN_VALUE in single
                val hasPosition = PIN_REMOVE_AT in single
                if (hasValue == hasPosition) {
                    error(
                        FEATURE_POSITION_INVALID,
                        node.id,
                        "Remove structural feature value action '$id' needs exactly one of the pins 'value' and 'removeAt'.",
                    )
                } else if (property != null) {
                    val usesPosition = property.isOrdered && !property.isUnique && !node.isRemoveDuplicates
                    if (usesPosition != hasPosition) {
                        val want = if (usesPosition) "the pin 'removeAt' and no pin 'value'" else "the pin 'value' and no pin 'removeAt'"
                        error(
                            FEATURE_POSITION_INVALID,
                            node.id,
                            "Remove structural feature value action '$id' needs $want for this feature.",
                        )
                    }
                }
            }
            else -> Unit
        }
    }
}
