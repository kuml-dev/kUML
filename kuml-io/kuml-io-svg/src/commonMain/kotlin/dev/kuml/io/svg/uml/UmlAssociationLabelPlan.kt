package dev.kuml.io.svg.uml

import dev.kuml.core.model.KumlElement
import dev.kuml.io.svg.arrowDirection
import dev.kuml.io.svg.ownedDotCenter
import dev.kuml.io.svg.sourceArrowDirection
import dev.kuml.layout.EdgeRoute
import dev.kuml.layout.Point
import dev.kuml.layout.Rect
import dev.kuml.layout.Size
import dev.kuml.layout.bridge.label.LabelEnd
import dev.kuml.layout.bridge.label.LabelPlacer
import dev.kuml.layout.bridge.label.LabelRequest
import dev.kuml.layout.bridge.label.LabelRole
import dev.kuml.layout.bridge.label.PlacedLabel
import dev.kuml.layout.bridge.note.ObstacleIndex
import dev.kuml.layout.bridge.note.ObstacleKind
import dev.kuml.renderer.theme.core.KumlTheme
import dev.kuml.uml.AggregationKind
import dev.kuml.uml.UmlAssociation
import dev.kuml.uml.UmlAssociationClass
import dev.kuml.uml.UmlAssociationEnd
import dev.kuml.uml.UmlCommunicationPath
import dev.kuml.uml.UmlConnector
import dev.kuml.uml.UmlDependency
import dev.kuml.uml.UmlExtend
import dev.kuml.uml.UmlGeneralization
import dev.kuml.uml.UmlInclude
import dev.kuml.uml.UmlInterfaceRealization
import dev.kuml.uml.labelLines
import dev.kuml.uml.multiplicityLabel

/** Keys of the labels one association edge carries in a label plan. */
public object UmlLabelKeys {
    public const val CENTER: String = "center"
    public const val SOURCE_MULT: String = "srcMult"
    public const val SOURCE_ROLE: String = "srcRole"
    public const val TARGET_MULT: String = "tgtMult"
    public const val TARGET_ROLE: String = "tgtRole"
}

/**
 * Plans the labels of UML associations (name / stereotype in the middle, multiplicity and role at both ends) with the
 * shared [LabelPlacer] (PAL wave 2B-b): one cost-based placement instead of fixed offsets, so labels keep clear of
 * nodes, other labels and foreign edges. Sizes are estimated (font independent), as for notes.
 */
public object UmlAssociationLabelPlan {
    private const val CENTER_CHAR_PX = 6.6f
    private const val CENTER_LINE_PX = 15f
    private const val CENTER_PAD_PX = 8f
    private const val SMALL_CHAR_PX = 6f
    private const val SMALL_H_PX = 13f
    private const val SMALL_PAD_PX = 6f

    // Exactly the dot: label boxes carry their own padding; a larger obstacle pushes self-loop labels into each other.
    private const val DOT_OBSTACLE_PX = 6f

    /**
     * The plan for a UML [diagram] laid out as [layout] (no canvas padding); the same code path the SVG renderer uses.
     */
    public fun planFor(
        diagram: dev.kuml.core.model.KumlDiagram,
        layout: dev.kuml.layout.LayoutResult,
        theme: KumlTheme,
    ): Map<String, Map<String, PlacedLabel>> =
        planFor(
            layout = layout,
            elements =
                dev.kuml.io.svg.KumlSvgRenderer
                    .buildKumlElementIndex(diagram.elements),
            theme = theme,
            padding = 0f,
        )

    /** Plan for the edges of [layout] as drawn with canvas [padding]; keys of the result are edge ids. */
    internal fun planFor(
        layout: dev.kuml.layout.LayoutResult,
        elements: Map<String, KumlElement>,
        theme: KumlTheme,
        padding: Float,
        selfLoopPlan: Map<String, dev.kuml.layout.bridge.SelfLoopPlacement> =
            dev.kuml.layout.bridge.SelfLoopRouter
                .planAll(layout = layout, elementLookup = { id -> elements[id] }),
    ): Map<String, Map<String, PlacedLabel>> {
        val nodeLookup: (String) -> dev.kuml.layout.NodeLayout? = { id -> layout.nodes[dev.kuml.layout.NodeId(id)] }
        val drawn = LinkedHashMap<String, EdgeRoute>()
        for ((edgeId, route) in layout.edges) {
            val el = elements[edgeId.value] ?: continue
            drawn[edgeId.value] =
                dev.kuml.io.svg.KumlSvgRenderer.shiftRoute(
                    route =
                        dev.kuml.layout.bridge.SelfLoopRouter
                            .adjust(
                                element = el,
                                originalRoute = route,
                                nodeLookup = nodeLookup,
                                plan = selfLoopPlan,
                                edgeId = edgeId.value,
                            ),
                    dx = padding,
                )
        }
        val drawnNodes =
            layout.nodes.entries.associate { (id, nl) ->
                id.value to
                    nl.bounds.copy(origin = nl.bounds.origin.copy(x = nl.bounds.origin.x + padding, y = nl.bounds.origin.y + padding))
            }
        // Nacharbeit 132: the pocket between the legs of a loop above or below a class is not a label position.
        val pockets =
            selfLoopPlan.values
                .mapNotNull {
                    dev.kuml.layout.bridge.SelfLoopRouter
                        .verticalInterior(it)
                }.map {
                    it.copy(origin = Point(x = it.origin.x + padding, y = it.origin.y + padding))
                }
        val verticalLoops =
            selfLoopPlan
                .filterValues {
                    dev.kuml.layout.bridge.SelfLoopRouter
                        .verticalInterior(it) != null
                }.keys
        // UML-0003: labels keep clear of the template parameter boxes.
        val templateBoxes =
            drawnNodes.mapNotNull { (id, bounds) ->
                val params = (elements[id] as? dev.kuml.uml.UmlTemplateable)?.templateParameters.orEmpty()
                if (params.isEmpty()) return@mapNotNull null
                val box =
                    dev.kuml.layout.bridge.UmlTemplateGeometry
                        .boxSize(params)
                val out = dev.kuml.layout.bridge.UmlTemplateGeometry.TEMPLATE_OUT
                Rect(origin = Point(x = bounds.origin.x + bounds.size.width + out - box.width, y = bounds.origin.y - out), size = box)
            }
        return compute(
            routes = drawn,
            nodes = drawnNodes,
            elements = elements,
            theme = theme,
            fixedObstacles = pockets + templateBoxes,
            verticalLoops = verticalLoops,
        )
    }

    /**
     * @param routes the edges as drawn (padding already applied), by edge id
     * @param nodes node rectangles as drawn, by node id
     * @param elements the diagram's elements by id
     * @return placed labels per edge id (only edges with at least one label)
     */
    internal fun compute(
        routes: Map<String, EdgeRoute>,
        nodes: Map<String, Rect>,
        elements: Map<String, KumlElement>,
        theme: KumlTheme,
        fixedObstacles: List<Rect> = emptyList(),
        verticalLoops: Set<String> = emptySet(),
    ): Map<String, Map<String, PlacedLabel>> {
        // UML-0051: the labels are placed on the route as the renderer draws it, shortened by the qualifier boxes
        // (same helper as the renderer), and keep clear of those boxes.
        val qualifierBoxes = mutableListOf<Pair<String, Rect>>()
        val routes =
            routes.mapValues { (edgeId, route) ->
                val ends = qualifierEndsOf(elements[edgeId])
                if (ends.none { it.qualifiers.isNotEmpty() }) {
                    route
                } else {
                    val applied =
                        dev.kuml.layout.bridge.UmlQualifierGeometry
                            .apply(route = route, ends = ends)
                    applied.boxes.forEachIndexed { i, box -> qualifierBoxes += "qualifier#$edgeId#$i" to box.rect }
                    applied.route
                }
            }
        val index = ObstacleIndex()
        for ((owner, rect) in qualifierBoxes) index.addRect(kind = ObstacleKind.ROLE, r = rect, ownerId = owner)
        for ((id, r) in nodes.entries.sortedBy { it.key }) index.addRect(kind = ObstacleKind.NODE, r = r, ownerId = id)
        for ((i, rect) in fixedObstacles.withIndex()) index.addRect(kind = ObstacleKind.ROLE, r = rect, ownerId = "fixed#$i")
        val polylines = routes.entries.sortedBy { it.key }.associate { it.key to polylineOf(it.value) }
        for ((id, pts) in polylines) index.addPolyline(kind = ObstacleKind.EDGE, pts = pts, ownerId = id)
        addOwnedDotObstacles(index = index, routes = routes, elements = elements)

        val requests = ArrayList<LabelRequest>()
        for ((edgeId, pts) in polylines) {
            if (pts.size < 2) continue
            val lines: List<String>
            var ends: List<UmlAssociationEnd> = emptyList()
            when (val el = elements[edgeId]) {
                is UmlAssociation -> {
                    lines = listOfNotNull(StereotypeHelper.headerLabel(element = el, theme = theme.stereotypes), el.name)
                    ends = el.ends
                }
                is UmlAssociationClass -> {
                    lines = listOfNotNull(StereotypeHelper.headerLabel(element = el, theme = theme.stereotypes), el.name)
                    ends = el.ends
                }
                is UmlDependency -> lines = listOfNotNull(StereotypeHelper.headerLabel(element = el, theme = theme.stereotypes), el.name)
                is UmlConnector -> lines = listOfNotNull(StereotypeHelper.headerLabel(element = el, theme = theme.stereotypes), el.name)
                is UmlCommunicationPath ->
                    lines =
                        listOfNotNull(StereotypeHelper.headerLabel(element = el, theme = theme.stereotypes), el.name)
                is UmlGeneralization -> lines = listOfNotNull(StereotypeHelper.headerLabel(element = el, theme = theme.stereotypes))
                is UmlInterfaceRealization -> lines = listOfNotNull(StereotypeHelper.headerLabel(element = el, theme = theme.stereotypes))
                is dev.kuml.uml.UmlRealization ->
                    lines =
                        listOfNotNull(StereotypeHelper.headerLabel(element = el, theme = theme.stereotypes))
                is UmlInclude -> lines = listOf("«include»")
                is UmlExtend -> lines = listOf("«extend»")
                is dev.kuml.uml.UmlTemplateBinding -> lines = el.labelLines()
                is dev.kuml.uml.UmlSubstitution ->
                    lines = listOfNotNull(StereotypeHelper.headerLabel(element = el, theme = theme.stereotypes), "«substitute»")
                else -> continue
            }
            if (lines.isNotEmpty()) {
                requests +=
                    LabelRequest(
                        id = "$edgeId#${UmlLabelKeys.CENTER}",
                        role = LabelRole.EDGE_CENTER,
                        ownerId = edgeId,
                        size =
                            Size(
                                width = lines.maxOf { it.length } * CENTER_CHAR_PX + CENTER_PAD_PX,
                                height = lines.size * CENTER_LINE_PX,
                            ),
                        polyline = pts,
                    )
            }
            if (ends.size >= 2) {
                // Nacharbeit 132: a loop above or below its class: end labels outside the legs (source left, target right).
                val vertical = edgeId in verticalLoops
                requests +=
                    endRequests(edgeId = edgeId, end = ends[0], side = LabelEnd.SOURCE, pts = pts, outsideX = if (vertical) -1 else null)
                requests +=
                    endRequests(edgeId = edgeId, end = ends[1], side = LabelEnd.TARGET, pts = pts, outsideX = if (vertical) 1 else null)
            }
        }
        if (requests.isEmpty()) return emptyMap()
        val placed = LabelPlacer.place(requests = requests, index = index)
        val byEdge = LinkedHashMap<String, MutableMap<String, PlacedLabel>>()
        for ((id, label) in placed) {
            val (edgeId, key) = id.split('#', limit = 2).let { it[0] to it[1] }
            byEdge.getOrPut(edgeId) { LinkedHashMap() }[key] = label
        }
        return byEdge
    }

    /** The ends of a binary association or association class whose element may carry qualifiers; empty otherwise. */
    private fun qualifierEndsOf(element: KumlElement?): List<UmlAssociationEnd> =
        when (element) {
            is UmlAssociation -> element.ends
            is UmlAssociationClass -> element.ends
            else -> emptyList()
        }

    /**
     * Keeps labels off the ownership dots. Positions come from the same [ownedDotCenter] the renderer uses,
     * on the route itself (not the polyline), so Bezier tangents match.
     */
    private fun addOwnedDotObstacles(
        index: ObstacleIndex,
        routes: Map<String, EdgeRoute>,
        elements: Map<String, KumlElement>,
    ) {
        for ((edgeId, route) in routes.entries.sortedBy { it.key }) {
            val el = elements[edgeId]
            val ends: List<UmlAssociationEnd>
            val aggregation: AggregationKind
            when (el) {
                is UmlAssociation -> {
                    ends = el.ends
                    aggregation = el.aggregation
                }
                is UmlAssociationClass -> {
                    ends = el.ends
                    aggregation = el.aggregation
                }
                else -> continue
            }
            for ((i, end) in ends.take(2).withIndex()) {
                if (!end.ownedByClassifier) continue
                val (from, tip) = if (i == 0) route.sourceArrowDirection() else route.arrowDirection()
                val behindDiamond = i == 0 && aggregation != AggregationKind.NONE
                val c = ownedDotCenter(from = from, tip = tip, behindDiamond = behindDiamond) ?: continue
                index.addRect(
                    kind = ObstacleKind.ROLE,
                    r =
                        Rect(
                            origin = Point(x = c.x - DOT_OBSTACLE_PX / 2f, y = c.y - DOT_OBSTACLE_PX / 2f),
                            size = Size(width = DOT_OBSTACLE_PX, height = DOT_OBSTACLE_PX),
                        ),
                    ownerId = "dot#$edgeId#$i",
                )
            }
        }
    }

    private fun endRequests(
        edgeId: String,
        end: UmlAssociationEnd,
        side: LabelEnd,
        pts: List<Point>,
        outsideX: Int? = null,
    ): List<LabelRequest> {
        val out = ArrayList<LabelRequest>(2)
        val mult = end.multiplicityLabel()
        val prefix = if (side == LabelEnd.SOURCE) "src" else "tgt"
        if (mult != null) {
            out +=
                small(
                    id = "$edgeId#${prefix}Mult",
                    role = LabelRole.MULTIPLICITY,
                    edgeId = edgeId,
                    text = mult,
                    side = side,
                    pts = pts,
                    outsideX = outsideX,
                )
        }
        end.role?.let {
            out +=
                small(
                    id = "$edgeId#${prefix}Role",
                    role = LabelRole.ROLE,
                    edgeId = edgeId,
                    text = it,
                    side = side,
                    pts = pts,
                    outsideX = outsideX,
                )
        }
        return out
    }

    private fun small(
        id: String,
        role: LabelRole,
        edgeId: String,
        text: String,
        side: LabelEnd,
        pts: List<Point>,
        outsideX: Int? = null,
    ) = LabelRequest(
        id = id,
        role = role,
        ownerId = edgeId,
        size = Size(width = text.length * SMALL_CHAR_PX + SMALL_PAD_PX, height = SMALL_H_PX),
        polyline = pts,
        end = side,
        outsideX = outsideX,
    )

    private fun polylineOf(route: EdgeRoute): List<Point> =
        when (route) {
            is EdgeRoute.Direct -> listOf(route.source, route.target)
            is EdgeRoute.OrthogonalRounded -> listOf(route.source) + route.waypoints + listOf(route.target)
            is EdgeRoute.TreeRounded -> listOf(route.source) + route.waypoints + listOf(route.target)
            is EdgeRoute.Bezier -> listOf(route.source, route.target)
        }

    /** The rectangle's centre. */
    internal fun center(r: Rect): Point = Point(x = r.origin.x + r.size.width / 2f, y = r.origin.y + r.size.height / 2f)
}
