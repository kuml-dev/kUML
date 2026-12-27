package dev.kuml.uml.constraint

import dev.kuml.uml.ActivityFrames
import dev.kuml.uml.UmlActivity
import dev.kuml.uml.UmlActivityEdge
import dev.kuml.uml.UmlActivityNode
import dev.kuml.uml.UmlActivityNodeKind

/**
 * Checks for several and nested activity frames (UML-0077). Codes: `KUML-UML-E044` (an owner ID names no activity),
 * `E045` (owners form a cycle, including self-ownership), `E046` (an edge joins nodes of two different activities),
 * `E047` (nesting deeper than [UmlActivity.MAX_NESTING_DEPTH]), `W022` (a node has no owner although the diagram uses
 * several or nested frames). `E041` (too many activities) is in [ActivityParameterChecks]. All walks are iterative;
 * messages name IDs only, shortened.
 */
public object ActivityOwnershipChecks {
    public const val OWNER_UNKNOWN: String = "KUML-UML-E044"
    public const val OWNER_CYCLE: String = "KUML-UML-E045"
    public const val EDGE_ACROSS_ACTIVITIES: String = "KUML-UML-E046"
    public const val NESTING_TOO_DEEP: String = "KUML-UML-E047"
    public const val NODE_WITHOUT_OWNER: String = "KUML-UML-W022"

    private const val MAX_NAME = 80

    /** Runs on a flattened element list; returns findings in code order. */
    public fun check(flat: List<dev.kuml.core.model.KumlElement>): List<UmlReferenceFinding> {
        val activities = flat.filterIsInstance<UmlActivity>()
        val nodes = flat.filterIsInstance<UmlActivityNode>()
        if (activities.isEmpty() && nodes.none { it.ownerActivityId != null }) return emptyList()
        val buckets = linkedMapOf<String, MutableList<UmlReferenceFinding>>()

        fun add(
            code: String,
            subject: String,
            message: String,
            isError: Boolean = true,
        ) {
            buckets.getOrPut(code) { mutableListOf() } +=
                UmlReferenceFinding(code = code, subjectId = subject, message = message, isError = isError)
        }
        val byId = HashMap<String, UmlActivity>()
        for (a in activities) if (a.id !in byId) byId[a.id] = a
        for (a in activities) {
            val owner = a.ownerActivityId ?: continue
            if (owner !in byId) {
                add(OWNER_UNKNOWN, a.id, "Activity '${a.id.take(MAX_NAME)}' is owned by '${owner.take(MAX_NAME)}', which is no activity.")
            }
        }
        for (n in nodes) {
            val owner = n.ownerActivityId ?: continue
            if (owner !in byId) {
                add(OWNER_UNKNOWN, n.id, "Node '${n.id.take(MAX_NAME)}' is owned by '${owner.take(MAX_NAME)}', which is no activity.")
            }
        }
        for (a in activities) {
            val depth = ActivityFrames.depth(activity = a, byId = byId)
            if (depth > UmlActivity.MAX_NESTING_DEPTH) {
                if (hasCycle(start = a, byId = byId)) {
                    add(OWNER_CYCLE, a.id, "Activity '${a.id.take(MAX_NAME)}' is part of, or below, an ownership cycle.")
                } else {
                    add(
                        NESTING_TOO_DEEP,
                        a.id,
                        "Activity '${a.id.take(MAX_NAME)}' is nested deeper than ${UmlActivity.MAX_NESTING_DEPTH} levels.",
                    )
                }
            }
        }
        val parameterOwners = ActivityFrames.parameterOwners(activities)
        for (n in nodes) {
            val explicit = n.ownerActivityId ?: continue
            if (n.kind != UmlActivityNodeKind.ACTIVITY_PARAMETER) continue
            val derived = n.parameterId?.let { parameterOwners[it] } ?: continue
            if (explicit != derived) {
                add(
                    ActivityParameterChecks.PARAMETER_NODE_UNKNOWN,
                    n.id,
                    "Parameter node '${n.id.take(
                        MAX_NAME,
                    )}' names owner '${explicit.take(MAX_NAME)}' but its parameter belongs to '${derived.take(MAX_NAME)}'.",
                )
            }
        }
        if (ActivityFrames.mode(flat) == ActivityFrames.Mode.GROUPED) {
            val owners = HashMap<String, String?>()
            for (n in nodes) {
                val owner = ActivityFrames.effectiveOwner(node = n, parameterOwners = parameterOwners)
                if (n.id !in owners) owners[n.id] = owner
                if (owner == null) {
                    add(NODE_WITHOUT_OWNER, n.id, "Node '${n.id.take(MAX_NAME)}' belongs to no activity frame.", isError = false)
                }
            }
            for (e in flat.filterIsInstance<UmlActivityEdge>()) {
                val s = owners[e.sourceId]
                val t = owners[e.targetId]
                if (s != null && t != null && s != t) {
                    add(
                        EDGE_ACROSS_ACTIVITIES,
                        e.id,
                        "Edge '${e.id.take(MAX_NAME)}' joins nodes of two different activities.",
                    )
                }
            }
        }
        return buckets.entries.flatMap { UmlReferenceChecks.capped(findings = it.value, code = it.key) }
    }

    private fun hasCycle(
        start: UmlActivity,
        byId: Map<String, UmlActivity>,
    ): Boolean {
        val seen = HashSet<String>()
        var current: UmlActivity? = start
        while (current != null) {
            if (!seen.add(current.id)) return true
            current = current.ownerActivityId?.let { byId[it] }
        }
        return false
    }
}
