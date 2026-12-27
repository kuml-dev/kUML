package dev.kuml.uml

import dev.kuml.core.model.KumlElement

/**
 * Helpers for activity frames (UML-0077): which activity owns a node, how deep an activity is nested, and whether a
 * diagram uses the legacy single-frame path or the grouped path. All functions are iterative and safe on cyclic or
 * unknown owner references (hostile input).
 */
public object ActivityFrames {
    /** Legacy: at most one activity and no owner reference; grouped: anything else. */
    public enum class Mode { LEGACY, GROUPED }

    public fun mode(elements: List<KumlElement>): Mode {
        var activities = 0
        for (e in elements) {
            when (e) {
                is UmlActivity -> {
                    activities++
                    if (e.ownerActivityId != null) return Mode.GROUPED
                }
                is UmlActivityNode -> if (e.ownerActivityId != null) return Mode.GROUPED
                else -> Unit
            }
        }
        return if (activities <= 1) Mode.LEGACY else Mode.GROUPED
    }

    /** Activities by ID; the first one wins on a duplicate ID. */
    public fun activitiesById(elements: List<KumlElement>): Map<String, UmlActivity> {
        val map = HashMap<String, UmlActivity>()
        for (e in elements) if (e is UmlActivity && e.id !in map) map[e.id] = e
        return map
    }

    /** Parameter ID to owning activity ID, for activities in [activities]. */
    public fun parameterOwners(activities: List<UmlActivity>): Map<String, String> {
        val map = HashMap<String, String>()
        for (a in activities) for (p in a.parameters) if (p.id !in map) map[p.id] = a.id
        return map
    }

    /**
     * The activity that owns [node]: its `ownerActivityId`, else for a parameter node the activity that has the
     * parameter, else `null`. [parameterOwners] comes from [parameterOwners].
     */
    public fun effectiveOwner(
        node: UmlActivityNode,
        parameterOwners: Map<String, String>,
    ): String? {
        node.ownerActivityId?.let { return it }
        if (node.kind == UmlActivityNodeKind.ACTIVITY_PARAMETER) return node.parameterId?.let { parameterOwners[it] }
        return null
    }

    /** Nesting depth of [activity] (top level = 1); returns `MAX_NESTING_DEPTH + 2` on a cycle or a too deep chain. */
    public fun depth(
        activity: UmlActivity,
        byId: Map<String, UmlActivity>,
    ): Int {
        var depth = 1
        var current = activity
        val limit = UmlActivity.MAX_NESTING_DEPTH + 1
        while (true) {
            val ownerId = current.ownerActivityId ?: return depth
            val owner = byId[ownerId] ?: return depth
            depth++
            if (depth > limit) return limit + 1
            current = owner
        }
    }
}
