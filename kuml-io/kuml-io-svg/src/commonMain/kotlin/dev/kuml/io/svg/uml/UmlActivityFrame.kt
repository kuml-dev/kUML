package dev.kuml.io.svg.uml

import dev.kuml.core.model.KumlElement
import dev.kuml.io.svg.DIAGRAM_FRAME_INSET_PX
import dev.kuml.io.svg.SvgBuilder
import dev.kuml.io.svg.fmt2
import dev.kuml.layout.EdgeRoute
import dev.kuml.layout.LayoutResult
import dev.kuml.layout.NodeId
import dev.kuml.layout.Point
import dev.kuml.layout.Rect
import dev.kuml.layout.Size
import dev.kuml.uml.ParameterDirection
import dev.kuml.uml.UmlActivity
import dev.kuml.uml.UmlActivityEdge
import dev.kuml.uml.UmlActivityNode
import dev.kuml.uml.UmlActivityNodeKind
import dev.kuml.uml.UmlParameter
import dev.kuml.uml.UmlPinDirection
import dev.kuml.uml.displayLabel
import kotlin.math.abs

/**
 * The activity frame with its parameter nodes (UML-0076). The layout engine sees parameter nodes as ordinary nodes and
 * knows no frame; this step runs after the layout and before the shapes and pins are bound:
 *
 * - the frame is the bounding box of all other nodes plus a margin and a header for the name; the margin on a side is
 *   at least [SIDE_MARGIN] and reaches past half the widest parameter node of that side, so the nodes (centred on the
 *   edge) do not cover the content,
 * - every parameter node moves onto the frame edge (`IN`/`INOUT` left, `OUT`/`RETURN` right), to the height of the
 *   first node or pin it is connected to (the height the engine gave it if it has no edge), pushed apart to at least
 *   [MIN_NODE_PITCH],
 * - the edges of parameter nodes are routed again (three orthogonal segments), because the move invalidates them,
 * - the canvas is fitted to the frame, the nodes and the other content (top and bottom tight, left and right never
 *   smaller), so the empty ranks the engine reserved for the parameter nodes do not remain.
 *
 * All coordinates here are layout coordinates (without the render padding). At most [UmlActivity.MAX_PARAMETERS]
 * parameter nodes are placed; further ones stay where the engine put them.
 */
internal object UmlActivityFrame {
    const val SIDE_MARGIN: Float = 48f
    const val HEADER_ONE_LINE: Float = 36f
    const val HEADER_TWO_LINES: Float = 52f
    const val BOTTOM_MARGIN: Float = 24f
    const val MIN_NODE_PITCH: Float = 36f
    const val MIN_FRAME_WIDTH: Float = 160f
    const val MAX_EXTRA_HEADER_CHARS: Int = 120
    private const val EDGE_CLEAR_LEFT = 10f
    private const val EDGE_CLEAR_TOP = 22f
    private const val EDGE_CLEAR_OTHER = 10f
    private const val NODE_EDGE_PAD = 14f
    private const val NODE_CLEARANCE = 24f
    private const val TITLE_CHAR_PX = 7.6f
    private const val SMALL_CHAR_PX = 6.2f
    private const val CORNER_RADIUS = 4f
    private const val HEADER_ROOM = 24f
    private const val HEADER_ROOM_TWO = 38f

    /** What the renderer needs to draw the frame, in layout coordinates after the fit. */
    data class Plan(
        val activity: UmlActivity,
        val frame: Rect,
        /** Second header line: the parameters without a node, or `null`. */
        val extraLine: String?,
    )

    class Fit(
        val layout: LayoutResult,
        val plan: Plan,
    )

    /** The fit, or `null` when [elements] hold no activity (the layout is then used unchanged). */
    fun fit(
        layout: LayoutResult,
        elements: List<KumlElement>,
        padding: Float,
    ): Fit? {
        val activity = elements.filterIsInstance<UmlActivity>().firstOrNull() ?: return null
        val activityNodes = elements.filterIsInstance<UmlActivityNode>()
        val paramNodes =
            activityNodes
                .filter { it.kind == UmlActivityNodeKind.ACTIVITY_PARAMETER && NodeId(it.id) in layout.nodes }
                .take(UmlActivity.MAX_PARAMETERS)
        val paramIds = paramNodes.map { it.id }.toSet()
        val parametersById = activity.parameters.associateBy { it.id }

        val others =
            layout.nodes
                .filterKeys { it.value !in paramIds }
                .values
                .map { it.bounds }
        val box =
            if (others.isEmpty()) {
                Rect(origin = Point(x = 0f, y = 0f), size = Size(width = 0f, height = 0f))
            } else {
                val l = others.minOf { it.origin.x }
                val t = others.minOf { it.origin.y }
                val r = others.maxOf { it.origin.x + it.size.width }
                val b = others.maxOf { it.origin.y + it.size.height }
                Rect(origin = Point(x = l, y = t), size = Size(width = r - l, height = b - t))
            }

        val shownIds = elements.filterIsInstance<UmlActivityNode>().mapNotNull { it.parameterId }.toSet()
        val extra =
            activity.parameters
                .take(UmlActivity.MAX_PARAMETERS)
                .filter { it.id !in shownIds }
                .joinToString(", ") { it.displayLabel() }
        val extraLine =
            extra.takeIf { it.isNotEmpty() }?.let {
                if (it.length >
                    MAX_EXTRA_HEADER_CHARS
                ) {
                    it.take(MAX_EXTRA_HEADER_CHARS - 1) + "…"
                } else {
                    it
                }
            }
        val topPad = if (extraLine == null) HEADER_ONE_LINE else HEADER_TWO_LINES
        val headerRoom = if (extraLine == null) HEADER_ROOM else HEADER_ROOM_TWO

        val minWidth =
            maxOf(
                MIN_FRAME_WIDTH,
                activity.name.length * TITLE_CHAR_PX + 16f,
                (extraLine?.length ?: 0) * SMALL_CHAR_PX + 16f,
            )
        // Parameter nodes: side by direction.
        val paramInfo =
            paramNodes.map { node ->
                val bounds = layout.nodes.getValue(NodeId(node.id)).bounds
                Triple(node, bounds, isLeft(parametersById[node.parameterId]))
            }
        val leftMargin =
            maxOf(SIDE_MARGIN, (paramInfo.filter { it.third }.maxOfOrNull { it.second.size.width } ?: 0f) / 2f + NODE_CLEARANCE)
        val rightMargin =
            maxOf(
                SIDE_MARGIN,
                (paramInfo.filterNot { it.third }.maxOfOrNull { it.second.size.width } ?: 0f) / 2f + NODE_CLEARANCE,
            )
        val left = box.origin.x - leftMargin
        val top = box.origin.y - topPad
        val width = maxOf(box.size.width + leftMargin + rightMargin, minWidth)
        val right = left + width
        val lo = top + headerRoom + NODE_EDGE_PAD
        val boxBottom = box.origin.y + box.size.height

        val nodeById = activityNodes.associateBy { it.id }
        val boundsOfOthers =
            layout.nodes
                .filterKeys { it.value !in paramIds }
                .mapKeys { it.key.value }
                .mapValues { it.value.bounds }
        val edges = elements.filterIsInstance<UmlActivityEdge>()

        /** The height the node wants: that of the first node or pin it is connected to, else the engine's. */
        fun desiredY(
            id: String,
            engineCentre: Float,
        ): Float {
            for (e in edges) {
                val otherIsTarget = e.sourceId == id && e.targetId !in paramIds
                val otherIsSource = e.targetId == id && e.sourceId !in paramIds
                if (!otherIsTarget && !otherIsSource) continue
                val otherId = if (otherIsTarget) e.targetId else e.sourceId
                val otherBounds = boundsOfOthers[otherId] ?: continue
                val pin =
                    UmlActivityPinBinding.attachment(
                        node = nodeById[otherId],
                        bounds = otherBounds,
                        pinId = if (otherIsTarget) e.targetPinId else e.sourcePinId,
                        expected = if (otherIsTarget) UmlPinDirection.IN else UmlPinDirection.OUT,
                    )
                return pin?.let { it.rect.origin.y + it.rect.size.height / 2f } ?: (otherBounds.origin.y + otherBounds.size.height / 2f)
            }
            return engineCentre
        }

        val leftSide = mutableSetOf<String>()
        val placed = mutableMapOf<String, Rect>()
        var bottom = boxBottom + BOTTOM_MARGIN
        for (side in listOf(true, false)) {
            val onSide =
                paramInfo
                    .filter { it.third == side }
                    .map { (node, b, _) -> Triple(node, b, desiredY(node.id, b.origin.y + b.size.height / 2f)) }
                    .sortedWith(compareBy({ it.third }, { it.first.id }))
            var prev = Float.NEGATIVE_INFINITY
            for ((node, b, wanted) in onSide) {
                val cy = maxOf(wanted.coerceIn(lo, maxOf(lo, boxBottom)), prev + MIN_NODE_PITCH)
                prev = cy
                val cx = if (side) left else right
                placed[node.id] = Rect(origin = Point(x = cx - b.size.width / 2f, y = cy - b.size.height / 2f), size = b.size)
                if (side) leftSide += node.id
                bottom = maxOf(bottom, cy + b.size.height / 2f + NODE_EDGE_PAD)
            }
        }
        val frame = Rect(origin = Point(x = left, y = top), size = Size(width = width, height = bottom - top))

        val newNodes =
            layout.nodes.mapValues { (id, nl) -> placed[id.value]?.let { nl.copy(bounds = it) } ?: nl }
        val edgeIndex = elements.filterIsInstance<UmlActivityEdge>().associateBy { it.id }
        val newEdges =
            layout.edges.mapValues { (id, route) ->
                val edge = edgeIndex[id.value]
                if (edge == null || (edge.sourceId !in paramIds && edge.targetId !in paramIds)) {
                    route
                } else {
                    paramRoute(edge = edge, boundsOf = { newNodes[NodeId(it)]?.bounds }, leftSide = leftSide, paramIds = paramIds) ?: route
                }
            }

        // Canvas: fitted to the content. Top and bottom are tight (the engine reserved ranks for the parameter nodes that
        // are gone now); left and right only grow, because guard labels may reach past the nodes.
        var minX = frame.origin.x
        var maxX = frame.origin.x + frame.size.width
        var minY = frame.origin.y
        var maxY = frame.origin.y + frame.size.height

        fun cover(r: Rect) {
            minX = minOf(minX, r.origin.x)
            maxX = maxOf(maxX, r.origin.x + r.size.width)
            minY = minOf(minY, r.origin.y)
            maxY = maxOf(maxY, r.origin.y + r.size.height)
        }
        placed.values.forEach(::cover)
        newNodes.filterKeys { it.value !in paramIds }.values.forEach { cover(it.bounds) }
        layout.groups.values.forEach { cover(it.bounds) }
        for ((id, route) in newEdges) {
            val e = edgeIndex[id.value]
            if (e != null && (e.sourceId in paramIds || e.targetId in paramIds)) continue
            for (p in listOf(route.source, route.target) + routePoints(route)) {
                minY = minOf(minY, p.y)
                maxY = maxOf(maxY, p.y)
            }
        }
        val targetX = maxOf(0f, EDGE_CLEAR_LEFT + DIAGRAM_FRAME_INSET_PX - padding)
        val targetY = maxOf(0f, EDGE_CLEAR_TOP - padding)
        val dx = maxOf(0f, targetX - minX)
        val dy = targetY - minY
        val canvasW = maxOf(layout.canvas.width + dx, maxX + dx + maxOf(0f, EDGE_CLEAR_OTHER + DIAGRAM_FRAME_INSET_PX - padding))
        val canvasH = maxY + dy + maxOf(0f, EDGE_CLEAR_OTHER - padding)
        val fitted =
            layout.copy(canvas = Size(width = canvasW, height = canvasH), nodes = newNodes, edges = newEdges)
        val shifted = if (dx == 0f && dy == 0f) fitted else shift(layout = fitted, dx = dx, dy = dy)
        val shiftedFrame = frame.copy(origin = Point(x = frame.origin.x + dx, y = frame.origin.y + dy))
        return Fit(layout = shifted, plan = Plan(activity = activity, frame = shiftedFrame, extraLine = extraLine))
    }

    private fun routePoints(route: EdgeRoute): List<Point> =
        when (route) {
            is EdgeRoute.Direct -> emptyList()
            is EdgeRoute.OrthogonalRounded -> route.waypoints
            is EdgeRoute.TreeRounded -> route.waypoints
            is EdgeRoute.Bezier -> route.controlPoints
        }

    private fun isLeft(parameter: UmlParameter?): Boolean =
        parameter == null || parameter.direction == ParameterDirection.IN || parameter.direction == ParameterDirection.INOUT

    /** Three orthogonal segments between the inner side of a parameter node and the facing side of the other node. */
    private fun paramRoute(
        edge: UmlActivityEdge,
        boundsOf: (String) -> Rect?,
        leftSide: Set<String>,
        paramIds: Set<String>,
    ): EdgeRoute? {
        val sb = boundsOf(edge.sourceId) ?: return null
        val tb = boundsOf(edge.targetId) ?: return null
        val sParam = edge.sourceId in paramIds
        val tParam = edge.targetId in paramIds

        fun inner(
            b: Rect,
            id: String,
        ): Point = Point(x = if (id in leftSide) b.origin.x + b.size.width else b.origin.x, y = b.origin.y + b.size.height / 2f)

        fun facing(
            b: Rect,
            paramOnLeft: Boolean,
            refY: Float,
        ): Point =
            Point(
                x = if (paramOnLeft) b.origin.x else b.origin.x + b.size.width,
                y = refY.coerceIn(b.origin.y + CORNER_RADIUS, b.origin.y + b.size.height - CORNER_RADIUS),
            )
        val start: Point
        val end: Point
        if (sParam && tParam) {
            start = inner(sb, edge.sourceId)
            end = inner(tb, edge.targetId)
        } else if (sParam) {
            start = inner(sb, edge.sourceId)
            end = facing(tb, paramOnLeft = edge.sourceId in leftSide, refY = start.y)
        } else {
            end = inner(tb, edge.targetId)
            start = facing(sb, paramOnLeft = edge.targetId in leftSide, refY = end.y)
        }
        val midX = (start.x + end.x) / 2f
        val waypoints =
            if (abs(start.y - end.y) < 0.5f) {
                emptyList()
            } else {
                listOf(Point(x = midX, y = start.y), Point(x = midX, y = end.y))
            }
        return EdgeRoute.OrthogonalRounded(source = start, target = end, waypoints = waypoints, cornerRadiusPx = CORNER_RADIUS)
    }

    private fun shift(
        layout: LayoutResult,
        dx: Float,
        dy: Float,
    ): LayoutResult {
        fun Point.s() = Point(x = x + dx, y = y + dy)
        val nodes =
            layout.nodes.mapValues { (_, nl) ->
                nl.copy(
                    bounds = nl.bounds.copy(origin = nl.bounds.origin.s()),
                    ports = nl.ports.mapValues { (_, p) -> p.s() },
                )
            }
        val edges =
            layout.edges.mapValues { (_, r) ->
                when (r) {
                    is EdgeRoute.Direct -> r.copy(source = r.source.s(), target = r.target.s())
                    is EdgeRoute.OrthogonalRounded ->
                        r.copy(
                            source = r.source.s(),
                            target = r.target.s(),
                            waypoints = r.waypoints.map { it.s() },
                        )
                    is EdgeRoute.TreeRounded -> r.copy(source = r.source.s(), target = r.target.s(), waypoints = r.waypoints.map { it.s() })
                    is EdgeRoute.Bezier ->
                        r.copy(
                            source = r.source.s(),
                            target = r.target.s(),
                            controlPoints = r.controlPoints.map { it.s() },
                        )
                }
            }
        val groups =
            layout.groups.mapValues { (_, g) -> g.copy(bounds = g.bounds.copy(origin = g.bounds.origin.s())) }
        return layout.copy(nodes = nodes, edges = edges, groups = groups)
    }
}

/**
 * Draws the activity frame: a rounded rectangle without fill, the name at the top left and, if there are parameters
 * without a node, a second line `name : Type, ...`. [padding] is the render padding added to layout coordinates.
 */
internal fun renderUmlActivityFrame(
    builder: SvgBuilder,
    plan: UmlActivityFrame.Plan,
    padding: Float,
) {
    val f = plan.frame
    builder.tag(name = "g", attrs = mapOf("class" to "kuml-activity-frame")) {
        tag(
            name = "rect",
            attrs =
                mapOf(
                    "x" to fmt2(f.origin.x + padding),
                    "y" to fmt2(f.origin.y + padding),
                    "width" to fmt2(f.size.width),
                    "height" to fmt2(f.size.height),
                    "rx" to "12",
                    "ry" to "12",
                    "class" to "kuml-ibd-frame kuml-activity-frame-box",
                ),
        )
        tag(
            name = "text",
            attrs =
                mapOf(
                    "class" to "kuml-title kuml-activity-frame-title",
                    "x" to fmt2(f.origin.x + padding + 8f),
                    "y" to fmt2(f.origin.y + padding + 18f),
                ),
        ) { text(plan.activity.name) }
        plan.extraLine?.let { line ->
            tag(
                name = "text",
                attrs =
                    mapOf(
                        "class" to "kuml-small kuml-activity-frame-params",
                        "x" to fmt2(f.origin.x + padding + 8f),
                        "y" to fmt2(f.origin.y + padding + 34f),
                    ),
            ) { text(line) }
        }
    }
}
