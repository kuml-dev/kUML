package dev.kuml.layout.bridge

import dev.kuml.core.model.KumlElement
import dev.kuml.core.model.layout.LayoutFlow
import dev.kuml.core.model.layout.LayoutSpec
import dev.kuml.layout.EdgeId
import dev.kuml.layout.GroupId
import dev.kuml.layout.GroupLayout
import dev.kuml.layout.LayoutResult
import dev.kuml.layout.NodeId
import dev.kuml.layout.Point
import dev.kuml.layout.Rect
import dev.kuml.layout.Size
import dev.kuml.layout.bridge.uml.UmlActivityFrameGeometry
import dev.kuml.uml.ActivityPartitionTree
import dev.kuml.uml.UmlActivity
import dev.kuml.uml.UmlActivityEdge
import dev.kuml.uml.UmlActivityNode
import dev.kuml.uml.UmlActivityNodeKind
import dev.kuml.uml.UmlPinDirection
import dev.kuml.uml.activityEdgeLabel

/**
 * Swimlanes for a UML activity (UML-0091): the partitions of the activity become columns, using the same pass as the
 * SysML 2 activity diagram ([ActLaneColumnPass], [ActOrthogonalRouter], [ActCorridorSeparation]).
 *
 * Runs per activity frame with partitions with at least one visible member: for one frame directly, for several
 * top-level frames side by side once per frame (UML-0092), see `UmlActivityFrameGeometry.fitAuto`. Every other diagram
 * keeps the engine layout unchanged; `fitAuto` then warns.
 *
 * The flow direction (UML-0092): `Down` (the default) gives columns, `Up` the same columns with the flow mirrored,
 * `Right` and `Left` rows with their headers on the left. The pass runs in one orientation, see `ActLaneOrientation.kt`;
 * in the transposed space "width" means the real row height and "height" the real length of a row.
 *
 * Rules: the first ID of `partitionIds` decides the lane (in declaration order); a node without a (known) partition
 * sits in a column to the right of all lanes, without header and outline; an empty partition has no lane; parameter
 * nodes are not part of a lane (the frame fit places them on the frame edge).
 *
 * Sub-partitions (UML-0090): a partition with a used descendant is a group, a band over the columns of its descendants.
 * Its own nodes stand in a first column without a title. Headers are stacked above y = 0, one row per depth, so all lane
 * headers end on the same line. A partition without a used descendant is a plain lane if it has nodes of its own.
 *
 * The shared router only needs to know how an edge leaves and enters a node ([ActRouteNodeKind], see [toRouterKind]),
 * so nothing here depends on SysML 2 (UML-0092).
 */
internal object UmlActLaneLayout {
    /** A band to draw: a group or a lane with the height of its header and the partition properties (UML-0090). */
    class ActLaneBandSpec(
        val id: String,
        val title: String,
        val headerHeight: Float,
        val isDimension: Boolean = false,
        val isExternal: Boolean = false,
        val hasSubPartitions: Boolean = false,
        val orientation: UmlActivityFrameGeometry.LaneOrientation = UmlActivityFrameGeometry.LaneOrientation.COLUMN,
    )

    /** A partition with sub-partitions that spans the columns [laneIds]. */
    class ActLaneGroup(
        val id: String,
        val title: String,
        val laneIds: List<String>,
        val depth: Int,
        val isDimension: Boolean = false,
        val isExternal: Boolean = false,
    )

    /**
     * The lanes of one normalized layout. [layout] holds one group rectangle per band; [bands] lists the groups (by depth,
     * then preorder) followed by the lanes (columns), [groupRowHeights] the header row per group depth.
     */
    class Outcome(
        val layout: LayoutResult,
        val lanes: List<ActLane>,
        val groups: List<ActLaneGroup>,
        val groupRowHeights: List<Float>,
        val bands: List<ActLaneBandSpec>,
    )

    private const val OWN_SUFFIX = "#own"

    /** Estimate of one character of an edge label and the space around it, for [labelRoom]. */
    private const val LABEL_CHAR_PX = 6.2f
    private const val LABEL_PAD = 8f
    private const val MAX_LABEL_ROOM = 160f

    /** Extra header height of an external partition, for the `«external»` line. */
    private const val EXTERNAL_LINE_HEIGHT = 16f

    private fun externalExtra(isExternal: Boolean): Float = if (isExternal) EXTERNAL_LINE_HEIGHT else 0f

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
        /** Frames of structured nodes, expansion regions and regions (UML-0093): the nodes reserve room for them. */
        clusters: UmlActClusterLayout.Analysis = UmlActClusterLayout.EMPTY,
    ): Outcome? {
        if (!singleFrame(elements)) return null
        val flow = spec?.direction ?: LayoutFlow.Down
        val transposed = flow == LayoutFlow.Right || flow == LayoutFlow.Left
        val activity = elements.filterIsInstance<UmlActivity>().firstOrNull() ?: return null
        if (activity.partitions.isEmpty()) return null
        val tree = ActivityPartitionTree.of(activity.partitions)
        val partitionIds = tree.preorder.map { it.id }.toSet()
        val members =
            elements
                .filterIsInstance<UmlActivityNode>()
                .distinctBy { it.id }
                .filter { it.kind != UmlActivityNodeKind.ACTIVITY_PARAMETER && NodeId(it.id) in layout.nodes }

        fun direct(node: UmlActivityNode): String? = node.partitionIds.firstOrNull()?.takeIf { it in partitionIds }
        val used = members.mapNotNull { direct(it) }.toSet()
        if (used.isEmpty()) return null
        val groupIds = HashSet<String>()
        for (id in used) {
            var parent = tree.parentOf(id)
            while (parent != null) {
                groupIds += parent
                parent = tree.parentOf(parent)
            }
        }
        // Columns in preorder: the own column of a group comes before the columns of its sub-partitions.
        val lanes = ArrayList<ActLane>()
        val columnOf = HashMap<String, String>()
        val depthOfColumn = HashMap<String, Int>()
        val partitionOfColumn = HashMap<String, String>()
        val taken = HashSet(partitionIds)
        for (p in tree.preorder) {
            if (p.id !in used) continue
            val isGroup = p.id in groupIds
            var column = p.id
            if (isGroup) {
                column = p.id + OWN_SUFFIX
                while (!taken.add(column)) column += "#"
            }
            lanes += ActLane(id = column, title = if (isGroup) "" else p.name)
            columnOf[p.id] = column
            depthOfColumn[column] = tree.depthOf(p.id) + if (isGroup) 1 else 0
            partitionOfColumn[column] = p.id
        }

        fun laneOf(node: UmlActivityNode): String? = direct(node)?.let { columnOf[it] }

        val rooms = UmlActClusterLayout.laneRooms(analysis = clusters, elements = elements, members = members, layout = layout, flow = flow)
        val infos =
            members.map { n ->
                val directions = n.pins.map { it.direction }.toSet()
                ActNodeInfo(
                    id = n.id,
                    laneId = laneOf(n),
                    leftExtra =
                        (if (!transposed && UmlPinDirection.IN in directions) ACT_PIN_LABEL_ROOM else 0f) + (rooms[n.id]?.left ?: 0f),
                    rightExtra =
                        (if (!transposed && UmlPinDirection.OUT in directions) ACT_PIN_LABEL_ROOM else 0f) + (rooms[n.id]?.right ?: 0f),
                )
            }
        val ids = members.map { it.id }.toSet()
        val activityEdges =
            elements
                .filterIsInstance<UmlActivityEdge>()
                .distinctBy { it.id }
                .filter { it.sourceId in ids && it.targetId in ids }
        val flows = activityEdges.map { ActFlow(id = it.id, source = it.sourceId, target = it.targetId) }
        val pads =
            if (transposed) {
                axisPads(members = members, edges = activityEdges, flow = flow, rooms = rooms)
            } else {
                rooms
                    .filterValues { it.lead > 0f || it.trail > 0f }
                    .mapValues { ActAxisPad(lead = it.value.lead, trail = it.value.trail) }
            }

        val outcome =
            ActLaneColumnPass.apply(
                result =
                    if (transposed) {
                        transposedInput(layout = layout, members = members, pads = pads)
                    } else {
                        paddedInput(layout = layout, pads = pads)
                    },
                nodes = infos,
                flows = flows,
                lanes = lanes,
                sameLayerGroups = spec?.sameLayer.orEmpty(),
                blocks = UmlActClusterLayout.laneBlocks(clusters),
            )
        val placed = if (pads.isEmpty()) outcome.result else restoreCore(result = outcome.result, pads = pads)
        val rects =
            placed.nodes.entries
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
        val edges = LinkedHashMap(placed.edges)
        val flowEnds = flows.associate { EdgeId(it.id) to setOf(it.source, it.target) }
        for ((id, r) in ActCorridorSeparation.apply(routes = routes, obstacles = rects, endpoints = flowEnds)) edges[id] = r

        val laneWidths: Map<String, Float> =
            lanes.associate { it.id to (outcome.laneRects[it.id]?.size?.width ?: ActLaneColumnPass.MIN_LANE_WIDTH) }
        // Columns that show a partition of their own; the own column of a group (empty title) has no properties.
        val partitionById = tree.preorder.associateBy { it.id }
        val laneProperties =
            lanes.associate { lane ->
                lane.id to partitionById[partitionOfColumn.getValue(lane.id)]?.takeIf { it.id == lane.id }
            }
        // Without external partitions this is ActLaneColumnPass.laneHeaderHeight, so the output does not change.
        val headerHeight =
            lanes.maxOfOrNull { lane ->
                ActTextWrap.laneHeaderHeight(title = lane.title, laneWidthPx = laneWidths.getValue(lane.id)) +
                    externalExtra(laneProperties[lane.id]?.isExternal == true)
            } ?: 0f

        fun laneBand(
            lane: ActLane,
            height: Float,
        ) = ActLaneBandSpec(
            id = lane.id,
            title = lane.title,
            headerHeight = height,
            isDimension = laneProperties[lane.id]?.isDimension == true,
            isExternal = laneProperties[lane.id]?.isExternal == true,
            orientation = orientationOf(transposed),
        )
        val routed = placed.copy(edges = edges)

        fun real(result: LayoutResult): LayoutResult =
            if (flow == LayoutFlow.Down) {
                result
            } else {
                toReal(
                    result = result,
                    memberIds = ids,
                    routedIds = routes.keys,
                    original = layout,
                    flow = flow,
                    mirrorA = outcome.rowTop.getValue(0),
                    mirrorB = outcome.result.canvas.height - ActLaneColumnPass.BOTTOM_GAP,
                )
            }
        if (groupIds.isEmpty()) {
            return Outcome(
                layout = real(routed),
                lanes = lanes,
                groups = emptyList(),
                groupRowHeights = emptyList(),
                bands = lanes.map { laneBand(lane = it, height = headerHeight) },
            )
        }

        // Groups by depth, then preorder (the sort is stable).
        val groups =
            tree.preorder
                .filter { it.id in groupIds }
                .map { g ->
                    ActLaneGroup(
                        id = g.id,
                        title = g.name,
                        laneIds = lanes.map { it.id }.filter { c -> tree.path(partitionOfColumn.getValue(c)).any { it.id == g.id } },
                        depth = tree.depthOf(g.id),
                        isDimension = g.isDimension,
                        isExternal = g.isExternal,
                    )
                }.sortedBy { it.depth }
        val left = HashMap<String, Float>()
        val right = HashMap<String, Float>()
        for (g in groups) {
            val rects = g.laneIds.map { outcome.laneRects.getValue(it) }
            left[g.id] = rects.minOf { it.origin.x }
            right[g.id] = rects.maxOf { it.origin.x + it.size.width }
        }
        val rowHeights =
            (0..groups.maxOf { it.depth }).map { depth ->
                groups
                    .filter { it.depth == depth }
                    .maxOf {
                        ActTextWrap.laneHeaderHeight(title = it.title, laneWidthPx = right.getValue(it.id) - left.getValue(it.id)) +
                            externalExtra(it.isExternal)
                    }
            }

        fun above(depth: Int): Float = rowHeights.drop(depth).fold(0f) { sum, h -> sum + h }
        val totalH = outcome.result.canvas.height

        fun band(
            x: Float,
            width: Float,
            depth: Int,
        ) = GroupLayout(Rect(origin = Point(x = x, y = -above(depth)), size = Size(width = width, height = totalH + above(depth))))
        val rectsOut = LinkedHashMap<GroupId, GroupLayout>(routed.groups)
        val bands = ArrayList<ActLaneBandSpec>()
        for (g in groups) {
            rectsOut[GroupId(g.id)] = band(x = left.getValue(g.id), width = right.getValue(g.id) - left.getValue(g.id), depth = g.depth)
            bands +=
                ActLaneBandSpec(
                    id = g.id,
                    title = g.title,
                    headerHeight = rowHeights[g.depth],
                    isDimension = g.isDimension,
                    isExternal = g.isExternal,
                    hasSubPartitions = true,
                    orientation = orientationOf(transposed),
                )
        }
        for (lane in lanes) {
            val r = outcome.laneRects.getValue(lane.id)
            val depth = depthOfColumn.getValue(lane.id)
            rectsOut[GroupId(lane.id)] = band(x = r.origin.x, width = r.size.width, depth = depth)
            bands += laneBand(lane = lane, height = headerHeight + above(depth))
        }
        return Outcome(
            layout = real(routed.copy(groups = rectsOut)),
            lanes = lanes,
            groups = groups,
            groupRowHeights = rowHeights,
            bands = bands,
        )
    }

    private fun orientationOf(transposed: Boolean): UmlActivityFrameGeometry.LaneOrientation =
        if (transposed) UmlActivityFrameGeometry.LaneOrientation.ROW else UmlActivityFrameGeometry.LaneOrientation.COLUMN

    /**
     * The room of every node along a horizontal flow: pin labels on the side of their pins (IN left, OUT right), and in
     * front of the node the estimated width of the widest incoming edge label, which would not fit between two nodes, and
     * the room of the frames around the node ([rooms]). Back edges and self loops reserve no label room: their label stands
     * at the loop, not in front of the target.
     */
    private fun axisPads(
        members: List<UmlActivityNode>,
        edges: List<UmlActivityEdge>,
        flow: LayoutFlow,
        rooms: Map<String, UmlActClusterLayout.LaneRoom>,
    ): Map<String, ActAxisPad> {
        val backEdges =
            ActLaneColumnPass.backEdgesOf(
                order = members.map { it.id },
                flows = edges.map { ActFlow(id = it.id, source = it.sourceId, target = it.targetId) },
            )
        val labelRoom = HashMap<String, Float>()
        for (e in edges) {
            if (e.sourceId == e.targetId || e.id in backEdges) continue
            val label = activityEdgeLabel(guard = e.guard, weight = e.weight) ?: continue
            val room = (label.length * LABEL_CHAR_PX + LABEL_PAD - ActLaneColumnPass.ROW_GAP).coerceIn(0f, MAX_LABEL_ROOM)
            labelRoom[e.targetId] = maxOf(labelRoom[e.targetId] ?: 0f, room)
        }
        return members.associate { n ->
            val directions = n.pins.map { it.direction }.toSet()
            val inRoom = if (UmlPinDirection.IN in directions) ACT_PIN_LABEL_ROOM else 0f
            val outRoom = if (UmlPinDirection.OUT in directions) ACT_PIN_LABEL_ROOM else 0f
            // `Left` is mirrored: the side towards the predecessors is the right one.
            val before = if (flow == LayoutFlow.Right) inRoom else outRoom
            val after = if (flow == LayoutFlow.Right) outRoom else inRoom
            val room = rooms[n.id]
            n.id to
                ActAxisPad(
                    lead = before + (labelRoom[n.id] ?: 0f) + (room?.lead ?: 0f),
                    trail = after + (room?.trail ?: 0f),
                )
        }
    }

    /** The router decides the exit and entry side of an edge from the node kind; every other UML kind is a plain box. */
    internal fun toRouterKind(kind: UmlActivityNodeKind): ActRouteNodeKind =
        when (kind) {
            UmlActivityNodeKind.DECISION -> ActRouteNodeKind.DECISION
            UmlActivityNodeKind.MERGE -> ActRouteNodeKind.MERGE
            UmlActivityNodeKind.ACTIVITY_FINAL -> ActRouteNodeKind.FINAL
            UmlActivityNodeKind.FLOW_FINAL -> ActRouteNodeKind.FLOW_FINAL
            UmlActivityNodeKind.INITIAL,
            UmlActivityNodeKind.FORK,
            UmlActivityNodeKind.JOIN,
            UmlActivityNodeKind.ACTION,
            UmlActivityNodeKind.OBJECT,
            UmlActivityNodeKind.DATA_STORE,
            UmlActivityNodeKind.ACTIVITY_PARAMETER,
            UmlActivityNodeKind.CALL_BEHAVIOR,
            UmlActivityNodeKind.SEND_SIGNAL,
            UmlActivityNodeKind.ACCEPT_EVENT,
            UmlActivityNodeKind.ACCEPT_TIME_EVENT,
            UmlActivityNodeKind.CREATE_OBJECT,
            UmlActivityNodeKind.DESTROY_OBJECT,
            UmlActivityNodeKind.READ_SELF,
            UmlActivityNodeKind.VALUE_SPECIFICATION,
            UmlActivityNodeKind.RAISE_EXCEPTION,
            UmlActivityNodeKind.BROADCAST_SIGNAL,
            UmlActivityNodeKind.READ_VARIABLE,
            UmlActivityNodeKind.ADD_VARIABLE_VALUE,
            UmlActivityNodeKind.REMOVE_VARIABLE_VALUE,
            UmlActivityNodeKind.CLEAR_VARIABLE,
            UmlActivityNodeKind.READ_STRUCTURAL_FEATURE,
            UmlActivityNodeKind.CLEAR_STRUCTURAL_FEATURE,
            UmlActivityNodeKind.ADD_STRUCTURAL_FEATURE_VALUE,
            UmlActivityNodeKind.REMOVE_STRUCTURAL_FEATURE_VALUE,
            UmlActivityNodeKind.READ_LINK,
            UmlActivityNodeKind.CREATE_LINK,
            UmlActivityNodeKind.DESTROY_LINK,
            UmlActivityNodeKind.CLEAR_ASSOCIATION,
            UmlActivityNodeKind.CONDITIONAL_NODE,
            UmlActivityNodeKind.LOOP_NODE,
            UmlActivityNodeKind.SEQUENCE_NODE,
            -> ActRouteNodeKind.BOX
        }

    /** Lines of a lane title, wrapped to the lane width and never shortened; one rule for all renderers. */
    fun laneTitleLines(
        title: String,
        laneWidthPx: Float,
    ): List<String> = ActTextWrap.wrapActName(text = title, maxWidthPx = laneWidthPx - 16f, maxLines = 6)
}
