package dev.kuml.uml.constraint

import dev.kuml.core.model.KumlElement
import dev.kuml.uml.ActivityFrames
import dev.kuml.uml.ActivityPartitionTree
import dev.kuml.uml.PartitionDefect
import dev.kuml.uml.UmlActivity
import dev.kuml.uml.UmlActivityEdge
import dev.kuml.uml.UmlActivityNode
import dev.kuml.uml.UmlActivityNodeKind
import dev.kuml.uml.UmlActivityPartition
import dev.kuml.uml.UmlClass
import dev.kuml.uml.UmlClassifier
import dev.kuml.uml.UmlCollaboration

/**
 * Checks for activity partitions and edge weight (UML-0082). Codes:
 * `KUML-UML-E051` (partition membership invalid: a node names an unknown partition or one of another activity, two
 * partitions share an ID, more than [UmlActivity.MAX_PARTITIONS] partitions in an activity, more than
 * [UmlActivityNode.MAX_PARTITIONS_PER_NODE] or duplicate IDs at a node, or an unusable super partition: unknown, of
 * another activity, on a cycle, or deeper than [UmlActivityPartition.MAX_PARTITION_DEPTH] levels, see
 * [ActivityPartitionTree]),
 * `E052` (edge weight is neither `*` nor a positive integer up to [UmlActivityEdge.MAX_WEIGHT]),
 * `W026` (warning: an activity has partitions, but a node is in none, or a partition holds no node, its sub-partitions
 * included; parameter nodes are not reported). Since UML-0090 `E051` also covers a sub-partition with `isDimension` and
 * the partition edges (duplicate, unknown, an end that is not a node of the activity, more than
 * [UmlActivityPartition.MAX_EDGES_PER_PARTITION]), and
 * `W030` (warning: `representsId` names no element, or a sub-partition that is not external represents a classifier
 * while its super partition does not). Messages name IDs only, shortened; no raw text longer than 20 characters.
 * Iterative, one pass per kind.
 */
public object ActivityPartitionChecks {
    public const val PARTITION_INVALID: String = "KUML-UML-E051"
    public const val EDGE_WEIGHT_INVALID: String = "KUML-UML-E052"
    public const val PARTITION_COVERAGE: String = "KUML-UML-W026"
    public const val PARTITION_REPRESENTS: String = "KUML-UML-W030"

    private const val MAX_NAME = 80
    private const val MAX_RAW = 20

    /** Runs on a flattened element list. */
    public fun check(flat: List<KumlElement>): List<UmlReferenceFinding> {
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
        val trees = activities.map { it to ActivityPartitionTree.of(it.partitions) }
        for ((a, tree) in trees) {
            if (tree.defects.isEmpty()) continue
            for (p in tree.preorder) {
                val defect = tree.defects[p.id] ?: continue
                val subject = "Partition '${p.id.take(MAX_NAME)}' of activity '${a.id.take(MAX_NAME)}'"
                val parent = p.superPartitionId.orEmpty()
                val message =
                    when (defect) {
                        PartitionDefect.UNKNOWN_PARENT -> {
                            val other = partitionOwner[parent]
                            if (other != null && other != a.id) {
                                "$subject names super partition '${parent.take(MAX_NAME)}' of another activity."
                            } else {
                                "$subject names unknown super partition '${parent.take(MAX_NAME)}'."
                            }
                        }
                        PartitionDefect.CYCLE -> "$subject is part of a sub-partition cycle."
                        PartitionDefect.TOO_DEEP ->
                            "$subject is nested deeper than ${UmlActivityPartition.MAX_PARTITION_DEPTH} levels."
                    }
                err(p.id, message)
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
        // A super partition holds the nodes of its sub-partitions.
        for ((a, tree) in trees) {
            for (p in tree.preorder) {
                if (p.id !in usedPartitions || partitionOwner[p.id] != a.id) continue
                var parent = tree.parentOf(p.id)
                while (parent != null) {
                    usedPartitions += parent
                    parent = tree.parentOf(parent)
                }
            }
        }
        for ((a, _) in trees) {
            for (p in a.partitions.take(UmlActivity.MAX_PARTITIONS)) {
                if (p.isDimension && p.superPartitionId != null) {
                    err(
                        p.id,
                        "Partition '${p.id.take(MAX_NAME)}' of activity '${a.id.take(MAX_NAME)}' is a dimension " +
                            "but has a super partition.",
                    )
                }
            }
        }
        checkPartitionEdges(
            activities = activities,
            nodes = nodes,
            edges = edges,
            parameterOwners = parameterOwners,
            singleActivity = singleActivity,
            err = ::err,
        )
        val representsWarnings = representsFindings(flat = flat, trees = trees)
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
            UmlReferenceChecks.capped(findings = warnings, code = PARTITION_COVERAGE) +
            UmlReferenceChecks.capped(findings = representsWarnings, code = PARTITION_REPRESENTS)
    }

    /** `E051` for the partition edges (UML `edge`): both ends must be nodes of the partition's activity. */
    private fun checkPartitionEdges(
        activities: List<UmlActivity>,
        nodes: List<UmlActivityNode>,
        edges: List<UmlActivityEdge>,
        parameterOwners: Map<String, String>,
        singleActivity: String?,
        err: (String, String) -> Unit,
    ) {
        if (activities.none { a -> a.partitions.any { it.edgeIds.isNotEmpty() } }) return
        val edgeById = HashMap<String, UmlActivityEdge>()
        for (e in edges) if (e.id !in edgeById) edgeById[e.id] = e
        val nodeOwner = HashMap<String, String?>()
        for (n in nodes) {
            if (n.id !in nodeOwner) {
                nodeOwner[n.id] = singleActivity ?: ActivityFrames.effectiveOwner(node = n, parameterOwners = parameterOwners)
            }
        }
        val max = UmlActivityPartition.MAX_EDGES_PER_PARTITION
        for (a in activities) {
            for (p in a.partitions.take(UmlActivity.MAX_PARTITIONS)) {
                val subject = "Partition '${p.id.take(MAX_NAME)}' of activity '${a.id.take(MAX_NAME)}'"
                if (p.edgeIds.size > max) err(p.id, "$subject has more than $max edges.")
                val seen = HashSet<String>()
                for (edgeId in p.edgeIds.take(max)) {
                    val shown = "'${edgeId.take(MAX_NAME)}'"
                    if (!seen.add(edgeId)) {
                        err(p.id, "$subject names edge $shown twice.")
                        continue
                    }
                    val edge = edgeById[edgeId]
                    if (edge == null) {
                        err(p.id, "$subject names unknown edge $shown.")
                    } else if (nodeOwner[edge.sourceId] != a.id || nodeOwner[edge.targetId] != a.id) {
                        err(p.id, "$subject names edge $shown, which does not connect two nodes of the activity.")
                    }
                }
            }
        }
    }

    /** `W030`: unresolved `represents`, and the classifier rule of UML for sub-partitions. */
    private fun representsFindings(
        flat: List<KumlElement>,
        trees: List<Pair<UmlActivity, ActivityPartitionTree>>,
    ): List<UmlReferenceFinding> {
        if (trees.none { (_, tree) -> tree.preorder.any { it.representsId != null } }) return emptyList()
        val known = HashSet<String>()
        val classifiers = HashSet<String>()
        for (element in flat) {
            known += element.id
            if (element is UmlCollaboration) element.roles.forEach { known += it.id }
            if (element !is UmlClassifier) continue
            classifiers += element.id
            UmlModelWalk.attributesOf(element).forEach { known += it.id }
            UmlModelWalk.operationsOf(element).forEach { known += it.id }
            if (element is UmlClass) element.parts.forEach { known += it.id }
        }
        val findings = mutableListOf<UmlReferenceFinding>()

        fun warn(
            subject: String,
            message: String,
        ) {
            findings +=
                UmlReferenceFinding(code = PARTITION_REPRESENTS, subjectId = subject, message = message, isError = false)
        }
        for ((a, tree) in trees) {
            val byId = tree.preorder.associateBy { it.id }
            for (p in tree.preorder) {
                val represented = p.representsId ?: continue
                val subject = "Partition '${p.id.take(MAX_NAME)}' of activity '${a.id.take(MAX_NAME)}'"
                if (represented !in known) {
                    warn(p.id, "$subject represents unknown element '${represented.take(MAX_NAME)}'.")
                    continue
                }
                if (p.isExternal || represented !in classifiers) continue
                val parent = tree.parentOf(p.id)?.let { byId[it] } ?: continue
                val parentRepresents = parent.representsId
                // An unresolved ID at the super partition is reported there only.
                if (parentRepresents != null && (parentRepresents !in known || parentRepresents in classifiers)) continue
                warn(
                    p.id,
                    "$subject represents a classifier, but its super partition '${parent.id.take(MAX_NAME)}' does not.",
                )
            }
        }
        return findings
    }
}
