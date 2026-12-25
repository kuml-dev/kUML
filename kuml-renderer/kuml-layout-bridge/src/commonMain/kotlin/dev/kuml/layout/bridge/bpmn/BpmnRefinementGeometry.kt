package dev.kuml.layout.bridge.bpmn

import dev.kuml.layout.GroupId
import dev.kuml.layout.LayoutResult
import dev.kuml.layout.NodeId
import dev.kuml.layout.Point
import dev.kuml.layout.Rect
import dev.kuml.layout.bridge.note.bottom
import dev.kuml.layout.bridge.note.cx
import dev.kuml.layout.bridge.note.left
import dev.kuml.layout.bridge.note.right
import dev.kuml.layout.bridge.note.segmentIntersectsRect
import dev.kuml.layout.bridge.note.top
import kotlin.math.abs
import kotlin.math.sqrt

/** Radius of an event circle and the offset of its centre below the node top. */
internal const val EVENT_RADIUS_PX: Float = 16f
internal const val EVENT_CENTRE_Y_PX: Float = 18f
internal const val EVENT_SHAPE_BOTTOM_PX: Float = 36f

/** Half height of a gateway diamond (its width is the node width); the centre lies this far below the node top. */
internal const val GATEWAY_HALF_H_PX: Float = 25f

internal const val GEOMETRY_EPS: Float = 0.01f

/**
 * Cuts the routes at the contour of the event or gateway they start or end at. ELK routes to the node box, which is
 * taller than the symbol (label room), so the lines would otherwise end below the label.
 */
internal fun clipToContours(
    scene: RefineScene,
    layout: LayoutResult,
): LayoutResult {
    val symbols = scene.symbols.associateBy { it.nodeId }
    val pools = scene.containers.filter { it.kind == ContainerKind.POOL }.mapTo(HashSet()) { it.id }
    val edges =
        layout.edges.mapValues { (id, route) ->
            val ends = scene.edgeEnds[id.value] ?: return@mapValues route
            val points = route.points().toMutableList()
            if (points.size < 2) return@mapValues route
            symbols[ends.first]?.let { sym ->
                layout.nodes[NodeId(sym.nodeId)]?.let { node ->
                    contourHit(symbol = sym, bounds = node.bounds, from = points[1], to = points[0])?.let {
                        points[0] =
                            keep(old = points[0], new = it)
                    }
                }
            }
            symbols[ends.second]?.let { sym ->
                layout.nodes[NodeId(sym.nodeId)]?.let { node ->
                    val last = points.size - 1
                    contourHit(symbol = sym, bounds = node.bounds, from = points[last - 1], to = points[last])
                        ?.let { points[last] = keep(old = points[last], new = it) }
                }
            }
            var clipped: List<Point> = points
            if (ends.second in pools) {
                layout.groups[GroupId(ends.second)]?.let { clipped = cutAtPool(points = clipped, pool = it.bounds) }
            }
            if (ends.first in pools) {
                layout.groups[
                    GroupId(
                        ends.first,
                    ),
                ]?.let { clipped = cutAtPool(points = clipped.asReversed(), pool = it.bounds).asReversed() }
            }
            route.withPoints(clipped)
        }
    return layout.copy(edges = edges)
}

/** Keeps [old] when [new] differs only by float rounding, so a second refinement changes nothing. */
private fun keep(
    old: Point,
    new: Point,
): Point = if (abs(old.x - new.x) <= GEOMETRY_EPS && abs(old.y - new.y) <= GEOMETRY_EPS) old else new

/**
 * Ends a route that leads into a pool at the pool's frame: waypoints inside the pool are dropped. Only if the route
 * starts outside that pool, else it stays as it is.
 */
internal fun cutAtPool(
    points: List<Point>,
    pool: Rect,
): List<Point> {
    fun inside(p: Point) = p.x > pool.left && p.x < pool.right && p.y > pool.top && p.y < pool.bottom
    if (points.size < 2 || inside(points.first())) return points
    for (i in 1 until points.size) {
        val a = points[i - 1]
        val b = points[i]
        if (!segmentIntersectsRect(a = a, b = b, r = pool)) continue
        val dx = b.x - a.x
        val dy = b.y - a.y
        // Entry parameter of the segment into the rectangle (slab method).
        val tx = if (dx == 0f) 0f else minOf((pool.left - a.x) / dx, (pool.right - a.x) / dx)
        val ty = if (dy == 0f) 0f else minOf((pool.top - a.y) / dy, (pool.bottom - a.y) / dy)
        val t = maxOf(tx, ty, 0f).coerceAtMost(1f)
        val entry = Point(x = a.x + dx * t, y = a.y + dy * t)
        return points.subList(0, i) + entry
    }
    return points
}

/**
 * First point where the ray from [from] through [to] meets the contour of [symbol], seen from [from]; null when the
 * line misses the shape (the route then stays as the engine drew it).
 */
internal fun contourHit(
    symbol: RefineSymbol,
    bounds: Rect,
    from: Point,
    to: Point,
): Point? {
    val dx = to.x - from.x
    val dy = to.y - from.y
    if (dx == 0f && dy == 0f) return null
    val t =
        if (symbol.isGateway) {
            diamondHit(bounds = bounds, from = from, dx = dx, dy = dy)
        } else {
            circleHit(cx = bounds.cx, cy = bounds.top + EVENT_CENTRE_Y_PX, from = from, dx = dx, dy = dy)
        } ?: return null
    val hit = Point(x = from.x + dx * t, y = from.y + dy * t)
    return if (hit.x.isFinite() && hit.y.isFinite()) hit else null
}

private fun circleHit(
    cx: Float,
    cy: Float,
    from: Point,
    dx: Float,
    dy: Float,
): Float? {
    val fx = from.x - cx
    val fy = from.y - cy
    val a = dx * dx + dy * dy
    val b = 2f * (fx * dx + fy * dy)
    val c = fx * fx + fy * fy - EVENT_RADIUS_PX * EVENT_RADIUS_PX
    val disc = b * b - 4f * a * c
    if (disc < 0f || a == 0f) return null
    val root = sqrt(disc)
    val near = (-b - root) / (2f * a)
    return near.takeIf { it > 0f }
}

private fun diamondHit(
    bounds: Rect,
    from: Point,
    dx: Float,
    dy: Float,
): Float? {
    val cx = bounds.cx
    val cy = bounds.top + GATEWAY_HALF_H_PX
    val hw = bounds.size.width / 2f
    val corners =
        listOf(
            Point(x = cx, y = cy - GATEWAY_HALF_H_PX),
            Point(x = cx + hw, y = cy),
            Point(x = cx, y = cy + GATEWAY_HALF_H_PX),
            Point(x = cx - hw, y = cy),
        )
    var best: Float? = null
    for (i in corners.indices) {
        val a = corners[i]
        val b = corners[(i + 1) % corners.size]
        val ex = b.x - a.x
        val ey = b.y - a.y
        val den = dx * ey - dy * ex
        if (abs(den) < GEOMETRY_EPS) continue
        val t = ((a.x - from.x) * ey - (a.y - from.y) * ex) / den
        val u = ((a.x - from.x) * dy - (a.y - from.y) * dx) / den
        if (t > 0f && u >= -GEOMETRY_EPS && u <= 1f + GEOMETRY_EPS && t < (best ?: Float.MAX_VALUE)) best = t
    }
    return best
}

internal fun shapeBottom(
    symbol: RefineSymbol,
    bounds: Rect,
): Float = bounds.top + if (symbol.isGateway) GATEWAY_HALF_H_PX * 2f else EVENT_SHAPE_BOTTOM_PX

internal fun closeTo(
    a: LayoutResult,
    b: LayoutResult,
): Boolean {
    fun same(
        x: Float,
        y: Float,
    ) = abs(x - y) <= GEOMETRY_EPS || (x.isNaN() && y.isNaN()) || x == y

    fun same(
        x: Rect,
        y: Rect,
    ) = same(x = x.left, y = y.left) && same(x = x.top, y = y.top) && same(x = x.right, y = y.right) && same(x = x.bottom, y = y.bottom)
    if (a.groups.any { (id, g) -> b.groups[id]?.let { !same(x = g.bounds, y = it.bounds) } != false }) return false
    return a.edges.all { (id, route) ->
        val other = b.edges[id]?.points() ?: return@all false
        val own = route.points()
        own.size == other.size && own.indices.all { same(x = own[it].x, y = other[it].x) && same(x = own[it].y, y = other[it].y) }
    }
}
