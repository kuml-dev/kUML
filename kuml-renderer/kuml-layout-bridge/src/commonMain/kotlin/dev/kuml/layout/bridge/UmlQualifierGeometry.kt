package dev.kuml.layout.bridge

import dev.kuml.layout.EdgeRoute
import dev.kuml.layout.Point
import dev.kuml.layout.Rect
import dev.kuml.layout.Size
import dev.kuml.uml.UmlAssociationEnd
import kotlin.math.abs
import kotlin.math.sqrt

/**
 * Geometry of association-end qualifiers (UML-0051), shared by the label plan, the SVG renderer and the LaTeX
 * renderer so that all of them see the same shortened route.
 *
 * A qualifier box sits flush on the border of the classifier at the **opposite** end of the association: qualifiers of
 * `ends[1]` are drawn at the source classifier (route start), qualifiers of `ends[0]` at the target classifier (route
 * end). The box is centred on the point where the route meets the node. The route is shortened at that end so that it
 * starts at the outer edge of the box; arrowheads, diamonds and ownership dots then sit outside the box.
 *
 * Curved routes ([EdgeRoute.Bezier]) are shortened at the end point only; the control points stay, so the curve
 * leaves the box along its original end tangent. This is a documented simplification.
 */
public object UmlQualifierGeometry {
    public const val CHAR_PX: Float = 6f
    public const val LINE_H: Float = 13f
    public const val PAD_X: Float = 4f
    public const val PAD_Y: Float = 2f

    /** One qualifier box: its [rect] and the text [lines], one per qualifier. */
    public data class Box(
        val rect: Rect,
        val lines: List<String>,
        /** `true` for the box at the source classifier. */
        val atSource: Boolean,
    )

    /** Result of [apply]: the (possibly shortened) [route] and the [boxes] to draw. */
    public data class Result(
        val route: EdgeRoute,
        val boxes: List<Box>,
    )

    /** The text of one qualifier, `name : Type`. */
    public fun lineOf(
        name: String,
        typeName: String,
    ): String = if (typeName.isBlank()) name else "$name : $typeName"

    /** Size of a box for [lines]. */
    public fun boxSize(lines: List<String>): Size =
        Size(
            width = (lines.maxOfOrNull { it.length } ?: 0) * CHAR_PX + 2 * PAD_X,
            height = lines.size * LINE_H + 2 * PAD_Y,
        )

    /**
     * Shortens [route] for the qualifiers of [ends] (binary associations only) and returns the boxes. Without
     * qualifiers, or when [ends] is not binary, the route is returned unchanged.
     */
    public fun apply(
        route: EdgeRoute,
        ends: List<UmlAssociationEnd>,
    ): Result {
        if (ends.size != 2 || ends.all { it.qualifiers.isEmpty() }) return Result(route = route, boxes = emptyList())
        val boxes = mutableListOf<Box>()
        var result = route
        val sourceLines = ends[1].qualifiers.map { lineOf(name = it.name, typeName = it.type.name) }
        if (sourceLines.isNotEmpty()) {
            val anchor = result.source
            val inward = inwardOfSource(result)
            val (rect, exit) = boxAt(anchor = anchor, inward = inward, lines = sourceLines)
            boxes += Box(rect = rect, lines = sourceLines, atSource = true)
            result = withSource(route = result, p = exit)
        }
        val targetLines = ends[0].qualifiers.map { lineOf(name = it.name, typeName = it.type.name) }
        if (targetLines.isNotEmpty()) {
            val anchor = result.target
            val inward = inwardOfTarget(result)
            val (rect, exit) = boxAt(anchor = anchor, inward = inward, lines = targetLines)
            boxes += Box(rect = rect, lines = targetLines, atSource = false)
            result = withTarget(route = result, p = exit)
        }
        return Result(route = result, boxes = boxes)
    }

    /** The first route point after the source (a waypoint, control point or the target). */
    private fun inwardOfSource(route: EdgeRoute): Point =
        when (route) {
            is EdgeRoute.Direct -> route.target
            is EdgeRoute.OrthogonalRounded -> route.waypoints.firstOrNull() ?: route.target
            is EdgeRoute.TreeRounded -> route.waypoints.firstOrNull() ?: route.target
            is EdgeRoute.Bezier -> route.controlPoints.firstOrNull() ?: route.target
        }

    private fun inwardOfTarget(route: EdgeRoute): Point =
        when (route) {
            is EdgeRoute.Direct -> route.source
            is EdgeRoute.OrthogonalRounded -> route.waypoints.lastOrNull() ?: route.source
            is EdgeRoute.TreeRounded -> route.waypoints.lastOrNull() ?: route.source
            is EdgeRoute.Bezier -> route.controlPoints.lastOrNull() ?: route.source
        }

    /** Box at [anchor] for a route that continues towards [inward]; second value is where the route leaves the box. */
    private fun boxAt(
        anchor: Point,
        inward: Point,
        lines: List<String>,
    ): Pair<Rect, Point> {
        val size = boxSize(lines)
        val dx = inward.x - anchor.x
        val dy = inward.y - anchor.y
        val length = sqrt(dx * dx + dy * dy)
        if (length < 1e-3f) {
            return Rect(origin = Point(x = anchor.x - size.width / 2f, y = anchor.y - size.height / 2f), size = size) to anchor
        }
        val ux = dx / length
        val uy = dy / length
        val horizontal = abs(ux) >= abs(uy)
        val rect =
            if (horizontal) {
                val x = if (ux >= 0f) anchor.x else anchor.x - size.width
                Rect(origin = Point(x = x, y = anchor.y - size.height / 2f), size = size)
            } else {
                val y = if (uy >= 0f) anchor.y else anchor.y - size.height
                Rect(origin = Point(x = anchor.x - size.width / 2f, y = y), size = size)
            }
        val depth = if (horizontal) size.width else size.height
        val half = if (horizontal) size.height / 2f else size.width / 2f
        val along = if (horizontal) abs(ux) else abs(uy)
        val lateral = if (horizontal) abs(uy) else abs(ux)
        var t = depth / along
        if (lateral > 1e-6f) t = minOf(t, half / lateral)
        // Never run past the first point of the route: keep at least half of that segment.
        t = minOf(t, length * 0.5f)
        return rect to Point(x = anchor.x + ux * t, y = anchor.y + uy * t)
    }

    private fun withSource(
        route: EdgeRoute,
        p: Point,
    ): EdgeRoute =
        when (route) {
            is EdgeRoute.Direct -> route.copy(source = p)
            is EdgeRoute.OrthogonalRounded -> route.copy(source = p)
            is EdgeRoute.TreeRounded -> route.copy(source = p)
            is EdgeRoute.Bezier -> route.copy(source = p)
        }

    private fun withTarget(
        route: EdgeRoute,
        p: Point,
    ): EdgeRoute =
        when (route) {
            is EdgeRoute.Direct -> route.copy(target = p)
            is EdgeRoute.OrthogonalRounded -> route.copy(target = p)
            is EdgeRoute.TreeRounded -> route.copy(target = p)
            is EdgeRoute.Bezier -> route.copy(target = p)
        }
}
