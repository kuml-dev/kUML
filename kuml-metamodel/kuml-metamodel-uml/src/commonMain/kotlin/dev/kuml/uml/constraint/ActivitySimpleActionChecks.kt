package dev.kuml.uml.constraint

import dev.kuml.core.model.KumlElement
import dev.kuml.uml.UmlActivityEdge
import dev.kuml.uml.UmlActivityNode
import dev.kuml.uml.UmlActivityNodeKind
import dev.kuml.uml.UmlPinDirection
import dev.kuml.uml.isSimpleAction

/**
 * Checks for the simple actions of wave D3 (UML 2.5.1 16.8, 16.10.2, 16.11.3): create object, destroy object, read
 * self, value specification, raise exception and broadcast signal.
 *
 * `KUML-UML-E071` (error) covers: a missing or blank `classifierName` / `valueText` / `signalName` where the kind needs
 * it; `classifierName`, `valueText` or the destroy flags on a node of another kind; a text longer than
 * [UmlActivityNode.MAX_EVENT_TEXT_CHARS]; a wrong pin set (create, read self, value specification: one output pin and
 * no input pin; destroy, raise: one input pin and no output pin; broadcast: no output pin and at most
 * [MAX_BROADCAST_ARGUMENTS] argument pins).
 *
 * `KUML-UML-W035` (warning): a raise exception action with an outgoing edge, because it never ends normally.
 *
 * One pass over the nodes. Messages name IDs only, shortened.
 */
public object ActivitySimpleActionChecks {
    public const val SIMPLE_ACTION_INVALID: String = "KUML-UML-E071"
    public const val RAISE_WITH_OUTGOING_EDGE: String = "KUML-UML-W035"

    /** Upper bound of argument pins of one broadcast signal action (DoS cap). */
    public const val MAX_BROADCAST_ARGUMENTS: Int = 32

    private const val MAX_NAME = 80

    /** Runs on a flattened element list. */
    public fun check(flat: List<KumlElement>): List<UmlReferenceFinding> {
        val findings = mutableListOf<UmlReferenceFinding>()
        val warnings = mutableListOf<UmlReferenceFinding>()

        fun add(
            subject: String,
            message: String,
        ) {
            findings += UmlReferenceFinding(code = SIMPLE_ACTION_INVALID, subjectId = subject, message = message, isError = true)
        }
        val sourcesWithOutgoing =
            flat
                .filterIsInstance<UmlActivityEdge>()
                .mapTo(mutableSetOf()) { it.sourceId }
        for (e in flat) {
            if (e !is UmlActivityNode) continue
            val id = e.id.take(MAX_NAME)
            val kind = e.kind
            checkPayload(e = e, id = id, add = ::add)
            if (kind.isSimpleAction) {
                checkPins(e = e, id = id, add = ::add)
            }
            if (kind == UmlActivityNodeKind.RAISE_EXCEPTION && e.id in sourcesWithOutgoing) {
                warnings +=
                    UmlReferenceFinding(
                        code = RAISE_WITH_OUTGOING_EDGE,
                        subjectId = e.id,
                        message = "Raise exception action '$id' has an outgoing edge, but it never ends normally.",
                        isError = false,
                    )
            }
        }
        return UmlReferenceChecks.capped(findings = findings, code = SIMPLE_ACTION_INVALID) +
            UmlReferenceChecks.capped(findings = warnings, code = RAISE_WITH_OUTGOING_EDGE)
    }

    private fun checkPayload(
        e: UmlActivityNode,
        id: String,
        add: (String, String) -> Unit,
    ) {
        val kind = e.kind
        if (kind == UmlActivityNodeKind.CREATE_OBJECT && e.classifierName.isNullOrBlank()) {
            add(e.id, "Create object action '$id' names no classifier.")
        }
        if (kind != UmlActivityNodeKind.CREATE_OBJECT && e.classifierName != null) {
            add(e.id, "Node '$id' names a classifier, but is no create object action.")
        }
        if (kind == UmlActivityNodeKind.VALUE_SPECIFICATION && e.valueText.isNullOrBlank()) {
            add(e.id, "Value specification action '$id' has no value.")
        }
        if (kind != UmlActivityNodeKind.VALUE_SPECIFICATION && e.valueText != null) {
            add(e.id, "Node '$id' has a value, but is no value specification action.")
        }
        if (kind == UmlActivityNodeKind.BROADCAST_SIGNAL && e.signalName.isNullOrBlank()) {
            add(e.id, "Broadcast signal action '$id' names no signal.")
        }
        if (kind != UmlActivityNodeKind.DESTROY_OBJECT && (e.isDestroyLinks || e.isDestroyOwnedObjects)) {
            add(e.id, "Node '$id' has destroy flags, but is no destroy object action.")
        }
        val max = UmlActivityNode.MAX_EVENT_TEXT_CHARS
        if ((e.classifierName?.length ?: 0) > max || (e.valueText?.length ?: 0) > max) {
            add(e.id, "Node '$id' has a classifier name or value longer than $max characters.")
        }
    }

    private fun checkPins(
        e: UmlActivityNode,
        id: String,
        add: (String, String) -> Unit,
    ) {
        val ins = e.pins.count { it.direction == UmlPinDirection.IN }
        val outs = e.pins.count { it.direction == UmlPinDirection.OUT }
        val fits =
            when (e.kind) {
                UmlActivityNodeKind.CREATE_OBJECT, UmlActivityNodeKind.READ_SELF, UmlActivityNodeKind.VALUE_SPECIFICATION ->
                    outs == 1 && ins == 0
                UmlActivityNodeKind.DESTROY_OBJECT, UmlActivityNodeKind.RAISE_EXCEPTION -> ins == 1 && outs == 0
                else -> outs == 0
            }
        if (!fits) {
            add(e.id, "Action '$id' of kind ${e.kind} has $ins input and $outs output pins, which does not fit the action.")
        }
        if (e.kind == UmlActivityNodeKind.BROADCAST_SIGNAL && ins > MAX_BROADCAST_ARGUMENTS) {
            add(e.id, "Broadcast signal action '$id' has more than $MAX_BROADCAST_ARGUMENTS argument pins.")
        }
    }
}
