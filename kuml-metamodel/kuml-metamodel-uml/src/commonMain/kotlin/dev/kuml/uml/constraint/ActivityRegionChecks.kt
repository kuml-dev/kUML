package dev.kuml.uml.constraint

import dev.kuml.core.model.KumlElement
import dev.kuml.uml.ActivityFrames
import dev.kuml.uml.UmlActivity
import dev.kuml.uml.UmlActivityEdge
import dev.kuml.uml.UmlActivityNode
import dev.kuml.uml.UmlActivityNodeKind
import dev.kuml.uml.UmlExpansionNode
import dev.kuml.uml.UmlInterruptibleRegion
import dev.kuml.uml.UmlPinDirection
import dev.kuml.uml.expansionNode
import dev.kuml.uml.isExpansionRegion
import dev.kuml.uml.isStructuredControlKind

/**
 * Checks for interruptible activity regions and structured activity nodes (UML-0090). Codes:
 * `KUML-UML-E053` (region invalid: two regions share an ID, more than [UmlActivity.MAX_REGIONS] regions in an activity,
 * a node names an unknown region or one of another activity, more than [UmlActivityNode.MAX_REGIONS_PER_NODE] or
 * duplicate region IDs at a node, an interrupting edge is unknown or there are more than
 * [UmlInterruptibleRegion.MAX_INTERRUPTING_EDGES]),
 * `E054` (structured node invalid: `parentNodeId` names an unknown node, a node that is not structured, a node of another
 * activity, the node itself or leads into a cycle, nesting deeper than [UmlActivityNode.MAX_STRUCTURE_DEPTH],
 * `isStructured` on a node that is not an action, or `parentNodeId` on a parameter node),
 * `E055` (an interrupting edge starts outside its region or ends inside it),
 * `W027` (warning: a region holds no node), `W028` (warning: a structured node has no child node).
 * Expansion regions (UML 2.5.1 16.12): `E056` (`expansionMode` on a node that is no structured action), `E057`
 * (`expansionNodes` without `expansionMode`), `E058` (a region without input expansion node), `E059` (an expansion node
 * name is empty or repeated, input and output together because the ID is `<regionId>.<name>`), `E060` (more than
 * [UmlExpansionNode.MAX_EXPANSION_NODES]), `W029` (warning: an edge at an expansion node points the wrong way: an input
 * node takes edges from outside and feeds the inside, an output node takes edges from inside and feeds the outside).
 * Messages name IDs only, shortened; no raw text longer than 20 characters. Iterative: the parent chains are walked
 * with a step limit, there is no recursion.
 */
public object ActivityRegionChecks {
    public const val REGION_INVALID: String = "KUML-UML-E053"
    public const val STRUCTURED_NODE_INVALID: String = "KUML-UML-E054"
    public const val INTERRUPTING_EDGE_INVALID: String = "KUML-UML-E055"
    public const val REGION_EMPTY: String = "KUML-UML-W027"
    public const val STRUCTURED_NODE_EMPTY: String = "KUML-UML-W028"
    public const val EXPANSION_REGION_NOT_STRUCTURED: String = "KUML-UML-E056"
    public const val EXPANSION_NODES_WITHOUT_REGION: String = "KUML-UML-E057"
    public const val EXPANSION_REGION_NO_INPUT: String = "KUML-UML-E058"
    public const val EXPANSION_NODE_NAME: String = "KUML-UML-E059"
    public const val EXPANSION_NODES_TOO_MANY: String = "KUML-UML-E060"
    public const val EXPANSION_NODE_FLOW_DIRECTION: String = "KUML-UML-W029"

    private const val MAX_NAME = 80

    /** Runs on a flattened element list. */
    public fun check(flat: List<KumlElement>): List<UmlReferenceFinding> {
        val nodes = flat.filterIsInstance<UmlActivityNode>()
        val activities = flat.filterIsInstance<UmlActivity>()
        val anyStructure =
            nodes.any {
                it.isStructured ||
                    it.parentNodeId != null ||
                    it.regionIds.isNotEmpty() ||
                    it.expansionMode != null ||
                    it.expansionNodes.isNotEmpty()
            }
        if (!anyStructure && activities.none { it.regions.isNotEmpty() }) return emptyList()
        val edges = flat.filterIsInstance<UmlActivityEdge>()
        val regionErrors = mutableListOf<UmlReferenceFinding>()
        val structureErrors = mutableListOf<UmlReferenceFinding>()
        val interruptErrors = mutableListOf<UmlReferenceFinding>()
        val warnings = mutableListOf<UmlReferenceFinding>()

        fun regionErr(
            subject: String,
            message: String,
        ) {
            regionErrors += UmlReferenceFinding(code = REGION_INVALID, subjectId = subject, message = message, isError = true)
        }

        fun structErr(
            subject: String,
            message: String,
        ) {
            structureErrors +=
                UmlReferenceFinding(code = STRUCTURED_NODE_INVALID, subjectId = subject, message = message, isError = true)
        }

        val parameterOwners = ActivityFrames.parameterOwners(activities)
        val legacy = ActivityFrames.mode(flat) == ActivityFrames.Mode.LEGACY
        val singleActivity = if (legacy) activities.firstOrNull()?.id else null

        fun ownerOf(n: UmlActivityNode): String? =
            singleActivity ?: ActivityFrames.effectiveOwner(node = n, parameterOwners = parameterOwners)

        val nodesById = HashMap<String, UmlActivityNode>()
        for (n in nodes) if (n.id !in nodesById) nodesById[n.id] = n
        val edgesById = HashMap<String, UmlActivityEdge>()
        for (e in edges) if (e.id !in edgesById) edgesById[e.id] = e

        // region ID -> owning activity ID (first wins)
        val regionOwner = HashMap<String, String>()
        for (a in activities) {
            if (a.regions.size > UmlActivity.MAX_REGIONS) {
                regionErr(a.id, "Activity '${a.id.take(MAX_NAME)}' has more than ${UmlActivity.MAX_REGIONS} regions.")
            }
            for (r in a.regions.take(UmlActivity.MAX_REGIONS)) {
                if (r.id in regionOwner) {
                    regionErr(a.id, "Region ID '${r.id.take(MAX_NAME)}' is used more than once.")
                } else {
                    regionOwner[r.id] = a.id
                }
                if (r.interruptingEdgeIds.size > UmlInterruptibleRegion.MAX_INTERRUPTING_EDGES) {
                    regionErr(
                        r.id,
                        "Region '${r.id.take(
                            MAX_NAME,
                        )}' has more than ${UmlInterruptibleRegion.MAX_INTERRUPTING_EDGES} interrupting edges.",
                    )
                }
                for (eid in r.interruptingEdgeIds.take(UmlInterruptibleRegion.MAX_INTERRUPTING_EDGES)) {
                    if (eid !in edgesById) {
                        regionErr(
                            r.id,
                            "Region '${r.id.take(MAX_NAME)}' names interrupting edge '${eid.take(MAX_NAME)}', which does not exist.",
                        )
                    }
                }
            }
        }

        val usedRegions = HashSet<String>()
        val parentsUsed = HashSet<String>()
        for (n in nodes) {
            val nodeShort = n.id.take(MAX_NAME)
            val owner = ownerOf(n)
            val ids = n.regionIds
            if (ids.size > UmlActivityNode.MAX_REGIONS_PER_NODE) {
                regionErr(n.id, "Node '$nodeShort' is in more than ${UmlActivityNode.MAX_REGIONS_PER_NODE} regions.")
            }
            val seenAtNode = HashSet<String>()
            for (rid in ids.take(UmlActivityNode.MAX_REGIONS_PER_NODE)) {
                if (!seenAtNode.add(rid)) {
                    regionErr(n.id, "Node '$nodeShort' names region '${rid.take(MAX_NAME)}' twice.")
                    continue
                }
                val regionActivity = regionOwner[rid]
                if (regionActivity == null) {
                    regionErr(n.id, "Node '$nodeShort' names region '${rid.take(MAX_NAME)}', which no activity has.")
                } else if (owner == null || owner != regionActivity) {
                    regionErr(n.id, "Node '$nodeShort' names region '${rid.take(MAX_NAME)}' of another activity.")
                } else {
                    usedRegions += rid
                }
            }

            if (n.isStructured && n.kind != UmlActivityNodeKind.ACTION && !n.kind.isStructuredControlKind) {
                structErr(n.id, "Node '$nodeShort' is structured, but only an action or a conditional, loop or sequence node can be.")
            }
            val parentId = n.parentNodeId ?: continue
            if (n.kind == UmlActivityNodeKind.ACTIVITY_PARAMETER) {
                structErr(n.id, "Parameter node '$nodeShort' cannot be inside a structured node.")
                continue
            }
            if (parentId == n.id) {
                structErr(n.id, "Node '$nodeShort' is its own parent.")
                continue
            }
            val parent = nodesById[parentId]
            if (parent == null) {
                structErr(n.id, "Node '$nodeShort' names parent '${parentId.take(MAX_NAME)}', which does not exist.")
                continue
            }
            if (!parent.isStructured) {
                structErr(n.id, "Node '$nodeShort' names parent '${parentId.take(MAX_NAME)}', which is not a structured node.")
            } else {
                parentsUsed += parentId
            }
            val parentOwner = ownerOf(parent)
            if (owner != parentOwner) {
                structErr(n.id, "Node '$nodeShort' and its parent '${parentId.take(MAX_NAME)}' are in different activities.")
            }
            // Walk up the parent chain with a step limit.
            val visited = HashSet<String>()
            visited += n.id
            var cur: UmlActivityNode = n
            var depth = 0
            while (true) {
                val pid = cur.parentNodeId ?: break
                if (!visited.add(pid)) {
                    structErr(n.id, "Node '$nodeShort' is part of a parent cycle.")
                    break
                }
                val next = nodesById[pid] ?: break
                depth++
                if (depth > UmlActivityNode.MAX_STRUCTURE_DEPTH) {
                    structErr(n.id, "Node '$nodeShort' is nested deeper than ${UmlActivityNode.MAX_STRUCTURE_DEPTH} levels.")
                    break
                }
                cur = next
            }
        }

        // Interrupting edges: source outside the region, target inside it.
        for (a in activities) {
            for (r in a.regions.take(UmlActivity.MAX_REGIONS)) {
                if (regionOwner[r.id] != a.id) continue
                for (eid in r.interruptingEdgeIds.take(UmlInterruptibleRegion.MAX_INTERRUPTING_EDGES)) {
                    val e = edgesById[eid] ?: continue
                    val sourceIn = nodesById[e.sourceId]?.regionIds?.contains(r.id) == true
                    val targetIn = nodesById[e.targetId]?.regionIds?.contains(r.id) == true
                    if (!sourceIn || targetIn) {
                        interruptErrors +=
                            UmlReferenceFinding(
                                code = INTERRUPTING_EDGE_INVALID,
                                subjectId = r.id,
                                message =
                                    "Interrupting edge '${eid.take(MAX_NAME)}' of region '${r.id.take(MAX_NAME)}' " +
                                        "must start inside the region and end outside it.",
                                isError = true,
                            )
                    }
                }
            }
        }

        for (a in activities) {
            for (r in a.regions.take(UmlActivity.MAX_REGIONS)) {
                if (regionOwner[r.id] == a.id && r.id !in usedRegions) {
                    warnings +=
                        UmlReferenceFinding(
                            code = REGION_EMPTY,
                            subjectId = r.id,
                            message = "Region '${r.id.take(MAX_NAME)}' of activity '${a.id.take(MAX_NAME)}' holds no node.",
                            isError = false,
                        )
                }
            }
        }
        val emptyStructured = mutableListOf<UmlReferenceFinding>()
        for (n in nodes) {
            if (n.isStructured && n.id !in parentsUsed) {
                emptyStructured +=
                    UmlReferenceFinding(
                        code = STRUCTURED_NODE_EMPTY,
                        subjectId = n.id,
                        message = "Structured node '${n.id.take(MAX_NAME)}' has no child node.",
                        isError = false,
                    )
            }
        }
        val expansion = checkExpansion(nodes = nodes, edges = edges, nodesById = nodesById)

        return expansion +
            UmlReferenceChecks.capped(findings = regionErrors, code = REGION_INVALID) +
            UmlReferenceChecks.capped(findings = structureErrors, code = STRUCTURED_NODE_INVALID) +
            UmlReferenceChecks.capped(findings = interruptErrors, code = INTERRUPTING_EDGE_INVALID) +
            UmlReferenceChecks.capped(findings = warnings, code = REGION_EMPTY) +
            UmlReferenceChecks.capped(findings = emptyStructured, code = STRUCTURED_NODE_EMPTY)
    }

    /** Expansion region checks `E056`-`E060` and `W029`; iterative, the parent chain walk has a step limit. */
    private fun checkExpansion(
        nodes: List<UmlActivityNode>,
        edges: List<UmlActivityEdge>,
        nodesById: Map<String, UmlActivityNode>,
    ): List<UmlReferenceFinding> {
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

        for (n in nodes) {
            if (n.expansionMode == null && n.expansionNodes.isEmpty()) continue
            val id = n.id.take(MAX_NAME)
            if (n.expansionMode == null) {
                add(EXPANSION_NODES_WITHOUT_REGION, n.id, "Node '$id' has expansion nodes but no expansion mode.")
                continue
            }
            if (!n.isExpansionRegion) {
                add(EXPANSION_REGION_NOT_STRUCTURED, n.id, "Node '$id' has an expansion mode but is no structured action.")
            }
            if (n.expansionNodes.size > UmlExpansionNode.MAX_EXPANSION_NODES) {
                add(
                    EXPANSION_NODES_TOO_MANY,
                    n.id,
                    "Node '$id' has more than ${UmlExpansionNode.MAX_EXPANSION_NODES} expansion nodes.",
                )
            }
            val considered = n.expansionNodes.take(UmlExpansionNode.MAX_EXPANSION_NODES)
            if (considered.none { it.direction == UmlPinDirection.IN }) {
                add(EXPANSION_REGION_NO_INPUT, n.id, "Expansion region '$id' has no input expansion node.")
            }
            val names = HashSet<String>()
            for (x in considered) {
                if (x.name.isBlank() || !names.add(x.name)) {
                    add(EXPANSION_NODE_NAME, x.id, "Expansion region '$id' has an empty or repeated expansion node name.")
                }
            }
        }

        /** `true` if [nodeId] lies inside the structured node [regionId] (not the region itself). */
        fun insideOf(
            nodeId: String,
            regionId: String,
        ): Boolean {
            val visited = HashSet<String>()
            var cur = nodesById[nodeId]?.parentNodeId
            var steps = 0
            while (cur != null && steps <= UmlActivityNode.MAX_STRUCTURE_DEPTH && visited.add(cur)) {
                if (cur == regionId) return true
                cur = nodesById[cur]?.parentNodeId
                steps++
            }
            return false
        }

        for (e in edges) {
            val source = nodesById[e.sourceId]?.expansionNode(e.sourcePinId)
            val target = nodesById[e.targetId]?.expansionNode(e.targetPinId)
            val bad =
                (
                    target != null &&
                        run {
                            val fromInside = insideOf(nodeId = e.sourceId, regionId = e.targetId)
                            // IN takes from outside, OUT from inside (a child or an inner region's node).
                            if (target.direction == UmlPinDirection.IN) {
                                fromInside || e.sourceId == e.targetId
                            } else {
                                !fromInside
                            }
                        }
                ) ||
                    (
                        source != null &&
                            run {
                                val toInside = insideOf(nodeId = e.targetId, regionId = e.sourceId)
                                // IN feeds the inside, OUT the outside.
                                if (source.direction == UmlPinDirection.IN) {
                                    !toInside
                                } else {
                                    toInside || e.sourceId == e.targetId
                                }
                            }
                    )
            if (bad) {
                add(
                    EXPANSION_NODE_FLOW_DIRECTION,
                    e.id,
                    "Edge '${e.id.take(MAX_NAME)}' points the wrong way at an expansion node: an input node is fed from " +
                        "outside and feeds the inside, an output node is fed from inside and feeds the outside.",
                    isError = false,
                )
            }
        }
        return buckets.entries.flatMap { UmlReferenceChecks.capped(findings = it.value, code = it.key) }
    }
}
