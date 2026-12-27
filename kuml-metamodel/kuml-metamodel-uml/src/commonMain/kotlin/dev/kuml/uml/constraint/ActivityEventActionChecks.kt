package dev.kuml.uml.constraint

import dev.kuml.core.model.KumlElement
import dev.kuml.uml.UmlActivityNode
import dev.kuml.uml.UmlActivityNodeKind

/**
 * Checks for the event actions of UML conformance wave 79 (UML 2.5.1 16.10): send signal, accept event and accept time
 * event. One error code, `KUML-UML-E061`, with these messages:
 *
 * - a send signal or accept event action without `signalName` (UML: `SendSignalAction.signal` is 1..1, an
 *   `AcceptEventAction` needs at least one trigger);
 * - an accept time event action without `timeExpression` (UML: `TimeEvent.when` is 1..1);
 * - `signalName` or `timeExpression` on a node of another kind;
 * - `signalName` or `timeExpression` longer than [UmlActivityNode.MAX_EVENT_TEXT_CHARS] characters.
 *
 * One pass over the nodes, no lookups. Messages name IDs only, shortened.
 */
public object ActivityEventActionChecks {
    public const val EVENT_ACTION_INVALID: String = "KUML-UML-E061"

    private const val MAX_NAME = 80

    /** Runs on a flattened element list. */
    public fun check(flat: List<KumlElement>): List<UmlReferenceFinding> {
        val findings = mutableListOf<UmlReferenceFinding>()

        fun add(
            subject: String,
            message: String,
        ) {
            findings += UmlReferenceFinding(code = EVENT_ACTION_INVALID, subjectId = subject, message = message, isError = true)
        }
        for (e in flat) {
            if (e !is UmlActivityNode) continue
            val shortId = e.id.take(MAX_NAME)
            val signal = e.signalName
            val time = e.timeExpression
            val takesSignal =
                e.kind == UmlActivityNodeKind.SEND_SIGNAL ||
                    e.kind == UmlActivityNodeKind.ACCEPT_EVENT ||
                    e.kind == UmlActivityNodeKind.BROADCAST_SIGNAL
            val takesTime = e.kind == UmlActivityNodeKind.ACCEPT_TIME_EVENT
            when {
                takesSignal && signal.isNullOrBlank() && e.kind != UmlActivityNodeKind.BROADCAST_SIGNAL -> {
                    val what = if (e.kind == UmlActivityNodeKind.SEND_SIGNAL) "Send signal action" else "Accept event action"
                    add(e.id, "$what '$shortId' names no signal.")
                }
                !takesSignal && signal != null ->
                    add(
                        e.id,
                        "Node '$shortId' names a signal, but is no send signal, broadcast signal or accept event action.",
                    )
            }
            when {
                takesTime && time.isNullOrBlank() -> add(e.id, "Accept time event action '$shortId' has no time expression.")
                !takesTime && time != null -> add(e.id, "Node '$shortId' has a time expression, but is no accept time event action.")
            }
            if ((signal?.length ?: 0) > UmlActivityNode.MAX_EVENT_TEXT_CHARS ||
                (time?.length ?: 0) > UmlActivityNode.MAX_EVENT_TEXT_CHARS
            ) {
                add(
                    e.id,
                    "Node '$shortId' has a signal name or time expression longer than ${UmlActivityNode.MAX_EVENT_TEXT_CHARS} characters.",
                )
            }
        }
        return UmlReferenceChecks.capped(findings = findings, code = EVENT_ACTION_INVALID)
    }
}
