package dev.kuml.uml.constraint

import dev.kuml.core.model.KumlElement
import dev.kuml.uml.UmlActivity
import dev.kuml.uml.UmlActivityEdge
import dev.kuml.uml.UmlActivityNode
import dev.kuml.uml.UmlActivityNodeKind
import dev.kuml.uml.UmlExceptionHandler
import dev.kuml.uml.UmlPinDirection
import dev.kuml.uml.isHandlerExecutable

/**
 * Checks for data store nodes and exception handlers (UML 2.5.1 16.3 and 16.11, wave D1).
 *
 * - `KUML-UML-E065` (error): a data store node with a control flow in or out, with pins, or used as protected node or
 *   handler body of an exception handler.
 * - `KUML-UML-E066` (error): an invalid exception handler: unknown or not executable protected node or body, protected
 *   node and body identical or in different activities, a body with activity edges, an exception input pin that is no
 *   input pin of the body (or the body has more than one input pin), an edge into the exception input pin, an empty,
 *   duplicate or oversized type list, a type name that is empty or too long, a duplicate handler ID, or more than
 *   [UmlExceptionHandler.MAX_PER_ACTIVITY] handlers in one activity.
 * - `KUML-UML-W032` (warning): a cycle of handlers (a body protects a node whose handler leads back) or two handlers on
 *   the same protected node that share an exception type.
 *
 * Messages name IDs only, shortened. The cycle search is iterative, so a long chain cannot overflow the stack.
 */
public object ActivityDataStoreHandlerChecks {
    public const val DATA_STORE_INVALID: String = "KUML-UML-E065"
    public const val HANDLER_INVALID: String = "KUML-UML-E066"
    public const val HANDLER_AMBIGUOUS: String = "KUML-UML-W032"

    private const val MAX_NAME = 80

    /** Runs on a flattened element list. */
    public fun check(flat: List<KumlElement>): List<UmlReferenceFinding> {
        val nodes = flat.filterIsInstance<UmlActivityNode>()
        val activities = flat.filterIsInstance<UmlActivity>()
        val handlers = activities.flatMap { a -> a.exceptionHandlers.take(UmlExceptionHandler.MAX_PER_ACTIVITY).map { a to it } }
        val dataStores = nodes.filter { it.kind == UmlActivityNodeKind.DATA_STORE }
        if (dataStores.isEmpty() && handlers.isEmpty()) return emptyList()
        val edges = flat.filterIsInstance<UmlActivityEdge>()
        val nodesById = nodes.associateBy { it.id }
        // O(1) lookups instead of scanning all edges per handler.
        val edgeNodeIds = HashSet<String>()
        val edgePinIds = HashSet<String>()
        for (e in edges) {
            edgeNodeIds += e.sourceId
            edgeNodeIds += e.targetId
            e.sourcePinId?.let { edgePinIds += it }
            e.targetPinId?.let { edgePinIds += it }
        }
        val errors = mutableListOf<UmlReferenceFinding>()
        val dsErrors = mutableListOf<UmlReferenceFinding>()
        val warnings = mutableListOf<UmlReferenceFinding>()

        fun dsError(
            subject: String,
            message: String,
        ) {
            dsErrors += UmlReferenceFinding(code = DATA_STORE_INVALID, subjectId = subject, message = message, isError = true)
        }

        fun hError(
            subject: String,
            message: String,
        ) {
            errors += UmlReferenceFinding(code = HANDLER_INVALID, subjectId = subject, message = message, isError = true)
        }
        val dataStoreIds = dataStores.map { it.id }.toSet()
        for (ds in dataStores) {
            val id = ds.id.take(MAX_NAME)
            if (ds.pins.isNotEmpty()) dsError(ds.id, "Data store node '$id' has pins; a data store carries none.")
        }
        for (e in edges) {
            if (e.isObjectFlow) continue
            for (end in listOf(e.sourceId, e.targetId)) {
                if (end in dataStoreIds) {
                    dsError(
                        end,
                        "Data store node '${end.take(MAX_NAME)}' has the control flow '${e.id.take(MAX_NAME)}'; use an object flow.",
                    )
                }
            }
        }
        val seenHandlerIds = mutableSetOf<String>()
        for ((activity, h) in handlers) {
            val hid = h.id.take(MAX_NAME)
            if (!seenHandlerIds.add(h.id)) hError(h.id, "Exception handler ID '$hid' is used more than once.")
            if (activity.exceptionHandlers.size > UmlExceptionHandler.MAX_PER_ACTIVITY && h === activity.exceptionHandlers.first()) {
                hError(
                    h.id,
                    "Activity '${activity.id.take(MAX_NAME)}' has more than ${UmlExceptionHandler.MAX_PER_ACTIVITY} exception handlers.",
                )
            }
            val protectedNode = nodesById[h.protectedNodeId]
            val body = nodesById[h.handlerBodyId]
            if (h.protectedNodeId in
                dataStoreIds
            ) {
                dsError(
                    h.protectedNodeId,
                    "Data store node '${h.protectedNodeId.take(MAX_NAME)}' cannot be protected by handler '$hid'.",
                )
            }
            if (h.handlerBodyId in
                dataStoreIds
            ) {
                dsError(h.handlerBodyId, "Data store node '${h.handlerBodyId.take(MAX_NAME)}' cannot be the body of handler '$hid'.")
            }
            when {
                protectedNode == null -> hError(h.id, "Handler '$hid' protects the unknown node '${h.protectedNodeId.take(MAX_NAME)}'.")
                !protectedNode.kind.isHandlerExecutable && h.protectedNodeId !in dataStoreIds ->
                    hError(
                        h.id,
                        "Handler '$hid' protects node '${h.protectedNodeId.take(
                            MAX_NAME,
                        )}' of kind ${protectedNode.kind}, which is not an executable action.",
                    )
            }
            when {
                body == null -> hError(h.id, "Handler '$hid' has the unknown body '${h.handlerBodyId.take(MAX_NAME)}'.")
                !body.kind.isHandlerExecutable && h.handlerBodyId !in dataStoreIds ->
                    hError(
                        h.id,
                        "Handler '$hid' has the body '${h.handlerBodyId.take(
                            MAX_NAME,
                        )}' of kind ${body.kind}, which is not an executable action.",
                    )
            }
            if (h.protectedNodeId == h.handlerBodyId) hError(h.id, "Handler '$hid' protects and handles the same node.")
            if (protectedNode != null && body != null && protectedNode.ownerActivityId != body.ownerActivityId) {
                hError(h.id, "Handler '$hid' joins nodes of different activities.")
            }
            if (body != null) {
                if (body.id in edgeNodeIds) {
                    hError(
                        h.id,
                        "Handler body '${body.id.take(MAX_NAME)}' of handler '$hid' has activity edges; it is reached only by the handler.",
                    )
                }
                val inputs = body.pins.filter { it.direction == UmlPinDirection.IN }
                if (inputs.none { it.id == h.exceptionInputPinId }) {
                    hError(
                        h.id,
                        "Exception input pin '${h.exceptionInputPinId.take(MAX_NAME)}' of handler '$hid' is no input pin of the body.",
                    )
                }
                if (inputs.size > 1) hError(h.id, "Handler body '${body.id.take(MAX_NAME)}' of handler '$hid' has more than one input pin.")
            }
            if (h.exceptionInputPinId in edgePinIds) {
                hError(h.id, "An edge ends at the exception input pin '${h.exceptionInputPinId.take(MAX_NAME)}' of handler '$hid'.")
            }
            val types = h.exceptionTypes
            when {
                types.isEmpty() -> hError(h.id, "Handler '$hid' names no exception type.")
                types.size > UmlExceptionHandler.MAX_EXCEPTION_TYPES ->
                    hError(h.id, "Handler '$hid' names more than ${UmlExceptionHandler.MAX_EXCEPTION_TYPES} exception types.")
            }
            if (types.toSet().size != types.size) hError(h.id, "Handler '$hid' names an exception type twice.")
            if (types.any { it.isBlank() || it.length > UmlExceptionHandler.MAX_TYPE_NAME_CHARS }) {
                hError(
                    h.id,
                    "Handler '$hid' has an exception type name that is empty or longer than ${UmlExceptionHandler.MAX_TYPE_NAME_CHARS} characters.",
                )
            }
        }
        // W032: overlapping types on one protected node.
        val warningLimit = UmlReferenceChecks.MAX_FINDINGS + 1
        // Grouped per (activity, protected node) so a group holds at most MAX_PER_ACTIVITY handlers, and the
        // type lists are cut to MAX_EXCEPTION_TYPES + 1 so the pair cost does not scale with the type count.
        overlap@ for ((_, pairs) in handlers.groupBy { it.first.id to it.second.protectedNodeId }) {
            if (pairs.size < 2) continue
            val group = pairs.map { it.second }
            val types = group.map { it.exceptionTypes.take(UmlExceptionHandler.MAX_EXCEPTION_TYPES + 1) }
            val typeSets = types.map { it.toHashSet() }
            for (i in group.indices) {
                for (j in i + 1 until group.size) {
                    if (types[i].any { it in typeSets[j] }) {
                        warnings +=
                            UmlReferenceFinding(
                                code = HANDLER_AMBIGUOUS,
                                subjectId = group[j].id,
                                message = "Handlers '${group[i].id.take(
                                    MAX_NAME,
                                )}' and '${group[j].id.take(
                                    MAX_NAME,
                                )}' on node '${group[i].protectedNodeId.take(MAX_NAME)}' share an exception type.",
                                isError = false,
                            )
                        if (warnings.size >= warningLimit) break@overlap
                    }
                }
            }
        }
        // W032: cycles protected -> body (iterative three-colour DFS).
        val next = handlers.map { it.second }.groupBy({ it.protectedNodeId }, { it.handlerBodyId })
        val state = HashMap<String, Int>() // 1 = on path, 2 = done
        val reported = mutableSetOf<String>()
        for (start in next.keys) {
            if (state[start] == 2) continue
            val stack = ArrayDeque<Pair<String, Iterator<String>>>()
            state[start] = 1
            stack.addLast(start to (next[start] ?: emptyList()).iterator())
            while (stack.isNotEmpty()) {
                val (node, it) = stack.last()
                if (it.hasNext()) {
                    val n = it.next()
                    when (state[n]) {
                        1 ->
                            if (reported.add(n)) {
                                warnings +=
                                    UmlReferenceFinding(
                                        code = HANDLER_AMBIGUOUS,
                                        subjectId = n,
                                        message = "Exception handlers form a cycle through node '${n.take(MAX_NAME)}'.",
                                        isError = false,
                                    )
                            }
                        2 -> Unit
                        else -> {
                            state[n] = 1
                            stack.addLast(n to (next[n] ?: emptyList()).iterator())
                        }
                    }
                } else {
                    state[node] = 2
                    stack.removeLast()
                }
            }
        }
        return UmlReferenceChecks.capped(findings = dsErrors, code = DATA_STORE_INVALID) +
            UmlReferenceChecks.capped(findings = errors, code = HANDLER_INVALID) +
            UmlReferenceChecks.capped(findings = warnings, code = HANDLER_AMBIGUOUS)
    }
}
