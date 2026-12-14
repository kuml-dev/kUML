package dev.kuml.layout.bridge

import dev.kuml.layout.EdgeRoute
import dev.kuml.layout.LayoutDirection
import dev.kuml.layout.Point
import dev.kuml.layout.Rect
import dev.kuml.layout.Size
import dev.kuml.layout.bridge.uml.UmlActivityFrameGeometry
import dev.kuml.uml.UmlExpansionNode
import dev.kuml.uml.UmlPinDirection
import kotlin.math.abs

/**
 * Geometry of the expansion nodes of an expansion region (UML 2.5.1 16.12): where the cell rows sit on the frame, how an
 * edge is pulled onto them and how an edge between a frame and its own content is routed. Pure functions, no recursion.
 */
internal object UmlActExpansionLayout {
    private const val CELL_OFFSET = UmlActivityFrameGeometry.EXPANSION_CELL / 2f
    private const val LEAD = 12f
    private const val CORNER = 4f
    private const val EPS = 0.5f

    enum class Side(
        val dx: Float,
        val dy: Float,
    ) {
        TOP(0f, -1f),
        BOTTOM(0f, 1f),
        LEFT(-1f, 0f),
        RIGHT(1f, 0f),
        ;

        val horizontalBorder: Boolean get() = this == TOP || this == BOTTOM
    }

    /** The side of the frame where the nodes of [direction] sit for a layout that flows in [flow]. */
    fun sideOf(
        flow: LayoutDirection,
        direction: UmlPinDirection,
    ): Side {
        val entry =
            when (flow) {
                LayoutDirection.TopToBottom -> Side.TOP
                LayoutDirection.BottomToTop -> Side.BOTTOM
                LayoutDirection.LeftToRight -> Side.LEFT
                LayoutDirection.RightToLeft -> Side.RIGHT
            }
        if (direction == UmlPinDirection.IN) return entry
        return when (entry) {
            Side.TOP -> Side.BOTTOM
            Side.BOTTOM -> Side.TOP
            Side.LEFT -> Side.RIGHT
            Side.RIGHT -> Side.LEFT
        }
    }

    /** Room [count] expansion nodes need along one side of a frame (corner radius on both ends included). */
    fun sideExtent(count: Int): Float =
        if (count <= 0) {
            0f
        } else {
            2f * UmlActivityFrameGeometry.REGION_RADIUS + count * cellLength() + (count - 1) * UmlActivityFrameGeometry.EXPANSION_GAP
        }

    private fun cellLength(): Float = UmlActivityFrameGeometry.EXPANSION_CELL * UmlActivityFrameGeometry.EXPANSION_CELLS

    /** The minimum size a frame needs for the nodes of [nodes] in a layout flowing in [flow]. */
    fun minSize(
        nodes: List<UmlExpansionNode>,
        flow: LayoutDirection,
    ): Size {
        val taken = nodes.take(UmlExpansionNode.MAX_EXPANSION_NODES)
        val perSide = maxOf(taken.count { it.direction == UmlPinDirection.IN }, taken.count { it.direction == UmlPinDirection.OUT })
        val extent = sideExtent(perSide)
        return if (sideOf(flow = flow, direction = UmlPinDirection.IN).horizontalBorder) {
            Size(width = extent, height = 0f)
        } else {
            Size(width = 0f, height = extent)
        }
    }

    /** The cell rows of [nodes] on [frame], centred on each side, in declaration order. */
    fun glyphs(
        frame: Rect,
        nodes: List<UmlExpansionNode>,
        flow: LayoutDirection,
    ): List<UmlActivityFrameGeometry.ExpansionGlyph> {
        val taken = nodes.take(UmlExpansionNode.MAX_EXPANSION_NODES)
        val len = cellLength()
        val cell = UmlActivityFrameGeometry.EXPANSION_CELL
        return taken.groupBy { it.direction }.entries.flatMap { (direction, group) ->
            val side = sideOf(flow = flow, direction = direction)
            val total = group.size * len + (group.size - 1) * UmlActivityFrameGeometry.EXPANSION_GAP
            group.mapIndexed { i, node ->
                val along = -total / 2f + i * (len + UmlActivityFrameGeometry.EXPANSION_GAP)
                val rect =
                    if (side.horizontalBorder) {
                        val line = if (side == Side.TOP) frame.origin.y else frame.origin.y + frame.size.height
                        Rect(
                            origin = Point(x = frame.origin.x + frame.size.width / 2f + along, y = line - cell / 2f),
                            size = Size(width = len, height = cell),
                        )
                    } else {
                        val line = if (side == Side.LEFT) frame.origin.x else frame.origin.x + frame.size.width
                        Rect(
                            origin = Point(x = line - cell / 2f, y = frame.origin.y + frame.size.height / 2f + along),
                            size = Size(width = cell, height = len),
                        )
                    }
                UmlActivityFrameGeometry.ExpansionGlyph(id = node.id, direction = direction, rect = rect, vertical = !side.horizontalBorder)
            }
        }
    }

    fun centre(r: Rect): Point = Point(x = r.origin.x + r.size.width / 2f, y = r.origin.y + r.size.height / 2f)

    fun sideMiddle(
        r: Rect,
        side: Side,
    ): Point {
        val c = centre(r)
        return when (side) {
            Side.TOP -> Point(x = c.x, y = r.origin.y)
            Side.BOTTOM -> Point(x = c.x, y = r.origin.y + r.size.height)
            Side.LEFT -> Point(x = r.origin.x, y = c.y)
            Side.RIGHT -> Point(x = r.origin.x + r.size.width, y = c.y)
        }
    }

    /** The point where an edge meets the cell row [glyph] on [side]: outside (`outer`) or inside the frame line. */
    fun cellAnchor(
        glyph: UmlActivityFrameGeometry.ExpansionGlyph,
        side: Side,
        outer: Boolean,
    ): Point {
        val c = centre(glyph.rect)
        val d = if (outer) CELL_OFFSET else -CELL_OFFSET
        return Point(x = c.x + side.dx * d, y = c.y + side.dy * d)
    }

    /** An orthogonal route from [s] to [t]; [vertical] says which way the first and last segment run. */
    fun orthogonal(
        s: Point,
        t: Point,
        vertical: Boolean,
    ): EdgeRoute {
        val mids =
            if (vertical) {
                val y = (s.y + t.y) / 2f
                if (abs(s.x - t.x) < EPS) emptyList() else listOf(Point(x = s.x, y = y), Point(x = t.x, y = y))
            } else {
                val x = (s.x + t.x) / 2f
                if (abs(s.y - t.y) < EPS) emptyList() else listOf(Point(x = x, y = s.y), Point(x = x, y = t.y))
            }
        return EdgeRoute.OrthogonalRounded(source = s, target = t, waypoints = mids, cornerRadiusPx = CORNER)
    }

    /**
     * Moves one end of [route] onto [anchor] (outside the frame line on [side]); the last segment runs perpendicular to the
     * side over a short lead. `null` when the route cannot be changed (curve, no points, non-finite coordinates).
     */
    fun snap(
        route: EdgeRoute,
        anchor: Point,
        side: Side,
        atTarget: Boolean,
    ): EdgeRoute? {
        val points =
            when (route) {
                is EdgeRoute.Direct -> listOf(route.source, route.target)
                is EdgeRoute.OrthogonalRounded -> listOf(route.source) + route.waypoints + route.target
                is EdgeRoute.TreeRounded -> listOf(route.source) + route.waypoints + route.target
                is EdgeRoute.Bezier -> return null
            }
        if (points.size < 2 || points.any { !it.x.isFinite() || !it.y.isFinite() } || !anchor.x.isFinite() || !anchor.y.isFinite()) {
            return null
        }
        val forward = if (atTarget) points else points.reversed()
        val kept = forward.subList(0, forward.size - 1)
        val previous = kept.last()
        val lead = Point(x = anchor.x + side.dx * LEAD, y = anchor.y + side.dy * LEAD)
        val elbow = if (side.horizontalBorder) Point(x = previous.x, y = lead.y) else Point(x = lead.x, y = previous.y)
        val path = ArrayList<Point>(kept.size + 3)
        for (p in kept + elbow + lead + anchor) {
            val last = path.lastOrNull()
            if (last == null || abs(last.x - p.x) >= EPS || abs(last.y - p.y) >= EPS) path += p
        }
        if (path.size < 2) return null
        val ordered = if (atTarget) path else path.reversed()
        return EdgeRoute.OrthogonalRounded(
            source = ordered.first(),
            target = ordered.last(),
            waypoints = ordered.subList(1, ordered.size - 1).toList(),
            cornerRadiusPx = CORNER,
        )
    }
}
