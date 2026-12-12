package dev.kuml.layout.bridge

import dev.kuml.core.model.KumlElement
import dev.kuml.core.model.layout.LayoutFlow
import dev.kuml.core.model.layout.LayoutSpec
import dev.kuml.layout.EdgeId
import dev.kuml.layout.LayoutResult
import dev.kuml.layout.NodeId
import dev.kuml.sysml2.ActivityNodeKind
import dev.kuml.uml.UmlActivity
import dev.kuml.uml.UmlActivityEdge
import dev.kuml.uml.UmlActivityNode
import dev.kuml.uml.UmlActivityNodeKind
import dev.kuml.uml.UmlPinDirection

/**
 * Swimlanes for a UML activity (UML-0091): the partitions of the activity become columns, using the same pass as the
 * SysML 2 activity diagram ([ActLaneColumnPass], [ActOrthogonalRouter], [ActCorridorSeparation]).
 *
 * Runs only for a diagram with one activity frame (no owner references), partitions with at least one visible member
 * and a layout direction of `Down` or none. Every other diagram keeps the engine layout unchanged, see
 * `UmlActivityFrameGeometry.fitAuto` for the warning.
 *
 * Rules: the first ID of `partitionIds` decides the lane (in declaration order); a node without a (known) partition
 * sits in a column to the right of all lanes, without header and outline; an empty partition has no lane; parameter
 * nodes are not part of a lane (the frame fit places them on the frame edge).
 *
 * The only SysML 2 type used is the node kind the shared router needs to decide how an edge leaves and enters a node
 * ([toRouterKind]); the layout itself is generic. A neutral node kind for the router would remove the dependency (UML-0092).
 */
internal object UmlActLaneLayout {
    /** The lanes of one normalized layout. [headerHeight] is the common height of all lane headers. */
    class Outcome(
        val layout: LayoutResult,
        val lanes: List<ActLane>,
        val headerHeight: Float,
    )

    /**
     * `true` if the diagram has exactly one top-level activity and every node is owned by it or by nobody. The DSL sets
     * the owner on every node inside `activity { }`, so this (not [ActivityFrames.Mode.LEGACY]) is what a single frame is.
     */
    fun singleFrame(elements: List<KumlElement>): Boolean {
        val activities = elements.filterIsInstance<UmlActivity>()
        val only = activities.singleOrNull() ?: return false
        if (only.ownerActivityId != null) return false
        return elements.filterIsInstance<UmlActivityNode>().all { it.ownerActivityId == null || it.ownerActivityId == only.id }
    }

    /** `true` if the layout direction is the one the lane pass supports: none given, or `Down`. */
    fun directionSupported(spec: LayoutSpec?): Boolean = spec?.direction.let { it == null || it == LayoutFlow.Down }

    /** `true` if some activity node is in a partition that its activity declares: only then something would be drawn. */
    fun hasPartitionMembers(elements: List<KumlElement>): Boolean {
        val known = elements.filterIsInstance<UmlActivity>().flatMap { a -> a.partitions.map { it.id } }.toSet()
        if (known.isEmpty()) return false
        return elements.filterIsInstance<UmlActivityNode>().any { n -> n.partitionIds.firstOrNull()?.let { it in known } == true }
    }

    @Suppress("LongMethod", "CyclomaticComplexMethod")
    fun normalize(
        elements: List<KumlElement>,
        layout: LayoutResult,
        spec: LayoutSpec?,
    ): Outcome? {
        if (!singleFrame(elements) || !directionSupported(spec)) return null
        val activity = elements.filterIsInstance<UmlActivity>().firstOrNull() ?: return null
        if (activity.partitions.isEmpty()) return null
        val partitions = activity.partitions.distinctBy { it.id }.take(UmlActivity.MAX_PARTITIONS)
        val partitionIds = partitions.map { it.id }.toSet()
        val members =
            elements
                .filterIsInstance<UmlActivityNode>()
                .distinctBy { it.id }
                .filter { it.kind != UmlActivityNodeKind.ACTIVITY_PARAMETER && NodeId(it.id) in layout.nodes }

        fun laneOf(node: UmlActivityNode): String? = node.partitionIds.firstOrNull()?.takeIf { it in partitionIds }
        val usedLanes = members.mapNotNull { laneOf(it) }.toSet()
        if (usedLanes.isEmpty()) return null
        val lanes = partitions.filter { it.id in usedLanes }.map { ActLane(id = it.id, title = it.name) }

        val infos =
            members.map { n ->
                val directions = n.pins.map { it.direction }.toSet()
                ActNodeInfo(
                    id = n.id,
                    laneId = laneOf(n),
                    leftExtra = if (UmlPinDirection.IN in directions) ACT_PIN_LABEL_ROOM else 0f,
                    rightExtra = if (UmlPinDirection.OUT in directions) ACT_PIN_LABEL_ROOM else 0f,
                )
            }
        val ids = members.map { it.id }.toSet()
        val flows =
            elements
                .filterIsInstance<UmlActivityEdge>()
                .distinctBy { it.id }
                .filter { it.sourceId in ids && it.targetId in ids }
                .map { ActFlow(id = it.id, source = it.sourceId, target = it.targetId) }

        val outcome =
            ActLaneColumnPass.apply(
                result = layout,
                nodes = infos,
                flows = flows,
                lanes = lanes,
                sameLayerGroups = spec?.sameLayer.orEmpty(),
            )
        val rects =
            outcome.result.nodes.entries
                .filter { it.key.value in ids }
                .associate { it.key.value to it.value.bounds }
        val kinds = members.associate { it.id to toRouterKind(it.kind) }
        val laneOfNode = infos.mapNotNull { i -> i.laneId?.let { i.id to it } }.toMap()
        val routes =
            ActOrthogonalRouter.routeAll(
                nodes = rects,
                kinds = kinds,
                edges = flows.map { ActEdgeEnds(id = it.id, source = it.source, target = it.target) },
                backEdges = outcome.backEdges,
                laneOfNode = laneOfNode,
                corridorX = outcome.corridorX,
            )
        val edges = LinkedHashMap(outcome.result.edges)
        val flowEnds = flows.associate { EdgeId(it.id) to setOf(it.source, it.target) }
        for ((id, r) in ActCorridorSeparation.apply(routes = routes, obstacles = rects, endpoints = flowEnds)) edges[id] = r

        val laneWidths: Map<String, Float> =
            lanes.associate { it.id to (outcome.laneRects[it.id]?.size?.width ?: ActLaneColumnPass.MIN_LANE_WIDTH) }
        val headerHeight = ActLaneColumnPass.laneHeaderHeight(lanes = lanes, laneWidths = laneWidths)
        return Outcome(layout = outcome.result.copy(edges = edges), lanes = lanes, headerHeight = headerHeight)
    }

    /** The router decides the exit and entry side of an edge from the node kind; every other UML kind is a plain box. */
    internal fun toRouterKind(kind: UmlActivityNodeKind): ActivityNodeKind =
        when (kind) {
            UmlActivityNodeKind.INITIAL -> ActivityNodeKind.Initial
            UmlActivityNodeKind.ACTIVITY_FINAL -> ActivityNodeKind.Final
            UmlActivityNodeKind.FLOW_FINAL -> ActivityNodeKind.FlowFinal
            UmlActivityNodeKind.DECISION -> ActivityNodeKind.Decision
            UmlActivityNodeKind.MERGE -> ActivityNodeKind.Merge
            UmlActivityNodeKind.FORK -> ActivityNodeKind.Fork
            UmlActivityNodeKind.JOIN -> ActivityNodeKind.Join
            UmlActivityNodeKind.ACTION,
            UmlActivityNodeKind.OBJECT,
            UmlActivityNodeKind.ACTIVITY_PARAMETER,
            UmlActivityNodeKind.CALL_BEHAVIOR,
            -> ActivityNodeKind.Action
        }

    /** Lines of a lane title, wrapped to the lane width and never shortened; one rule for all renderers. */
    fun laneTitleLines(
        title: String,
        laneWidthPx: Float,
    ): List<String> = ActTextWrap.wrapActName(text = title, maxWidthPx = laneWidthPx - 16f, maxLines = 6)
}
