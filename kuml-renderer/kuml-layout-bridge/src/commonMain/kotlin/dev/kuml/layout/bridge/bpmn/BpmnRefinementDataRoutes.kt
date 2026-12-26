package dev.kuml.layout.bridge.bpmn

import dev.kuml.layout.EdgeId
import dev.kuml.layout.GroupId
import dev.kuml.layout.LayoutResult
import dev.kuml.layout.NodeId
import dev.kuml.layout.Point
import dev.kuml.layout.Rect
import dev.kuml.layout.bridge.note.bottom
import dev.kuml.layout.bridge.note.cx
import dev.kuml.layout.bridge.note.cy
import dev.kuml.layout.bridge.note.inflated
import dev.kuml.layout.bridge.note.left
import dev.kuml.layout.bridge.note.right
import dev.kuml.layout.bridge.note.segmentIntersectsRect
import dev.kuml.layout.bridge.note.top
import kotlin.math.abs
import kotlin.math.sqrt

/*
 * Readability fixes for data association routes (wave L1d). Both are idempotent: a route that was already moved no
 * longer meets the condition that moved it.
 */

/** Offsets along the circle tried to part a data route from the other routes of a boundary event. */
private val PORT_OFFSETS = listOf(8f, -8f, 12f, -12f)

/** Free space kept between a data route and a sub-process title; less if the frame is barely wider than the title. */
private const val TITLE_CLEARANCE_PX = 6f

/** Distance to the title below which a route counts as running through it. */
private const val TITLE_HALO_PX = 2f

/** Height above the frame at which a moved route runs sideways. */
private const val TITLE_APPROACH_PX = 12f

/** Least distance of a moved route from the corners of the element it ends at. */
private const val EDGE_INSET_PX = 6f

private const val SAME_PX = 0.5f

private fun samePoint(
    a: Point,
    b: Point,
): Boolean = abs(a.x - b.x) <= SAME_PX && abs(a.y - b.y) <= SAME_PX

/**
 * A data route of a boundary event must not start on the port of the event's sequence flow (both would run on top of
 * each other): its end moves sideways along the circle.
 */
internal fun separateBoundaryDataPorts(
    scene: RefineScene,
    layout: LayoutResult,
): LayoutResult {
    if (scene.dataEdgeIds.isEmpty() || scene.placedIds.isEmpty()) return layout
    val taken = HashMap<String, MutableList<Point>>()
    for ((id, ends) in scene.edgeEnds) {
        if (id in scene.dataEdgeIds) continue
        val points = layout.edges[EdgeId(id)]?.points() ?: continue
        if (ends.first in scene.placedIds) taken.getOrPut(ends.first) { mutableListOf() }.add(points.first())
        if (ends.second in scene.placedIds) taken.getOrPut(ends.second) { mutableListOf() }.add(points.last())
    }
    val edges = LinkedHashMap(layout.edges)
    for (id in scene.dataEdgeIds) {
        val ends = scene.edgeEnds[id] ?: continue
        for (atSource in listOf(true, false)) {
            val eventId = if (atSource) ends.first else ends.second
            if (eventId !in scene.placedIds) continue
            val event = layout.nodes[NodeId(eventId)]?.bounds ?: continue
            val route = edges[EdgeId(id)] ?: continue
            val points = if (atSource) route.points() else route.points().asReversed()
            if (points.size < 2) continue
            val used = taken.getOrPut(eventId) { mutableListOf() }
            if (used.none { samePoint(a = it, b = points.first()) }) {
                used.add(points.first())
                continue
            }
            val far = if (atSource) ends.second else ends.first
            val moved = movePort(scene = scene, layout = layout, event = event, points = points, farId = far, used = used) ?: continue
            used.add(moved.first())
            edges[EdgeId(id)] = route.withPoints(if (atSource) moved else moved.asReversed())
        }
    }
    return layout.copy(edges = edges)
}

/** [points] starts at the circle of [event]; the whole first run of the route is shifted sideways. */
private fun movePort(
    scene: RefineScene,
    layout: LayoutResult,
    event: Rect,
    points: List<Point>,
    farId: String,
    used: List<Point>,
): List<Point>? {
    val start = points.first()
    // The first segment leaves the circle vertically or horizontally; the shift is across it.
    val vertical = abs(points[1].x - start.x) <= SAME_PX
    if (!vertical && abs(points[1].y - start.y) > SAME_PX) return null

    fun across(p: Point) = if (vertical) p.x else p.y

    fun shifted(
        p: Point,
        by: Float,
    ) = if (vertical) Point(x = p.x + by, y = p.y) else Point(x = p.x, y = p.y + by)

    var run = 1
    while (run < points.size && abs(across(points[run]) - across(start)) <= SAME_PX) run++
    val turn = if (run < points.size && across(points[run]) < across(start)) -1f else 1f
    val centre = Point(x = event.cx, y = event.cy)
    val outwards = if (vertical) start.y - centre.y else start.x - centre.x
    for (offset in PORT_OFFSETS) {
        val by = offset * turn
        val along = sqrt(EVENT_RADIUS_PX * EVENT_RADIUS_PX - by * by) * if (outwards < 0f) -1f else 1f
        val port =
            if (vertical) Point(x = centre.x + by, y = centre.y + along) else Point(x = centre.x + along, y = centre.y + by)
        if (used.any { samePoint(a = it, b = port) }) continue
        val moved = points.toMutableList()
        for (i in 1 until run) moved[i] = shifted(p = points[i], by = by)
        moved[0] = port
        // A straight route: its far end moved too and has to meet the contour of its symbol again.
        if (run == points.size) {
            val symbol = scene.symbols.firstOrNull { it.nodeId == farId }
            val bounds = layout.nodes[NodeId(farId)]?.bounds
            if (symbol != null && bounds != null) {
                contourHit(symbol = symbol, bounds = bounds, from = moved[moved.size - 2], to = moved.last())
                    ?.let { moved[moved.size - 1] = it }
            }
        }
        return moved
    }
    return null
}

/**
 * Moves data routes that enter an expanded sub-process from above and would strike through its title: they run beside
 * the title, into the top of the inner element or, if that is narrower than the title, into its side.
 */
internal fun avoidSubProcessTitles(
    scene: RefineScene,
    layout: LayoutResult,
): LayoutResult {
    if (scene.dataEdgeIds.isEmpty() || scene.containers.isEmpty()) return layout
    val edges = LinkedHashMap(layout.edges)
    for (id in scene.dataEdgeIds) {
        val ends = scene.edgeEnds[id] ?: continue
        for (atTarget in listOf(true, false)) {
            val innerId = if (atTarget) ends.second else ends.first
            val container = scene.memberOf[innerId]?.let { scene.container(it) } ?: continue
            if (container.kind != ContainerKind.SUBPROCESS) continue
            val name = container.title?.takeIf { it.isNotBlank() } ?: continue
            val frame = layout.groups[GroupId(container.id)]?.bounds ?: continue
            val inner = layout.nodes[NodeId(innerId)]?.bounds ?: continue
            val route = edges[EdgeId(id)] ?: continue
            val points = if (atTarget) route.points() else route.points().asReversed()
            val title = subProcessTitle(frame = frame, title = name)
            if (!crosses(points = points, box = title.inflated(TITLE_HALO_PX))) continue
            val moved =
                besideTitle(
                    layout = layout,
                    points = points,
                    frame = frame,
                    title = title,
                    endIds = setOf(ends.first, ends.second),
                    inner = inner,
                    symbol = scene.symbols.firstOrNull { it.nodeId == innerId },
                )
            if (moved != null) edges[EdgeId(id)] = route.withPoints(if (atTarget) moved else moved.asReversed())
        }
    }
    return layout.copy(edges = edges)
}

private fun crosses(
    points: List<Point>,
    box: Rect,
): Boolean = (0 until points.size - 1).any { segmentIntersectsRect(a = points[it], b = points[it + 1], r = box) }

/** The route up to its last point above [frame], then sideways past [title] and into [inner]; null if nothing is free. */
private fun besideTitle(
    layout: LayoutResult,
    points: List<Point>,
    frame: Rect,
    title: Rect,
    endIds: Set<String>,
    inner: Rect,
    symbol: RefineSymbol?,
): List<Point>? {
    val approach = frame.top - TITLE_APPROACH_PX
    val above = points.indexOfFirst { it.y > approach } - 1
    if (above < 0) return null
    val from = points[above]
    val head = points.subList(0, above + 1) + Point(x = from.x, y = approach)
    val columns =
        listOf(
            minOf(title.right + TITLE_CLEARANCE_PX, (title.right + frame.right) / 2f),
            maxOf(title.left - TITLE_CLEARANCE_PX, (title.left + frame.left) / 2f),
        ).sortedBy { abs(it - from.x) }
    val obstacles =
        layout.nodes.entries
            .filter { it.key.value !in endIds && !layout.groups.containsKey(GroupId(it.key.value)) }
            .map { it.value.bounds }

    fun free(path: List<Point>) =
        !crosses(points = path, box = title.inflated(TITLE_HALO_PX)) && obstacles.none { crosses(points = path.drop(above), box = it) }

    fun clipped(path: List<Point>): List<Point> {
        val hit = symbol?.let { contourHit(symbol = it, bounds = inner, from = path[path.size - 2], to = path.last()) }
        return if (hit == null) path else path.dropLast(1) + hit
    }

    // Into the top of the element.
    for (column in columns) {
        if (column < inner.left + EDGE_INSET_PX || column > inner.right - EDGE_INSET_PX) continue
        val path = head + Point(x = column, y = approach) + Point(x = column, y = inner.top)
        if (free(path)) return clipped(path)
    }
    // Into its side.
    val y =
        when (symbol?.shape) {
            SymbolShape.EVENT -> inner.top + EVENT_CENTRE_Y_PX
            SymbolShape.GATEWAY -> inner.top + GATEWAY_HALF_H_PX
            else -> inner.cy
        }
    if (y >= inner.bottom) return null
    for (column in columns) {
        if (column <= frame.left || column >= frame.right) continue
        val side =
            when {
                column > inner.right + EDGE_INSET_PX -> inner.right
                column < inner.left - EDGE_INSET_PX -> inner.left
                else -> continue
            }
        val path = head + Point(x = column, y = approach) + Point(x = column, y = y) + Point(x = side, y = y)
        if (free(path)) return clipped(path)
    }
    return null
}
