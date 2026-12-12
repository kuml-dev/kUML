package dev.kuml.uml.constraint

import dev.kuml.core.model.KumlElement
import dev.kuml.uml.ActivityFrames
import dev.kuml.uml.UmlActivity
import dev.kuml.uml.UmlActivityEdge
import dev.kuml.uml.UmlActivityNode
import dev.kuml.uml.UmlActivityNodeKind

/**
 * Checks for activity partitions and edge weight (UML-0082). Codes:
 * `KUML-UML-E051` (partition membership invalid: a node names an unknown partition or one of another activity, two
 * partitions share an ID, more than [UmlActivity.MAX_PARTITIONS] partitions in an activity, more than
 * [UmlActivityNode.MAX_PARTITIONS_PER_NODE] or duplicate IDs at a node),
 * `E052` (edge weight is neither `*` nor a positive integer up to [UmlActivityEdge.MAX_WEIGHT]),
 * `W026` (warning: an activity has partitions, but a node is in none, or a partition holds no node; parameter nodes are
 * not reported). Messages name IDs only, shortened; no raw text longer than 20 characters. Iterative, one pass per kind.
 */
object ActivityPartitionChecks {
    const val PARTITION_INVALID: String = "KUML-UML-E051"
    const val EDGE_WEIGHT_INVALID: String = "KUML-UML-E052"
    const val PARTITION_COVERAGE: String = "KUML-UML-W026"

    private const val MAX_NAME = 80
    private const val MAX_RAW = 20

    /** Runs on a flattened element list. */
    fun check(flat: List<KumlElement>): List<UmlReferenceFinding> {
        val nodes = flat.filterIsInstance<UmlActivityNode>()
        val edges = flat.filterIsInstance<UmlActivityEdge>()
        val activities = flat.filterIsInstance<UmlActivity>()
        val anyPartition = activities.any { it.partitions.isNotEmpty() } || nodes.any { it.partitionIds.isNotEmpty() }
        val anyWeight = edges.any { it.weight != null }
        if (!anyPartition && !anyWeight) return emptyList()
        val errors = mutableListOf<UmlReferenceFinding>()
        val weightErrors = mutableListOf<UmlReferenceFinding>()
        val warnings = mutableListOf<UmlReferenceFinding>()

        fun err(
            subject: String,
            message: String,
        ) {
            errors += UmlReferenceFinding(code = PARTITION_INVALID, subjectId = subject, message = message, isError = true)
        }

        for (e in edges) {
            val w = e.weight ?: continue
            if (!UmlActivityEdge.isValidWeight(w)) {
                val shown = if (w.length <= MAX_RAW) "'$w'" else "(${w.length} characters)"
                weightErrors +=
                    UmlReferenceFinding(
                        code = EDGE_WEIGHT_INVALID,
                        subjectId = e.id,
                        message =
                            "Edge '${e.id.take(MAX_NAME)}' has weight $shown; " +
                                "expected '*' or a positive integer up to ${UmlActivityEdge.MAX_WEIGHT}.",
                        isError = true,
                    )
            }
        }

        // partition ID -> owning activity ID (first wins)
        val partitionOwner = HashMap<String, String>()
        for (a in activities) {
            if (a.partitions.size > UmlActivity.MAX_PARTITIONS) {
                err(a.id, "Activity '${a.id.take(MAX_NAME)}' has more than ${UmlActivity.MAX_PARTITIONS} partitions.")
            }
            for (p in a.partitions.take(UmlActivity.MAX_PARTITIONS)) {
                if (p.id in partitionOwner) {
                    err(a.id, "Partition ID '${p.id.take(MAX_NAME)}' is used more than once.")
                } else {
                    partitionOwner[p.id] = a.id
                }
            }
        }
        val parameterOwners = ActivityFrames.parameterOwners(activities)
        val legacy = ActivityFrames.mode(flat) == ActivityFrames.Mode.LEGACY
        val singleActivity = if (legacy) activities.firstOrNull()?.id else null
        val usedPartitions = HashSet<String>()
        val uncovered = HashMap<String, MutableList<String>>()
        for (n in nodes) {
            val ids = n.partitionIds
            val nodeShort = n.id.take(MAX_NAME)
            if (ids.size > UmlActivityNode.MAX_PARTITIONS_PER_NODE) {
                err(n.id, "Node '$nodeShort' is in more than ${UmlActivityNode.MAX_PARTITIONS_PER_NODE} partitions.")
            }
            val seenAtNode = HashSet<String>()
            val owner = singleActivity ?: ActivityFrames.effectiveOwner(node = n, parameterOwners = parameterOwners)
            for (pid in ids.take(UmlActivityNode.MAX_PARTITIONS_PER_NODE)) {
                if (!seenAtNode.add(pid)) {
                    err(n.id, "Node '$nodeShort' names partition '${pid.take(MAX_NAME)}' twice.")
                    continue
                }
                val partitionActivity = partitionOwner[pid]
                if (partitionActivity == null) {
                    err(n.id, "Node '$nodeShort' names partition '${pid.take(MAX_NAME)}', which no activity has.")
                } else if (owner == null || owner != partitionActivity) {
                    err(n.id, "Node '$nodeShort' names partition '${pid.take(MAX_NAME)}' of another activity.")
                } else {
                    usedPartitions += pid
                }
            }
            if (ids.isEmpty() && n.kind != UmlActivityNodeKind.ACTIVITY_PARAMETER && owner != null) {
                val a = activities.firstOrNull { it.id == owner }
                if (a != null && a.partitions.isNotEmpty()) uncovered.getOrPut(owner) { mutableListOf() } += n.id
            }
        }
        for ((activityId, ids) in uncovered) {
            for (id in ids) {
                warnings +=
                    UmlReferenceFinding(
                        code = PARTITION_COVERAGE,
                        subjectId = id,
                        message = "Node '${id.take(MAX_NAME)}' is in no partition of activity '${activityId.take(MAX_NAME)}'.",
                        isError = false,
                    )
            }
        }
        for (a in activities) {
            for (p in a.partitions.take(UmlActivity.MAX_PARTITIONS)) {
                if (partitionOwner[p.id] == a.id && p.id !in usedPartitions) {
                    warnings +=
                        UmlReferenceFinding(
                            code = PARTITION_COVERAGE,
                            subjectId = p.id,
                            message = "Partition '${p.id.take(MAX_NAME)}' of activity '${a.id.take(MAX_NAME)}' holds no node.",
                            isError = false,
                        )
                }
            }
        }
        return UmlReferenceChecks.capped(findings = errors, code = PARTITION_INVALID) +
            UmlReferenceChecks.capped(findings = weightErrors, code = EDGE_WEIGHT_INVALID) +
            UmlReferenceChecks.capped(findings = warnings, code = PARTITION_COVERAGE)
    }
}
