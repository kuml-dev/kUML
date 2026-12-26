package dev.kuml.layout.bridge.bpmn

import dev.kuml.layout.EdgeRoute
import dev.kuml.layout.LayoutResult
import dev.kuml.layout.Point
import dev.kuml.layout.Rect
import dev.kuml.layout.Size

internal fun EdgeRoute.points(): List<Point> =
    when (this) {
        is EdgeRoute.Direct -> listOf(source, target)
        is EdgeRoute.OrthogonalRounded -> listOf(source) + waypoints + target
        is EdgeRoute.TreeRounded -> listOf(source) + waypoints + target
        is EdgeRoute.Bezier -> listOf(source) + controlPoints + target
    }

internal fun EdgeRoute.withPoints(points: List<Point>): EdgeRoute {
    val first = points.first()
    val last = points.last()
    val inner = points.subList(1, points.size - 1)
    return when (this) {
        is EdgeRoute.Direct ->
            if (inner.isEmpty()) {
                copy(source = first, target = last)
            } else {
                EdgeRoute.OrthogonalRounded(source = first, target = last, waypoints = inner, cornerRadiusPx = 0f)
            }
        is EdgeRoute.OrthogonalRounded -> copy(source = first, target = last, waypoints = inner)
        is EdgeRoute.TreeRounded -> copy(source = first, target = last, waypoints = inner)
        is EdgeRoute.Bezier -> copy(source = first, target = last, controlPoints = inner)
    }
}

/**
 * Moves everything to non-negative coordinates (only when something is negative) and grows the canvas to the extent of
 * nodes, labels, groups and routes. The canvas never shrinks.
 */
internal fun normalize(layout: LayoutResult): LayoutResult {
    var minX = 0f
    var minY = 0f
    var maxX = 0f
    var maxY = 0f

    fun add(
        x: Float,
        y: Float,
    ) {
        if (!x.isFinite() || !y.isFinite()) return
        minX = minOf(minX, x)
        minY = minOf(minY, y)
        maxX = maxOf(maxX, x)
        maxY = maxOf(maxY, y)
    }

    fun addRect(r: Rect) {
        add(x = r.origin.x, y = r.origin.y)
        add(x = r.origin.x + r.size.width, y = r.origin.y + r.size.height)
    }
    for (n in layout.nodes.values) {
        addRect(n.bounds)
        n.labels.values.forEach { addRect(it) }
    }
    layout.groups.values.forEach { addRect(it.bounds) }
    layout.edges.values.forEach { route -> route.points().forEach { add(x = it.x, y = it.y) } }

    val dx = -minX
    val dy = -minY
    val width = maxOf(layout.canvas.width + dx, maxX + dx)
    val height = maxOf(layout.canvas.height + dy, maxY + dy)
    if (dx <= 0f && dy <= 0f) {
        if (width == layout.canvas.width && height == layout.canvas.height) return layout
        return layout.copy(canvas = Size(width = width, height = height))
    }

    fun Point.moved() = Point(x = x + dx, y = y + dy)

    fun Rect.moved() = copy(origin = origin.moved())
    return layout.copy(
        canvas = Size(width = width, height = height),
        nodes =
            layout.nodes.mapValues { (_, n) ->
                n.copy(
                    bounds = n.bounds.moved(),
                    ports = n.ports.mapValues { (_, p) -> p.moved() },
                    labels = n.labels.mapValues { (_, r) -> r.moved() },
                )
            },
        groups = layout.groups.mapValues { (_, g) -> g.copy(bounds = g.bounds.moved()) },
        edges = layout.edges.mapValues { (_, r) -> r.withPoints(r.points().map { it.moved() }) },
    )
}
