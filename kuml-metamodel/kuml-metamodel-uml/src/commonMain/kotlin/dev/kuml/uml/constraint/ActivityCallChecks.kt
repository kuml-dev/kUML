package dev.kuml.uml.constraint

import dev.kuml.core.model.KumlElement
import dev.kuml.uml.UmlActivity
import dev.kuml.uml.UmlActivityNode
import dev.kuml.uml.UmlActivityNodeKind

/**
 * Checks for call behavior actions (UML-0083). One code, `KUML-UML-E050`, with three messages: a call behavior action
 * without `calledActivityId`, a `calledActivityId` that names no activity, and a `calledActivityId` on a node that is
 * not a call behavior action. Recursion (an activity calling itself) is allowed. Only a map lookup per node; no walk
 * over the call graph. Messages name IDs only, shortened.
 */
object ActivityCallChecks {
    const val CALL_BEHAVIOR_INVALID: String = "KUML-UML-E050"

    private const val MAX_NAME = 80

    /** Runs on a flattened element list. */
    fun check(flat: List<KumlElement>): List<UmlReferenceFinding> {
        val nodes = flat.filterIsInstance<UmlActivityNode>()
        if (nodes.none { it.kind == UmlActivityNodeKind.CALL_BEHAVIOR || it.calledActivityId != null }) return emptyList()
        val activityIds = HashSet<String>()
        for (e in flat) if (e is UmlActivity) activityIds += e.id
        val findings = mutableListOf<UmlReferenceFinding>()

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
                }
            } else if (called != null) {
                add(n.id, "Node '$shortId' names a called activity, but is not a call behavior action.")
            }
        }
        return UmlReferenceChecks.capped(findings = findings, code = CALL_BEHAVIOR_INVALID)
    }
}
