package dev.kuml.uml.constraint

import dev.kuml.core.model.KumlElement
import dev.kuml.uml.ParameterDirection
import dev.kuml.uml.UmlActivity
import dev.kuml.uml.UmlActivityNode
import dev.kuml.uml.UmlActivityNodeKind
import dev.kuml.uml.UmlPin
import dev.kuml.uml.UmlPinDirection

/**
 * Checks for call behavior actions (UML-0083). One code, `KUML-UML-E050`, with three messages: a call behavior action
 * without `calledActivityId`, a `calledActivityId` that names no activity, and a `calledActivityId` on a node that is
 * not a call behavior action. Recursion (an activity calling itself) is allowed. Only a map lookup per node; no walk
 * over the call graph. Messages name IDs only, shortened.
 *
 * `KUML-UML-W023` (UML-0089, warning): the pins of a call behavior action do not fit the parameters of the called
 * activity. Input pins match the `in`/`inout` parameters and output pins the `out`/`inout`/`return` parameters, both
 * by position, as in the UML specification. A call without pins is the short form and is never reported. A pin without
 * a type is not compared. At most one finding per node.
 */
public object ActivityCallChecks {
    public const val CALL_BEHAVIOR_INVALID: String = "KUML-UML-E050"

    public const val CALL_BEHAVIOR_PIN_MISMATCH: String = "KUML-UML-W023"

    private const val MAX_NAME = 80

    /** Runs on a flattened element list. */
    public fun check(flat: List<KumlElement>): List<UmlReferenceFinding> {
        val nodes = flat.filterIsInstance<UmlActivityNode>()
        if (nodes.none { it.kind == UmlActivityNodeKind.CALL_BEHAVIOR || it.calledActivityId != null }) return emptyList()
        val activities = HashMap<String, UmlActivity>()
        for (e in flat) if (e is UmlActivity) activities[e.id] = e
        val activityIds = activities.keys
        val findings = mutableListOf<UmlReferenceFinding>()
        val warnings = mutableListOf<UmlReferenceFinding>()

        fun add(
            subject: String,
            message: String,
        ) {
            findings += UmlReferenceFinding(code = CALL_BEHAVIOR_INVALID, subjectId = subject, message = message, isError = true)
        }
        for (n in nodes) {
            val called = n.calledActivityId
            val shortId = n.id.take(MAX_NAME)
            if (n.kind == UmlActivityNodeKind.CALL_BEHAVIOR) {
                if (called.isNullOrBlank()) {
                    add(n.id, "Call behavior action '$shortId' names no activity to call.")
                } else if (called !in activityIds) {
                    add(n.id, "Call behavior action '$shortId' calls '${called.take(MAX_NAME)}', which is no activity.")
                } else if (n.pins.isNotEmpty()) {
                    val found = mismatches(n = n, activity = activities.getValue(called))
                    if (found.isNotEmpty()) {
                        val more = if (found.size > 1) " (and ${found.size - 1} more)" else ""
                        warnings +=
                            UmlReferenceFinding(
                                code = CALL_BEHAVIOR_PIN_MISMATCH,
                                subjectId = n.id,
                                message = found.first() + more,
                                isError = false,
                            )
                    }
                }
            } else if (called != null) {
                add(n.id, "Node '$shortId' names a called activity, but is not a call behavior action.")
            }
        }
        return UmlReferenceChecks.capped(findings = findings, code = CALL_BEHAVIOR_INVALID) +
            UmlReferenceChecks.capped(findings = warnings, code = CALL_BEHAVIOR_PIN_MISMATCH)
    }

    private fun mismatches(
        n: UmlActivityNode,
        activity: UmlActivity,
    ): List<String> {
        val pins = n.pins.take(UmlPin.MAX_PER_ACTION)
        val ins = pins.filter { it.direction == UmlPinDirection.IN }
        val outs = pins.filter { it.direction == UmlPinDirection.OUT }
        val params = activity.parameters.take(UmlActivity.MAX_PARAMETERS)
        val inParams = params.filter { it.direction == ParameterDirection.IN || it.direction == ParameterDirection.INOUT }
        val outParams = params.filter { it.direction != ParameterDirection.IN }
        val node = n.id.take(MAX_NAME)
        val target = activity.id.take(MAX_NAME)
        val result = mutableListOf<String>()
        if (ins.size != inParams.size) {
            result +=
                "Call behavior action '$node' has ${ins.size} input pin(s), but '$target' has ${inParams.size} in/inout parameter(s)."
        }
        if (outs.size != outParams.size) {
            result +=
                "Call behavior action '$node' has ${outs.size} output pin(s), but '$target' has ${outParams.size} out/inout/return parameter(s)."
        }

        fun types(
            pinList: List<UmlPin>,
            paramList: List<dev.kuml.uml.UmlParameter>,
        ) {
            for (i in 0 until minOf(pinList.size, paramList.size)) {
                val pin = pinList[i]
                val param = paramList[i]
                val pinType = pin.type?.trim().orEmpty()
                val paramType = param.type.name.trim()
                if (pinType.isNotEmpty() && paramType.isNotEmpty() && pinType != paramType) {
                    result +=
                        "Pin '${pin.name.take(MAX_NAME)}' (${pinType.take(MAX_NAME)}) of call behavior action '$node' " +
                        "does not match parameter '${param.name.take(MAX_NAME)}' (${paramType.take(MAX_NAME)}) of '$target'."
                }
            }
        }
        types(pinList = ins, paramList = inParams)
        types(pinList = outs, paramList = outParams)
        return result
    }
}
