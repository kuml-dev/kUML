package dev.kuml.layout.bridge

import dev.kuml.core.model.KumlElement
import dev.kuml.core.model.layout.LayoutCodes
import dev.kuml.core.model.layout.LayoutFlow
import dev.kuml.layout.EdgeId
import dev.kuml.layout.EdgeRoute
import dev.kuml.layout.GroupId
import dev.kuml.layout.Insets
import dev.kuml.layout.LayoutDirection
import dev.kuml.layout.LayoutGroup
import dev.kuml.layout.LayoutResult
import dev.kuml.layout.LayoutWarning
import dev.kuml.layout.NodeId
import dev.kuml.layout.NodeLayout
import dev.kuml.layout.Point
import dev.kuml.layout.Rect
import dev.kuml.layout.Size
import dev.kuml.layout.bridge.uml.UmlActivityFrameGeometry
import dev.kuml.layout.bridge.uml.UmlStructuredControlGeometry
import dev.kuml.uml.UmlActivity
import dev.kuml.uml.UmlActivityEdge
import dev.kuml.uml.UmlActivityNode
import dev.kuml.uml.UmlActivityNodeKind
import dev.kuml.uml.UmlExpansionNode
import dev.kuml.uml.canOwnChildren
import dev.kuml.uml.isExpansionRegion
import dev.kuml.uml.isStructuredControlKind

/**
 * Interruptible regions and structured activity nodes as frames (UML-0093).
 *
 * Two halves that must agree, both driven by one [Analysis]:
 *
 * - **Before the layout** (`UmlLayoutBridge.toLayoutGraph`): a structured node with children becomes a compound group
 *   (ELK lays the children out inside it and reserves the header room); the node itself is no layout node. An edge that
 *   ends at such a node is moved to the entry or exit child ([Analysis.remapped]). A region becomes a compound group too
 *   when that is safe (all members have the same parent, no member is in a second region, the activity has no swimlanes);
 *   otherwise it is drawn later as the bounding box of its members.
 * - **After the layout** (`UmlActivityFrameGeometry.fitAuto`): [bands] reads the frames from the groups (or computes the
 *   bounding boxes when the lane pass moved the nodes), cuts the edges that end at a structured node at its frame, inserts
 *   the frame as the node's bounds and marks the interrupting edges.
 *
 * Expansion regions (UML 2.5.1 16.12) are structured nodes with expansion nodes on their frame ([UmlActExpansionLayout]):
 * an edge between a region and its own content at an expansion node is not given to the engine
 * ([Analysis.internalEdges]); [bands] synthesises its route. An outer edge at an expansion node is moved to the child that
 * node feeds (or is fed by).
 *
 * Guard: a diagram without regions and without structured nodes gives [Analysis.EMPTY]; nothing else of this object runs,
 * so such a diagram stays byte-identical. Every walk is bounded ([MAX_NODES], [MAX_REGIONS_TOTAL], depth
 * [UmlActivityFrameGeometry.MAX_STRUCT_DEPTH]) and iterative where the input could be hostile.
 */
internal object UmlActClusterLayout {
    private const val MAX_NODES = 5000
    private const val MAX_REGIONS_TOTAL = 128
    private const val MAX_AFFECTED = 8
    internal const val NAME_CHAR_PX = 7.2f
    private const val KEYWORD_CHAR_PX = 6.6f
    private const val NAME_MAX_WIDTH = 600f
    private const val EPS = 0.01f

    class RegionInfo(
        val id: String,
        val name: String,
        val activityId: String,
        val members: List<String>,
        val interruptingEdgeIds: List<String>,
        /** `true` if the region is a compound group of the layout; `false` if it is drawn as a bounding box. */
        val clustered: Boolean,
    )

    class Analysis(
        /** Structured node with at least one child and a valid nesting: its direct children in declaration order. */
        val clusters: Map<String, List<String>>,
        /** Nesting level of every cluster, 1 for a top-level one. */
        val depth: Map<String, Int>,
        /** Child node to the cluster that owns it (only valid clusters). */
        val parentOf: Map<String, String>,
        val regions: List<RegionInfo>,
        /** Structured nodes that are drawn flat (cycle or deeper than the limit). */
        val invalid: List<String>,
        /** Structured nodes (valid or not) that have pins; pins are not drawn on a frame. */
        val withPins: List<String>,
        /** The elements with the edges moved to the entry/exit child of a cluster; structural edges are gone. */
        val remapped: List<KumlElement>,
        /** Expansion regions drawn as frames (also without children): their expansion nodes. */
        val expansions: Map<String, List<UmlExpansionNode>> = emptyMap(),
        /** Edges between an expansion region and its content at an expansion node; routed after the layout. */
        val internalEdges: List<UmlActivityEdge> = emptyList(),
        /** Conditional, loop and sequence nodes drawn as frames (wave D7). */
        val controls: Map<String, UmlActivityNode> = emptyMap(),
    ) {
        val isEmpty: Boolean get() = clusters.isEmpty() && regions.isEmpty() && invalid.isEmpty() && expansions.isEmpty()

        /** The clustered region a node belongs to, if any. */
        val regionOf: Map<String, String> =
            regions
                .filter { it.clustered }
                .flatMap { r -> r.members.map { it to r.id } }
                .toMap()

        fun descendantsOf(id: String): Set<String> {
            val out = LinkedHashSet<String>()
            val stack = ArrayDeque<String>()
            stack.addLast(id)
            while (stack.isNotEmpty() && out.size <= MAX_NODES) {
                val cur = stack.removeLast()
                for (c in clusters[cur].orEmpty()) if (out.add(c)) stack.addLast(c)
            }
            return out
        }
    }

    val EMPTY: Analysis =
        Analysis(
            clusters = emptyMap(),
            depth = emptyMap(),
            parentOf = emptyMap(),
            regions = emptyList(),
            invalid = emptyList(),
            withPins = emptyList(),
            remapped = emptyList(),
        )

    /** `true` if the elements hold a region or a structured node: only then something of this pass runs. */
    fun hasClusters(elements: List<KumlElement>): Boolean =
        elements.any { (it is UmlActivity && it.regions.isNotEmpty()) || (it is UmlActivityNode && it.isStructured) }

    @Suppress("LongMethod", "CyclomaticComplexMethod")
    fun analyze(elements: List<KumlElement>): Analysis {
        if (!hasClusters(elements)) return EMPTY
        val activities = elements.filterIsInstance<UmlActivity>()
        val nodes = elements.filterIsInstance<UmlActivityNode>().distinctBy { it.id }.take(MAX_NODES)
        val byId = nodes.associateBy { it.id }
        val candidates =
            nodes.filter { it.canOwnChildren }.map { it.id }.toSet()

        fun rawParent(n: UmlActivityNode): String? =
            n.parentNodeId?.takeIf { it != n.id && it in candidates && n.kind != UmlActivityNodeKind.ACTIVITY_PARAMETER }

        // Nesting depth of a candidate; 0 means cycle or too deep (drawn flat).
        fun chainDepth(id: String): Int {
            var cur = id
            var d = 1
            val seen = HashSet<String>()
            seen.add(cur)
            while (true) {
                val p = byId[cur]?.let(::rawParent) ?: return d
                if (!seen.add(p)) return 0
                d++
                if (d > UmlActivityFrameGeometry.MAX_STRUCT_DEPTH) return 0
                cur = p
            }
        }
        val depthOf = HashMap<String, Int>()
        val invalid = ArrayList<String>()
        for (n in nodes) {
            if (n.id !in candidates) continue
            val d = chainDepth(n.id)
            if (d == 0) invalid += n.id else depthOf[n.id] = d
        }
        val childrenOf = LinkedHashMap<String, MutableList<String>>()
        for (n in nodes) {
            val p = rawParent(n) ?: continue
            if (p in depthOf) childrenOf.getOrPut(p) { ArrayList() }.add(n.id)
        }
        val clusters = childrenOf.mapValues { it.value.toList() }
        val parentOf = HashMap<String, String>()
        for ((p, kids) in clusters) for (k in kids) parentOf[k] = p

        val expansions =
            nodes
                .filter { it.isExpansionRegion && it.id in depthOf }
                .associate { it.id to it.expansionNodes.take(UmlExpansionNode.MAX_EXPANSION_NODES) }
        val frameDepth = depthOf.filterKeys { it in clusters || it in expansions }
        val withPins =
            nodes
                .filter {
                    it.id in candidates &&
                        it.pins.isNotEmpty() &&
                        (it.id in clusters || it.id in expansions) &&
                        !it.kind.isStructuredControlKind
                }.map { it.id }
        val controls = nodes.filter { it.kind.isStructuredControlKind && it.id in clusters }.associateBy { it.id }

        // Regions.
        val knownRegionIds = activities.flatMap { a -> a.regions.map { it.id } }.toSet()
        val seenRegions = HashSet<String>()
        val regions = ArrayList<RegionInfo>()
        for (a in activities) {
            for (r in a.regions.take(UmlActivity.MAX_REGIONS)) {
                if (regions.size >= MAX_REGIONS_TOTAL) break
                if (!seenRegions.add(r.id)) continue
                val members =
                    nodes.filter { r.id in it.regionIds && it.kind != UmlActivityNodeKind.ACTIVITY_PARAMETER }
                val parents = members.map { parentOf[it.id] }.distinct()
                val clustered =
                    members.isNotEmpty() &&
                        a.partitions.isEmpty() &&
                        parents.size == 1 &&
                        members.all { m -> m.regionIds.count { it in knownRegionIds } <= 1 }
                regions +=
                    RegionInfo(
                        id = r.id,
                        name = r.name,
                        activityId = a.id,
                        members = members.map { it.id },
                        interruptingEdgeIds = r.interruptingEdgeIds.take(dev.kuml.uml.UmlInterruptibleRegion.MAX_INTERRUPTING_EDGES),
                        clustered = clustered,
                    )
            }
        }

        val analysisNoEdges =
            Analysis(
                clusters = clusters,
                depth = frameDepth,
                parentOf = parentOf,
                regions = regions,
                invalid = invalid,
                withPins = withPins,
                remapped = elements,
                expansions = expansions,
                controls = controls,
            )
        return if (clusters.isEmpty() && expansions.isEmpty()) {
            analysisNoEdges
        } else {
            analysisNoEdges.withEdges(elements = elements, byId = byId)
        }
    }

    private fun Analysis.withEdges(
        elements: List<KumlElement>,
        byId: Map<String, UmlActivityNode>,
    ): Analysis {
        val edgesAll = elements.filterIsInstance<UmlActivityEdge>()
        val descendants = HashMap<String, Set<String>>()

        fun desc(id: String) = descendants.getOrPut(id) { descendantsOf(id) }

        fun entry(
            id: String,
            level: Int = 0,
        ): String {
            val kids = clusters[id] ?: return id
            if (level > UmlActivityFrameGeometry.MAX_STRUCT_DEPTH) return id
            val kidSet = kids.toSet()
            val hasIncoming = edgesAll.filter { it.targetId in kidSet && it.sourceId in kidSet }.map { it.targetId }.toSet()
            val pick =
                kids.firstOrNull { byId[it]?.kind == UmlActivityNodeKind.INITIAL }
                    ?: kids.firstOrNull { it !in hasIncoming }
                    ?: kids.first()
            return entry(pick, level + 1)
        }

        fun exit(
            id: String,
            level: Int = 0,
        ): String {
            val kids = clusters[id] ?: return id
            if (level > UmlActivityFrameGeometry.MAX_STRUCT_DEPTH) return id
            val kidSet = kids.toSet()
            val hasOutgoing = edgesAll.filter { it.targetId in kidSet && it.sourceId in kidSet }.map { it.sourceId }.toSet()
            val pick = kids.lastOrNull { it !in hasOutgoing } ?: kids.last()
            return exit(pick, level + 1)
        }

        fun isExpansionPin(
            nodeId: String,
            pinId: String?,
        ): Boolean = pinId != null && expansions[nodeId]?.any { it.id == pinId } == true

        // Expansion node ID -> the first child it feeds (input) or is fed by (output).
        val partnerOf = HashMap<String, String>()
        for (e in edgesAll) {
            if (isExpansionPin(e.sourceId, e.sourcePinId) && e.targetId in desc(e.sourceId)) {
                partnerOf.getOrPut(e.sourcePinId.orEmpty()) { e.targetId }
            }
            if (isExpansionPin(e.targetId, e.targetPinId) && e.sourceId in desc(e.targetId)) {
                partnerOf.getOrPut(e.targetPinId.orEmpty()) { e.sourceId }
            }
        }

        val internal = ArrayList<UmlActivityEdge>()
        val out = ArrayList<KumlElement>(elements.size)
        for (e in elements) {
            if (e !is UmlActivityEdge) {
                out += e
                continue
            }
            // An edge between a region and itself or its content at an expansion node is routed after the layout.
            val inner =
                (
                    isExpansionPin(e.sourceId, e.sourcePinId) &&
                        (e.targetId == e.sourceId || e.targetId in desc(e.sourceId))
                ) ||
                    (
                        isExpansionPin(e.targetId, e.targetPinId) &&
                            (e.sourceId == e.targetId || e.sourceId in desc(e.targetId))
                    )
            if (inner) {
                internal += e
                continue
            }
            if (e.sourceId !in clusters && e.targetId !in clusters) {
                out += e
                continue
            }
            // Structural edge: container to its own content, or a loop on the container. Not drawn.
            val structural =
                e.sourceId == e.targetId ||
                    (e.sourceId in clusters && e.targetId in desc(e.sourceId)) ||
                    (e.targetId in clusters && e.sourceId in desc(e.targetId))
            if (structural) continue
            val fedBy = e.sourcePinId?.takeIf { isExpansionPin(e.sourceId, it) }?.let { partnerOf[it] }
            val feeds = e.targetPinId?.takeIf { isExpansionPin(e.targetId, it) }?.let { partnerOf[it] }
            val s = if (e.sourceId in clusters) exit(fedBy ?: e.sourceId) else e.sourceId
            val t = if (e.targetId in clusters) entry(feeds ?: e.targetId) else e.targetId
            out += e.copy(sourceId = s, targetId = t)
        }
        out +=
            UmlStructuredControlGeometry.orderingEdges(
                clusters = clusters,
                byId = byId,
                existing = edgesAll,
                entry = { entry(it) },
                exit = { exit(it) },
            )
        return Analysis(
            clusters = clusters,
            depth = depth,
            parentOf = parentOf,
            regions = regions,
            invalid = invalid,
            withPins = withPins,
            remapped = out,
            expansions = expansions,
            internalEdges = internal,
            controls = controls,
        )
    }

    // ---- Before the layout ----------------------------------------------------------------------------------------

    /**
     * The compound groups for the layout graph, outer before inner. [frameGroupOf] is the group of the activity frame
     * of a node (grouped diagrams only). The group of a node is [containerOf].
     */
    fun groups(
        analysis: Analysis,
        nameOf: (String) -> String,
        flow: LayoutDirection = LayoutDirection.TopToBottom,
        frameGroupOf: (String) -> GroupId?,
    ): List<LayoutGroup> {
        val out = ArrayList<Pair<Int, LayoutGroup>>()
        for ((id, level) in analysis.depth) {
            if (id !in analysis.clusters) continue
            // Expansion regions need room between the content and the cell rows for the arrow heads.
            val room = if (id in analysis.expansions) UmlActivityFrameGeometry.EXPANSION_ROOM else 0f
            val sideways = flow == LayoutDirection.LeftToRight || flow == LayoutDirection.RightToLeft
            val across = if (sideways) room else 0f
            val along = if (sideways) 0f else room
            val control = analysis.controls[id]
            val topExtra = control?.let(UmlStructuredControlGeometry::topExtra) ?: 0f
            val leftExtra = control?.let(UmlStructuredControlGeometry::leftExtra) ?: 0f
            out +=
                level to
                LayoutGroup(
                    id = GroupId(id),
                    parent = containerOf(analysis = analysis, nodeId = id, frameGroupOf = frameGroupOf),
                    padding =
                        Insets(
                            top = UmlActivityFrameGeometry.STRUCT_TOP_PAD + topExtra,
                            right = UmlActivityFrameGeometry.STRUCT_PAD + across,
                            bottom = UmlActivityFrameGeometry.STRUCT_PAD + along,
                            left = UmlActivityFrameGeometry.STRUCT_PAD + across + leftExtra,
                        ),
                    layoutAsCompound = true,
                    minSize = groupMinSize(id = id, analysis = analysis, name = nameOf(id), flow = flow),
                )
        }
        for (r in analysis.regions) {
            if (!r.clustered) continue
            val first = r.members.first()
            val top =
                UmlActivityFrameGeometry.REGION_PAD +
                    if (r.name.isBlank()) 0f else UmlActivityFrameGeometry.REGION_HEAD
            // Level: below its parent structured group, above the nodes of the region.
            val level = (analysis.parentOf[first]?.let { analysis.depth[it] } ?: 0) + 1
            out +=
                (level * 2 - 1) to
                LayoutGroup(
                    id = GroupId(r.id),
                    parent = analysis.parentOf[first]?.let(::GroupId) ?: frameGroupOf(first),
                    padding =
                        Insets(
                            top = top,
                            right = UmlActivityFrameGeometry.REGION_PAD,
                            bottom = UmlActivityFrameGeometry.REGION_PAD,
                            left = UmlActivityFrameGeometry.REGION_PAD,
                        ),
                    layoutAsCompound = true,
                    minSize = Size(width = nameWidth(r.name), height = top + UmlActivityFrameGeometry.REGION_PAD),
                )
        }
        // Outer before inner: a group whose parent is another new group comes after it.
        val byId = out.associate { it.second.id to it.second }
        val ordered = ArrayList<LayoutGroup>()
        val done = HashSet<GroupId>()

        fun place(g: LayoutGroup) {
            if (g.id in done) return
            val p = g.parent
            if (p != null && p in byId && p != g.id) place(byId.getValue(p))
            if (done.add(g.id)) ordered += g
        }
        // Bounded: nesting is at most four structured levels plus the regions between them.
        for ((_, g) in out.sortedBy { it.first }) place(g)
        return ordered
    }

    private fun groupMinSize(
        id: String,
        analysis: Analysis,
        name: String,
        flow: LayoutDirection,
    ): Size {
        val cells = analysis.expansions[id]?.let { UmlActExpansionLayout.minSize(nodes = it, flow = flow) } ?: Size(width = 0f, height = 0f)
        return Size(
            width =
                maxOf(
                    UmlActivityFrameGeometry.STRUCT_MIN_W,
                    nameWidth(name),
                    sideMin(id = id, analysis = analysis, name = name),
                    cells.width,
                    keywordWidth(analysis.controls[id]),
                ),
            height = maxOf(UmlActivityFrameGeometry.STRUCT_MIN_H, cells.height),
        )
    }

    /** The group a node (or cluster, or region group) sits in; `null` for the top level. */
    fun containerOf(
        analysis: Analysis,
        nodeId: String,
        frameGroupOf: (String) -> GroupId?,
    ): GroupId? =
        analysis.regionOf[nodeId]?.let(::GroupId)
            ?: analysis.parentOf[nodeId]?.let(::GroupId)
            ?: frameGroupOf(nodeId)

    /**
     * UML-0094: does an edge connect the inside of cluster [id] with the outside (the edges in `remapped` already end at
     * the entry/exit child)? Such an edge crosses the header strip, so the frame needs room for the text beside it.
     */
    private fun needsSideRoom(
        id: String,
        analysis: Analysis,
    ): Boolean {
        val inside = analysis.descendantsOf(id)
        return (analysis.remapped.filterIsInstance<UmlActivityEdge>() + analysis.internalEdges)
            .any { (it.sourceId in inside) != (it.targetId in inside) }
    }

    private fun sideMin(
        id: String,
        analysis: Analysis,
        name: String,
    ): Float = if (needsSideRoom(id = id, analysis = analysis)) UmlActivityFrameGeometry.structHeaderSideMinWidth(name) else 0f

    /** Width the first header line of a control node needs (keyword and flags), 0 for other nodes. */
    private fun keywordWidth(node: UmlActivityNode?): Float =
        if (node == null) {
            0f
        } else {
            minOf(UmlStructuredControlGeometry.headerKeyword(node).length * KEYWORD_CHAR_PX + 32f, NAME_MAX_WIDTH)
        }

    private fun nameWidth(name: String): Float = if (name.isBlank()) 0f else minOf(name.length * NAME_CHAR_PX + 24f, NAME_MAX_WIDTH)

    // ---- With swimlanes ---------------------------------------------------------------------------------------------

    /**
     * The room a node reserves for the frames around it in the lane pass, in its orientation: [lead] and [trail] along the
     * flow (towards the predecessors and successors), [left] and [right] across it (real top and bottom for rows).
     */
    class LaneRoom(
        val lead: Float,
        val trail: Float,
        val left: Float,
        val right: Float,
    )

    /** The node sets of all frames: the content of every structured node and region. */
    fun laneBlocks(analysis: Analysis): List<Set<String>> =
        if (analysis.isEmpty) {
            emptyList()
        } else {
            analysis.clusters.keys.map { analysis.descendantsOf(it) } +
                analysis.regions.map { r -> r.members.toSet() + r.members.flatMap { analysis.descendantsOf(it) } }
        }

    /** Real paddings and minimum width of one frame around its [content]. */
    private class FrameRoom(
        val content: Set<String>,
        val top: Float,
        val bottom: Float,
        /** Padding at the left and right; [cells] is the extra room there or at top and bottom, on the flow sides. */
        val side: Float,
        val cells: Float,
        val minWidth: Float,
        val minHeight: Float,
    )

    /**
     * The lane pass places single nodes and knows no frames, so every node of a frame reserves the padding of that frame:
     * the first nodes of its inner flow in front, the last ones behind, all of them across. Nested frames add up. A frame
     * that is wider or higher than its content (name, minimum size) reserves the difference too. Only [members] get room.
     */
    fun laneRooms(
        analysis: Analysis,
        elements: List<KumlElement>,
        members: List<UmlActivityNode>,
        layout: LayoutResult,
        flow: LayoutFlow,
    ): Map<String, LaneRoom> {
        if (analysis.isEmpty) return emptyMap()
        val rows = flow == LayoutFlow.Right || flow == LayoutFlow.Left
        val sizes = members.mapNotNull { n -> layout.nodes[NodeId(n.id)]?.let { n.id to it.bounds.size } }.toMap()
        val names = elements.filterIsInstance<UmlActivityNode>().associate { it.id to it.name }
        val flows = analysis.remapped.filterIsInstance<UmlActivityEdge>().filter { it.sourceId != it.targetId }
        val engineFlow =
            when (flow) {
                LayoutFlow.Down -> LayoutDirection.TopToBottom
                LayoutFlow.Up -> LayoutDirection.BottomToTop
                LayoutFlow.Right -> LayoutDirection.LeftToRight
                LayoutFlow.Left -> LayoutDirection.RightToLeft
            }
        val frames = ArrayList<FrameRoom>()
        for (id in analysis.clusters.keys) {
            val name = names[id].orEmpty()
            val cells = analysis.expansions[id]?.let { UmlActExpansionLayout.minSize(nodes = it, flow = engineFlow) }
            frames +=
                FrameRoom(
                    content = analysis.descendantsOf(id),
                    top =
                        UmlActivityFrameGeometry.STRUCT_TOP_PAD + (
                            analysis.controls[id]?.let(
                                UmlStructuredControlGeometry::topExtra,
                            ) ?: 0f
                        ),
                    bottom = UmlActivityFrameGeometry.STRUCT_PAD,
                    side = UmlActivityFrameGeometry.STRUCT_PAD,
                    cells = if (cells != null) UmlActivityFrameGeometry.EXPANSION_ROOM else 0f,
                    minWidth =
                        maxOf(
                            UmlActivityFrameGeometry.STRUCT_MIN_W,
                            nameWidth(name),
                            sideMin(id = id, analysis = analysis, name = name),
                            cells?.width ?: 0f,
                            keywordWidth(analysis.controls[id]),
                        ),
                    minHeight = maxOf(UmlActivityFrameGeometry.STRUCT_MIN_H, cells?.height ?: 0f),
                )
        }
        for (r in analysis.regions) {
            frames +=
                FrameRoom(
                    content = r.members.toSet() + r.members.flatMap { analysis.descendantsOf(it) },
                    top =
                        UmlActivityFrameGeometry.REGION_PAD +
                            if (r.name.isBlank()) 0f else UmlActivityFrameGeometry.REGION_HEAD,
                    bottom = UmlActivityFrameGeometry.REGION_PAD,
                    side = UmlActivityFrameGeometry.REGION_PAD,
                    cells = 0f,
                    minWidth = nameWidth(r.name),
                    minHeight = 0f,
                )
        }

        val lead = HashMap<String, Float>()
        val trail = HashMap<String, Float>()
        val left = HashMap<String, Float>()
        val right = HashMap<String, Float>()

        fun HashMap<String, Float>.add(
            id: String,
            v: Float,
        ) {
            if (v > 0f) this[id] = (this[id] ?: 0f) + v
        }
        for (f in frames) {
            val inner = f.content.filter { it in sizes }.toSet()
            if (inner.isEmpty()) continue
            val innerFlows = flows.filter { it.sourceId in inner && it.targetId in inner }
            val targets = innerFlows.map { it.targetId }.toSet()
            val sources = innerFlows.map { it.sourceId }.toSet()
            val entries = inner.filter { it !in targets }
            val exits = inner.filter { it !in sources }
            val widest = inner.maxOf { sizes.getValue(it).width }
            // Lower bound of the content width: in a row two connected nodes stand side by side.
            val width =
                if (rows && innerFlows.isNotEmpty()) {
                    2 * inner.minOf { sizes.getValue(it).width } + ActLaneColumnPass.ROW_GAP
                } else {
                    widest
                }
            val extraW = maxOf(0f, (f.minWidth - width - 2 * f.side) / 2f)
            val extraH = maxOf(0f, f.minHeight - inner.maxOf { sizes.getValue(it).height } - f.top - f.bottom)
            if (rows) {
                for (id in entries) lead.add(id = id, v = f.side + f.cells + extraW)
                for (id in exits) trail.add(id = id, v = f.side + f.cells + extraW)
                for (id in inner) {
                    left.add(id = id, v = f.top)
                    // a frame grows downwards to its minimum height
                    right.add(id = id, v = f.bottom + extraH)
                }
            } else {
                val up = flow == LayoutFlow.Up
                for (id in entries) lead.add(id = id, v = (if (up) f.bottom + extraH else f.top) + f.cells)
                for (id in exits) trail.add(id = id, v = (if (up) f.top else f.bottom + extraH) + f.cells)
                for (id in inner) {
                    left.add(id = id, v = f.side + extraW)
                    right.add(id = id, v = f.side + extraW)
                }
            }
        }
        return (lead.keys + trail.keys + left.keys + right.keys).associateWith {
            LaneRoom(lead = lead[it] ?: 0f, trail = trail[it] ?: 0f, left = left[it] ?: 0f, right = right[it] ?: 0f)
        }
    }

    // ---- After the layout -----------------------------------------------------------------------------------------

    class Bands(
        val layout: LayoutResult,
        val regions: List<UmlActivityFrameGeometry.RegionBand>,
        val structured: List<UmlActivityFrameGeometry.StructuredBand>,
        val interrupts: List<UmlActivityFrameGeometry.InterruptMark>,
    ) {
        /** Every rectangle that has to lie inside the activity frame. */
        fun rects(): List<Rect> = regions.map { it.rect } + structured.map { it.rect }
    }

    /**
     * The frames in [layout] coordinates. [useGroups] is `true` if the groups the engine made for the clusters are valid
     * (no lane pass moved the nodes since); otherwise the frames are the bounding boxes of the children.
     */
    @Suppress("LongMethod", "CyclomaticComplexMethod")
    fun bands(
        analysis: Analysis,
        elements: List<KumlElement>,
        layout: LayoutResult,
        useGroups: Boolean,
        snapFlow: LayoutDirection? = null,
    ): Bands {
        val rects = HashMap<String, Rect>()
        val nodesLayout = layout.nodes
        val framed = elements.filterIsInstance<UmlActivityNode>().filter { it.id in analysis.clusters || it.id in analysis.expansions }
        val names = framed.associate { it.id to it.name }
        val keywords =
            framed
                .filter { it.id in analysis.expansions }
                .associate { it.id to "\u00AB${it.expansionMode?.name?.lowercase()}\u00BB" }

        fun boundsOf(id: String): Rect? = rects[id] ?: nodesLayout[NodeId(id)]?.bounds

        fun topExtraOf(id: String): Float = analysis.controls[id]?.let(UmlStructuredControlGeometry::topExtra) ?: 0f

        fun boxOf(ids: List<String>): Rect? {
            val rs = ids.mapNotNull(::boundsOf)
            if (rs.isEmpty()) return null
            val l = rs.minOf { it.origin.x }
            val t = rs.minOf { it.origin.y }
            val r = rs.maxOf { it.origin.x + it.size.width }
            val b = rs.maxOf { it.origin.y + it.size.height }
            return Rect(origin = Point(x = l, y = t), size = Size(width = r - l, height = b - t))
        }
        for ((id, _) in analysis.depth.entries.sortedByDescending { it.value }) {
            if (id !in analysis.clusters) {
                // An expansion region without children is an ordinary layout node; its bounds are the frame.
                nodesLayout[NodeId(id)]?.let { rects[id] = it.bounds }
                continue
            }
            val fromGroup = if (useGroups) layout.groups[GroupId(id)]?.bounds else null
            val raw =
                fromGroup ?: boxOf(analysis.clusters.getValue(id))?.let {
                    Rect(
                        origin =
                            Point(
                                x = it.origin.x - UmlActivityFrameGeometry.STRUCT_PAD,
                                y = it.origin.y - UmlActivityFrameGeometry.STRUCT_TOP_PAD - topExtraOf(id),
                            ),
                        size =
                            Size(
                                width = it.size.width + 2 * UmlActivityFrameGeometry.STRUCT_PAD,
                                height =
                                    it.size.height + UmlActivityFrameGeometry.STRUCT_TOP_PAD + topExtraOf(id) +
                                        UmlActivityFrameGeometry.STRUCT_PAD,
                            ),
                    )
                } ?: continue
            rects[id] =
                enforceMin(
                    r = raw,
                    nameWidth = nameWidth(names[id].orEmpty()),
                    sideMin = maxOf(sideMin(id = id, analysis = analysis, name = names[id].orEmpty()), keywordWidth(analysis.controls[id])),
                    cells =
                        analysis.expansions[id]?.let {
                            UmlActExpansionLayout.minSize(nodes = it, flow = snapFlow ?: LayoutDirection.TopToBottom)
                        } ?: Size(width = 0f, height = 0f),
                )
        }
        val regionBands = ArrayList<UmlActivityFrameGeometry.RegionBand>()
        val regionRects = HashMap<String, Rect>()
        for (r in analysis.regions) {
            val named = r.name.isNotBlank()
            val fromGroup = if (useGroups && r.clustered) layout.groups[GroupId(r.id)]?.bounds else null
            val rect =
                fromGroup ?: boxOf(r.members)?.let { b ->
                    val width = maxOf(b.size.width + 2 * UmlActivityFrameGeometry.REGION_PAD, nameWidth(r.name))
                    val cx = b.origin.x + b.size.width / 2f
                    val lines =
                        if (named) {
                            UmlActivityFrameGeometry.regionLabelLines(name = r.name, widthPx = width).size.coerceAtLeast(1)
                        } else {
                            0
                        }
                    val head = UmlActivityFrameGeometry.REGION_HEAD * lines
                    Rect(
                        origin = Point(x = cx - width / 2f, y = b.origin.y - UmlActivityFrameGeometry.REGION_PAD - head),
                        size = Size(width = width, height = b.size.height + 2 * UmlActivityFrameGeometry.REGION_PAD + head),
                    )
                } ?: continue
            regionRects[r.id] = rect
            regionBands +=
                UmlActivityFrameGeometry.RegionBand(
                    id = r.id,
                    name = r.name,
                    rect = rect,
                    labelLines =
                        if (named) UmlActivityFrameGeometry.regionLabelLines(name = r.name, widthPx = rect.size.width) else emptyList(),
                )
        }

        val warnings = ArrayList<LayoutWarning>()
        val ordered =
            analysis.depth.entries
                .filter { it.key in rects }
                .sortedBy { it.value }
                .map { it.key }
        val centredBands =
            ordered.map { id ->
                UmlActivityFrameGeometry.StructuredBand(
                    id = id,
                    name = names[id].orEmpty(),
                    rect = rects.getValue(id),
                    headerHeight = UmlActivityFrameGeometry.STRUCT_HEAD,
                    keyword =
                        analysis.controls[id]?.let(UmlStructuredControlGeometry::headerKeyword)
                            ?: keywords[id]
                            ?: UmlActivityFrameGeometry.STRUCT_LABEL,
                    control =
                        analysis.controls[id]?.let { node ->
                            controlDetails(
                                node = node,
                                rect = rects.getValue(id),
                                kids = analysis.clusters[id].orEmpty(),
                                boundsOf = ::boundsOf,
                                flow = snapFlow,
                            )
                        },
                    expansion =
                        analysis.expansions[id]
                            ?.let { nodes ->
                                snapFlow?.let { UmlActExpansionLayout.glyphs(frame = rects.getValue(id), nodes = nodes, flow = it) }
                            }.orEmpty(),
                    labelAlign =
                        if (id in analysis.expansions) {
                            UmlActivityFrameGeometry.HeaderAlign.START
                        } else {
                            UmlActivityFrameGeometry.HeaderAlign.CENTER
                        },
                )
            }

        // Warnings: nodes inside a frame that do not belong to it.
        val placed = nodesLayout.entries.map { it.key.value to it.value.bounds }
        val paramIds =
            elements
                .filterIsInstance<UmlActivityNode>()
                .filter { it.kind == UmlActivityNodeKind.ACTIVITY_PARAMETER }
                .map { it.id }
                .toSet()

        fun foreignIn(
            rect: Rect,
            allowed: Set<String>,
        ): List<String> =
            placed
                .filter { (id, b) -> id !in allowed && id !in paramIds && contains(r = rect, p = centre(b)) }
                .map { it.first }

        for (r in analysis.regions) {
            val rect = regionRects[r.id] ?: continue
            val allowed = r.members.toSet() + r.members.flatMap { analysis.descendantsOf(it) } + analysis.clusters.keys
            val foreign = foreignIn(rect, allowed)
            if (foreign.isNotEmpty()) {
                warnings +=
                    LayoutWarning(
                        code = LayoutCodes.ACTIVITY_REGION_NOT_ENCLOSED,
                        message =
                            "interruptible region '${shortId(r.id)}' is drawn as the bounding box of its members, " +
                                "and the box also encloses ${foreign.size} node(s) that are not members",
                        affectedNodes = foreign.take(MAX_AFFECTED).map(::NodeId),
                    )
            }
        }
        for (id in ordered) {
            val allowed = analysis.descendantsOf(id) + id
            val foreign = foreignIn(rects.getValue(id), allowed)
            if (foreign.isNotEmpty()) {
                warnings +=
                    LayoutWarning(
                        code = LayoutCodes.ACTIVITY_STRUCTURED_NOT_NESTED,
                        message =
                            "structured node '${shortId(id)}' is drawn around its children, " +
                                "and the frame also encloses ${foreign.size} node(s) that are not its children",
                        affectedNodes = foreign.take(MAX_AFFECTED).map(::NodeId),
                    )
            }
        }
        if (analysis.invalid.isNotEmpty()) {
            warnings +=
                LayoutWarning(
                    code = LayoutCodes.ACTIVITY_STRUCTURED_NOT_NESTED,
                    message =
                        "${analysis.invalid.size} structured node(s) are nested in a cycle or deeper than " +
                            "${UmlActivityFrameGeometry.MAX_STRUCT_DEPTH} levels and are drawn flat, as actions",
                    affectedNodes = analysis.invalid.take(MAX_AFFECTED).map(::NodeId),
                )
        }
        val pinned = analysis.withPins.filter { it in rects }
        if (pinned.isNotEmpty()) {
            warnings +=
                LayoutWarning(
                    code = LayoutCodes.ACTIVITY_STRUCTURED_NOT_NESTED,
                    message = "${pinned.size} structured node(s) have pins; pins are not drawn on the frame of a structured node",
                    affectedNodes = pinned.take(MAX_AFFECTED).map(::NodeId),
                )
        }

        // New layout: frames as node bounds, cluster and region groups removed (the plan draws them), edges cut.
        val newNodes = LinkedHashMap(nodesLayout)
        for ((id, rect) in rects) newNodes[NodeId(id)] = NodeLayout(bounds = rect)
        val dropGroups = (analysis.clusters.keys + analysis.regions.map { it.id }).map { GroupId(it) }.toSet()
        val edgeEnds = elements.filterIsInstance<UmlActivityEdge>().associateBy { it.id }
        val newEdges = LinkedHashMap(layout.edges)
        for ((eid, route) in layout.edges) {
            val e = edgeEnds[eid.value] ?: continue
            var cur = route
            val tRect = rects[e.targetId]
            val sRect = rects[e.sourceId]
            if (tRect != null) cur = cut(route = cur, rect = tRect, atTarget = true)
            if (sRect != null) cur = cut(route = cur, rect = sRect, atTarget = false)
            if (cur !== route) newEdges[eid] = cur
        }
        // Expansion regions: pull the ends onto the cell rows and route the edges between a frame and its content.
        val bandById = centredBands.associateBy { it.id }
        var notSnapped = 0
        if (snapFlow != null && analysis.expansions.isNotEmpty()) {
            for ((eid, _) in layout.edges) {
                val e = edgeEnds[eid.value] ?: continue
                for (atTarget in listOf(true, false)) {
                    val nodeId = if (atTarget) e.targetId else e.sourceId
                    val pinId = (if (atTarget) e.targetPinId else e.sourcePinId) ?: continue
                    if (analysis.expansions[nodeId] == null && nodeId !in analysis.invalid) continue
                    val glyph = bandById[nodeId]?.expansion?.firstOrNull { it.id == pinId }
                    if (glyph == null) {
                        if (nodeId in analysis.invalid) notSnapped++
                        continue
                    }
                    val side = UmlActExpansionLayout.sideOf(flow = snapFlow, direction = glyph.direction)
                    val snapped =
                        UmlActExpansionLayout.snap(
                            route = newEdges.getValue(eid),
                            anchor = UmlActExpansionLayout.cellAnchor(glyph = glyph, side = side, outer = true),
                            side = side,
                            atTarget = atTarget,
                        )
                    if (snapped == null) notSnapped++ else newEdges[eid] = snapped
                }
            }
        }
        // Memoised: many edges of one region must not walk its content again and again.
        val descendants = HashMap<String, Set<String>>()
        for (e in analysis.internalEdges) {
            val route =
                internalRoute(
                    analysis = analysis,
                    edge = e,
                    bands = bandById,
                    rectOf = { boundsOf(it) },
                    contentOf = { id -> descendants.getOrPut(id) { analysis.descendantsOf(id) } },
                    snapFlow = snapFlow,
                )
            if (route != null) newEdges[EdgeId(e.id)] = route
        }
        if (notSnapped > 0) {
            warnings +=
                LayoutWarning(
                    code = LayoutCodes.ACTIVITY_EXPANSION_EDGE_NOT_SNAPPED,
                    message =
                        "$notSnapped edge end(s) at an expansion node could not be moved onto its cells and end at the node or frame",
                    affectedNodes = emptyList(),
                )
        }
        // UML-0090: a region name steps aside where an edge would cross it.
        val decidedRegions = regionBands.map { decideRegionLabel(band = it, routes = newEdges.values) }
        // UML-0094: the header text steps aside where an edge would cross it. Nothing below runs without clusters.
        val structuredBands =
            if (analysis.clusters.isEmpty()) {
                centredBands
            } else {
                // An expansion header stays at the left; the frame centre belongs to the expansion nodes.
                centredBands.map { if (it.id in analysis.expansions) it else decideHeader(band = it, routes = newEdges.values) }
            }
        val interrupts = ArrayList<UmlActivityFrameGeometry.InterruptMark>()
        for (r in analysis.regions) {
            val rect = regionRects[r.id] ?: continue
            for (eid in r.interruptingEdgeIds) {
                val route = newEdges[EdgeId(eid)] ?: continue
                interrupts += UmlActivityFrameGeometry.InterruptMark(edgeId = eid, center = boltCenter(route = route, rect = rect))
            }
        }
        val newLayout =
            layout.copy(
                nodes = newNodes,
                edges = newEdges,
                groups = layout.groups.filterKeys { it !in dropGroups },
                warnings = layout.warnings + warnings,
            )
        return Bands(layout = newLayout, regions = decidedRegions, structured = structuredBands, interrupts = interrupts)
    }

    /**
     * The route of an edge between an expansion region and itself or its content: from the cell (or border) of one end to
     * the cell or facing side of the other. Without [snapFlow] (LaTeX, Kuiver) the ends stay on the borders.
     */
    private fun internalRoute(
        analysis: Analysis,
        edge: UmlActivityEdge,
        bands: Map<String, UmlActivityFrameGeometry.StructuredBand>,
        rectOf: (String) -> Rect?,
        contentOf: (String) -> Set<String>,
        snapFlow: LayoutDirection?,
    ): EdgeRoute? {
        val sourceRect = rectOf(edge.sourceId) ?: return null
        val targetRect = rectOf(edge.targetId) ?: return null

        fun expansionNode(
            nodeId: String,
            pinId: String?,
        ): UmlExpansionNode? = analysis.expansions[nodeId]?.firstOrNull { it.id == pinId }
        val sourceNode = expansionNode(edge.sourceId, edge.sourcePinId)
        val targetNode = expansionNode(edge.targetId, edge.targetPinId)

        if (snapFlow == null) {
            val a = UmlActExpansionLayout.centre(sourceRect)
            val b = UmlActExpansionLayout.centre(targetRect)
            // Without cells: leave the source and enter the target on the sides that face the flow of the pair.
            val vertical = kotlin.math.abs(b.y - a.y) >= kotlin.math.abs(b.x - a.x)

            fun sideFor(
                node: UmlExpansionNode?,
                leaving: Boolean,
            ): UmlActExpansionLayout.Side {
                val flowSide =
                    when {
                        vertical && b.y >= a.y -> LayoutDirection.TopToBottom
                        vertical -> LayoutDirection.BottomToTop
                        b.x >= a.x -> LayoutDirection.LeftToRight
                        else -> LayoutDirection.RightToLeft
                    }
                val direction =
                    node?.direction
                        ?: if (leaving) dev.kuml.uml.UmlPinDirection.OUT else dev.kuml.uml.UmlPinDirection.IN
                return UmlActExpansionLayout.sideOf(flow = flowSide, direction = direction)
            }
            val sSide = sideFor(sourceNode, leaving = true)
            val tSide = sideFor(targetNode, leaving = false)
            return UmlActExpansionLayout.orthogonal(
                s = UmlActExpansionLayout.sideMiddle(r = sourceRect, side = sSide),
                t = UmlActExpansionLayout.sideMiddle(r = targetRect, side = tSide),
                vertical = sSide.horizontalBorder,
            )
        }

        fun side(node: UmlExpansionNode?): UmlActExpansionLayout.Side? =
            node?.let { UmlActExpansionLayout.sideOf(flow = snapFlow, direction = it.direction) }
        val sourceSide = side(sourceNode) ?: side(targetNode) ?: return null
        val targetSide = side(targetNode) ?: sourceSide

        fun end(
            nodeId: String,
            pinId: String?,
            node: UmlExpansionNode?,
            side: UmlActExpansionLayout.Side,
            rect: Rect,
            otherId: String,
        ): Point {
            if (node == null) return UmlActExpansionLayout.sideMiddle(r = rect, side = side)
            val glyph =
                bands[nodeId]?.expansion?.firstOrNull { it.id == pinId }
                    ?: return UmlActExpansionLayout.sideMiddle(r = rect, side = side)
            // Inside the frame when the other end is this region or its content, else outside (an inner region).
            val outer = otherId != nodeId && otherId !in contentOf(nodeId)
            return UmlActExpansionLayout.cellAnchor(glyph = glyph, side = side, outer = outer)
        }
        return UmlActExpansionLayout.orthogonal(
            s = end(edge.sourceId, edge.sourcePinId, sourceNode, sourceSide, sourceRect, edge.targetId),
            t = end(edge.targetId, edge.targetPinId, targetNode, targetSide, targetRect, edge.sourceId),
            vertical = sourceSide.horizontalBorder,
        )
    }

    /** [layout] without the groups the engine made for clusters and regions (stale after the lane pass moved the nodes). */
    fun withoutClusterGroups(
        layout: LayoutResult,
        analysis: Analysis,
    ): LayoutResult {
        val drop = (analysis.clusters.keys + analysis.regions.map { it.id }).map { GroupId(it) }.toSet()
        return layout.copy(groups = layout.groups.filterKeys { it !in drop })
    }

    /** The sections, badges and pins of a frame of a control node, in layout coordinates. */
    @Suppress("LongMethod", "CyclomaticComplexMethod")
    private fun controlDetails(
        node: UmlActivityNode,
        rect: Rect,
        kids: List<String>,
        boundsOf: (String) -> Rect?,
        flow: LayoutDirection?,
    ): UmlActivityFrameGeometry.ControlDetails {
        val geo = UmlStructuredControlGeometry
        val kidSet = kids.toSet()
        val left = rect.origin.x
        val top = rect.origin.y
        val right = left + rect.size.width
        val bottom = top + rect.size.height
        val bodyTop = top + UmlActivityFrameGeometry.STRUCT_HEAD + if (geo.varsLine(node).isEmpty()) 0f else geo.VARS_LINE_H
        val lines = ArrayList<UmlActivityFrameGeometry.ControlLine>()
        val labels = ArrayList<UmlActivityFrameGeometry.ControlLabel>()
        val badges = ArrayList<UmlActivityFrameGeometry.ControlBadge>()

        fun boxOf(ids: List<String>): Rect? {
            val rs = ids.filter { it in kidSet }.mapNotNull(boundsOf)
            if (rs.isEmpty()) return null
            val l = rs.minOf { it.origin.x }
            val t = rs.minOf { it.origin.y }
            val r = rs.maxOf { it.origin.x + it.size.width }
            val b = rs.maxOf { it.origin.y + it.size.height }
            return Rect(origin = Point(x = l, y = t), size = Size(width = r - l, height = b - t))
        }
        val placed = geo.sections(node).mapNotNull { s -> boxOf(s.memberIds.take(64))?.let { s to it } }
        val horizontal =
            when (flow) {
                LayoutDirection.LeftToRight, LayoutDirection.RightToLeft -> true
                LayoutDirection.TopToBottom, LayoutDirection.BottomToTop -> false
                else ->
                    placed.size > 1 &&
                        (
                            placed
                                .last()
                                .second.origin.x -
                                placed
                                    .first()
                                    .second.origin.x
                        ) >
                        (
                            placed
                                .last()
                                .second.origin.y -
                                placed
                                    .first()
                                    .second.origin.y
                        )
            }
        for ((i, pair) in placed.withIndex()) {
            val (section, box) = pair
            val width = if (section.clauseStart) geo.CLAUSE_DIVIDER else geo.SECTION_DIVIDER
            if (!horizontal) {
                var y = bodyTop
                if (i > 0) {
                    val prev = placed[i - 1].second
                    val prevEnd = prev.origin.y + prev.size.height
                    y = maxOf(prevEnd + 1f, minOf((prevEnd + box.origin.y) / 2f, box.origin.y - geo.SECTION_LABEL_H - 2f))
                    lines +=
                        UmlActivityFrameGeometry.ControlLine(
                            from = Point(x = left, y = y),
                            to = Point(x = right, y = y),
                            strokeWidth = width,
                        )
                }
                labels +=
                    UmlActivityFrameGeometry.ControlLabel(
                        origin = Point(x = left + geo.SECTION_PAD, y = y + 11f),
                        text = section.label,
                        title = section.title,
                    )
            } else {
                var x = left
                if (i > 0) {
                    val prev = placed[i - 1].second
                    val prevEnd = prev.origin.x + prev.size.width
                    x = maxOf(prevEnd + 1f, (prevEnd + box.origin.x) / 2f)
                    lines +=
                        UmlActivityFrameGeometry.ControlLine(
                            from = Point(x = x, y = bodyTop),
                            to = Point(x = x, y = bottom),
                            strokeWidth = width,
                        )
                }
                labels +=
                    UmlActivityFrameGeometry.ControlLabel(
                        origin = Point(x = x + geo.SECTION_PAD, y = bodyTop + 11f),
                        text = section.label,
                        title = section.title,
                    )
            }
        }
        if (node.kind == UmlActivityNodeKind.SEQUENCE_NODE) {
            val order = geo.sequenceOrder(node = node, childIds = kidSet)
            for ((i, id) in order.withIndex()) {
                val b = boundsOf(id) ?: continue
                val d = geo.BADGE_DIAMETER
                badges +=
                    UmlActivityFrameGeometry.ControlBadge(
                        childId = id,
                        ordinal = i + 1,
                        center = Point(x = b.origin.x - geo.BADGE_OFFSET - d / 2f, y = b.origin.y - geo.BADGE_OFFSET - d / 2f),
                        title = "Step ${i + 1} of ${order.size}",
                    )
            }
        }
        val hidden = node.loopVariablePinIds.toSet()
        val shown = node.pins.take(dev.kuml.uml.UmlPin.MAX_PER_ACTION).filter { it.id !in hidden }
        val pins = ArrayList<UmlActivityFrameGeometry.ControlPin>()
        for (dir in listOf(dev.kuml.uml.UmlPinDirection.IN, dev.kuml.uml.UmlPinDirection.OUT)) {
            val group = shown.filter { it.direction == dir }
            val span = (bottom - 10f) - (bodyTop + 10f)
            for ((i, pin) in group.withIndex()) {
                val cy = if (group.size == 1) (bodyTop + bottom) / 2f else bodyTop + 10f + span * i / (group.size - 1)
                val cx = if (dir == dev.kuml.uml.UmlPinDirection.IN) left else right
                val h = geo.FRAME_PIN_SIZE / 2f
                pins +=
                    UmlActivityFrameGeometry.ControlPin(
                        id = pin.id,
                        name = pin.name,
                        direction = dir,
                        rect =
                            Rect(
                                origin = Point(x = cx - h, y = cy - h),
                                size = Size(width = geo.FRAME_PIN_SIZE, height = geo.FRAME_PIN_SIZE),
                            ),
                        label = pin.displayLabel(),
                    )
            }
        }
        return UmlActivityFrameGeometry.ControlDetails(
            kind = node.kind,
            varsLine = geo.varsLine(node),
            lines = lines,
            labels = labels,
            badges = badges,
            pins = pins,
        )
    }

    private fun enforceMin(
        r: Rect,
        nameWidth: Float,
        sideMin: Float,
        cells: Size,
    ): Rect {
        val w = maxOf(r.size.width, UmlActivityFrameGeometry.STRUCT_MIN_W, nameWidth, sideMin, cells.width)
        val h = maxOf(r.size.height, UmlActivityFrameGeometry.STRUCT_MIN_H, cells.height)
        if (w == r.size.width && h == r.size.height) return r
        return Rect(origin = Point(x = r.origin.x - (w - r.size.width) / 2f, y = r.origin.y), size = Size(width = w, height = h))
    }

    private fun shortId(id: String): String = if (id.length > 40) id.take(39) + "…" else id

    private fun centre(r: Rect) = Point(x = r.origin.x + r.size.width / 2f, y = r.origin.y + r.size.height / 2f)

    private fun contains(
        r: Rect,
        p: Point,
    ): Boolean =
        p.x >= r.origin.x - EPS &&
            p.x <= r.origin.x + r.size.width + EPS &&
            p.y >= r.origin.y - EPS &&
            p.y <= r.origin.y + r.size.height + EPS

    private fun polyline(route: EdgeRoute): List<Point> =
        when (route) {
            is EdgeRoute.Direct -> listOf(route.source, route.target)
            is EdgeRoute.OrthogonalRounded -> listOf(route.source) + route.waypoints + route.target
            is EdgeRoute.TreeRounded -> listOf(route.source) + route.waypoints + route.target
            is EdgeRoute.Bezier -> listOf(route.source, route.target)
        }

    /**
     * The point where the segment [a]-[b] crosses the border of [rect], when exactly one end is inside; the crossing in the
     * direction a to b (leaving: exit, entering: entry). `null` otherwise.
     */
    internal fun crossing(
        a: Point,
        b: Point,
        rect: Rect,
    ): Point? {
        val aIn = contains(r = rect, p = a)
        val bIn = contains(r = rect, p = b)
        if (aIn == bIn) return null
        var tMin = 0f
        var tMax = 1f
        var empty = false

        fun slab(
            from: Float,
            to: Float,
            lo: Float,
            hi: Float,
        ) {
            val d = to - from
            if (d == 0f) {
                if (from < lo || from > hi) empty = true
                return
            }
            val t1 = (lo - from) / d
            val t2 = (hi - from) / d
            tMin = maxOf(tMin, minOf(t1, t2))
            tMax = minOf(tMax, maxOf(t1, t2))
        }
        slab(a.x, b.x, rect.origin.x, rect.origin.x + rect.size.width)
        slab(a.y, b.y, rect.origin.y, rect.origin.y + rect.size.height)
        if (empty || tMin > tMax) return null
        val t = if (aIn) tMax else tMin
        return Point(x = a.x + (b.x - a.x) * t, y = a.y + (b.y - a.y) * t)
    }

    /** Cuts [route] where it enters (at the target) or leaves (at the source) [rect]. Returns [route] itself if it does not. */
    internal fun cut(
        route: EdgeRoute,
        rect: Rect,
        atTarget: Boolean,
    ): EdgeRoute {
        if (route is EdgeRoute.Bezier) return route
        val pts = if (atTarget) polyline(route) else polyline(route).reversed()
        if (pts.isEmpty() || contains(r = rect, p = pts.first())) return route
        var cutAt = -1
        var p: Point? = null
        for (i in 1 until pts.size) {
            val c = crossing(a = pts[i - 1], b = pts[i], rect = rect)
            if (c != null) {
                cutAt = i
                p = c
                break
            }
        }
        if (p == null) return route
        val kept = pts.subList(0, cutAt) + p
        val ordered = if (atTarget) kept else kept.reversed()
        val src = ordered.first()
        val tgt = ordered.last()
        val mid = ordered.subList(1, ordered.size - 1)
        return when (route) {
            is EdgeRoute.Direct ->
                if (mid.isEmpty()) {
                    route.copy(source = src, target = tgt)
                } else {
                    EdgeRoute.OrthogonalRounded(source = src, target = tgt, waypoints = mid, cornerRadiusPx = 0f)
                }
            is EdgeRoute.OrthogonalRounded -> route.copy(source = src, target = tgt, waypoints = mid)
            is EdgeRoute.TreeRounded -> route.copy(source = src, target = tgt, waypoints = mid)
            is EdgeRoute.Bezier -> route
        }
    }

    /**
     * UML-0094: where the header text of [band] sits so that no edge of [routes] crosses it. The text is centred; when an
     * edge crosses that, it moves to the left or right end (the side with more room to the edges); when both ends are hit as
     * well, the position with the fewest hits is taken and the two text lines get a narrow filled box each (`labelKnockout`,
     * the emergency case). The edges are never moved. A frame that an edge enters from outside is made wide enough before
     * the layout ([structHeaderSideMinWidth]), so the emergency case is rare.
     */
    internal fun decideHeader(
        band: UmlActivityFrameGeometry.StructuredBand,
        routes: Collection<EdgeRoute>,
    ): UmlActivityFrameGeometry.StructuredBand {
        val box = UmlActivityFrameGeometry.structLabelRect(band)
        val y0 = box.origin.y
        val y1 = box.origin.y + box.size.height
        val spans = ArrayList<ClosedFloatingPointRange<Float>>()
        for (route in routes) {
            val pts = controlPolygon(route)
            for (i in 1 until pts.size) {
                clipSegmentToBand(a = pts[i - 1], b = pts[i], y0 = y0, y1 = y1)?.let { spans += it }
            }
        }
        if (spans.isEmpty()) return band

        fun textSpan(align: UmlActivityFrameGeometry.HeaderAlign): ClosedFloatingPointRange<Float> {
            val r = UmlActivityFrameGeometry.structLabelRect(band.copy(labelAlign = align))
            return (r.origin.x - UmlActivityFrameGeometry.STRUCT_LABEL_CLEAR)..(
                r.origin.x + r.size.width + UmlActivityFrameGeometry.STRUCT_LABEL_CLEAR
            )
        }

        fun hitCount(align: UmlActivityFrameGeometry.HeaderAlign): Int {
            val t = textSpan(align)
            return spans.count { it.start <= t.endInclusive && it.endInclusive >= t.start }
        }

        fun gap(align: UmlActivityFrameGeometry.HeaderAlign): Float {
            val t = textSpan(align)
            return spans.minOf { maxOf(t.start - it.endInclusive, it.start - t.endInclusive) }
        }

        val order =
            listOf(
                UmlActivityFrameGeometry.HeaderAlign.CENTER,
                UmlActivityFrameGeometry.HeaderAlign.START,
                UmlActivityFrameGeometry.HeaderAlign.END,
            )
        val hits = order.associateWith { hitCount(it) }
        if (hits.getValue(UmlActivityFrameGeometry.HeaderAlign.CENTER) == 0) return band
        val start = UmlActivityFrameGeometry.HeaderAlign.START
        val end = UmlActivityFrameGeometry.HeaderAlign.END
        val startFree = hits.getValue(start) == 0
        val endFree = hits.getValue(end) == 0
        return when {
            startFree && endFree -> band.copy(labelAlign = if (gap(start) >= gap(end)) start else end)
            startFree -> band.copy(labelAlign = start)
            endFree -> band.copy(labelAlign = end)
            else -> band.copy(labelAlign = order.minByOrNull { hits.getValue(it) } ?: order.first(), labelKnockout = true)
        }
    }

    /**
     * UML-0090: where the name of [band] sits so that no edge of [routes] crosses it: at the left; if an edge crosses it
     * there, at the right; if both ends are crossed, at the left with a filled box behind each line. Edges are not moved.
     */
    internal fun decideRegionLabel(
        band: UmlActivityFrameGeometry.RegionBand,
        routes: Collection<EdgeRoute>,
    ): UmlActivityFrameGeometry.RegionBand {
        if (band.labelLines.isEmpty()) return band
        val y0 = band.rect.origin.y
        val y1 = y0 + UmlActivityFrameGeometry.REGION_HEAD * band.labelLines.size
        val spans = ArrayList<ClosedFloatingPointRange<Float>>()
        for (route in routes) {
            val pts = controlPolygon(route)
            for (i in 1 until pts.size) {
                clipSegmentToBand(a = pts[i - 1], b = pts[i], y0 = y0, y1 = y1)?.let { spans += it }
            }
        }
        if (spans.isEmpty()) return band

        fun free(candidate: UmlActivityFrameGeometry.RegionBand): Boolean {
            val boxes = UmlActivityFrameGeometry.regionLabelLineRects(candidate)
            val l = boxes.minOf { it.origin.x } - UmlActivityFrameGeometry.STRUCT_LABEL_CLEAR
            val r = boxes.maxOf { it.origin.x + it.size.width } + UmlActivityFrameGeometry.STRUCT_LABEL_CLEAR
            return spans.none { it.start <= r && it.endInclusive >= l }
        }
        if (free(band)) return band
        val atEnd = band.copy(labelAlign = UmlActivityFrameGeometry.HeaderAlign.END)
        return if (free(atEnd)) atEnd else band.copy(labelKnockout = true)
    }

    /** The points of [route] as a polygon; a Bezier curve by its control polygon (a safe over-estimate for the hit test). */
    private fun controlPolygon(route: EdgeRoute): List<Point> =
        when (route) {
            is EdgeRoute.Bezier -> listOf(route.source) + route.controlPoints + route.target
            else -> polyline(route)
        }

    /**
     * The x extent of the part of the segment [a]-[b] that lies between the horizontal lines [y0] and [y1]; `null` when
     * none does, or when a coordinate is not finite. A segment parallel to the lines counts completely if it lies between them.
     */
    internal fun clipSegmentToBand(
        a: Point,
        b: Point,
        y0: Float,
        y1: Float,
    ): ClosedFloatingPointRange<Float>? {
        if (!(a.x.isFinite() && a.y.isFinite() && b.x.isFinite() && b.y.isFinite())) return null
        val dy = b.y - a.y
        var t0 = 0f
        var t1 = 1f
        if (dy == 0f) {
            if (a.y < y0 || a.y > y1) return null
        } else {
            val ta = (y0 - a.y) / dy
            val tb = (y1 - a.y) / dy
            t0 = maxOf(t0, minOf(ta, tb))
            t1 = minOf(t1, maxOf(ta, tb))
            if (t0 > t1) return null
        }
        val xa = a.x + (b.x - a.x) * t0
        val xb = a.x + (b.x - a.x) * t1
        return minOf(xa, xb)..maxOf(xa, xb)
    }

    /** The bolt sits where the route first crosses the region border; else in the middle of its longest segment. */
    internal fun boltCenter(
        route: EdgeRoute,
        rect: Rect,
    ): Point {
        val pts = polyline(route)
        for (i in 1 until pts.size) {
            crossing(a = pts[i - 1], b = pts[i], rect = rect)?.let { return it }
        }
        var best = 0f
        var at = pts.first()
        for (i in 1 until pts.size) {
            val dx = pts[i].x - pts[i - 1].x
            val dy = pts[i].y - pts[i - 1].y
            val len = dx * dx + dy * dy
            if (len > best) {
                best = len
                at = Point(x = (pts[i].x + pts[i - 1].x) / 2f, y = (pts[i].y + pts[i - 1].y) / 2f)
            }
        }
        return at
    }
}
