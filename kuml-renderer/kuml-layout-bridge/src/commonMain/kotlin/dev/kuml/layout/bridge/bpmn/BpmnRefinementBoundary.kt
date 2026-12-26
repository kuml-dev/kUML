package dev.kuml.layout.bridge.bpmn

import dev.kuml.layout.EdgeId
import dev.kuml.layout.EdgeRoute
import dev.kuml.layout.GroupId
import dev.kuml.layout.LayoutResult
import dev.kuml.layout.NodeId
import dev.kuml.layout.NodeLayout
import dev.kuml.layout.Point
import dev.kuml.layout.Rect
import dev.kuml.layout.Size
import dev.kuml.layout.bridge.note.bottom
import dev.kuml.layout.bridge.note.contains
import dev.kuml.layout.bridge.note.cx
import dev.kuml.layout.bridge.note.cy
import dev.kuml.layout.bridge.note.left
import dev.kuml.layout.bridge.note.rectOf
import dev.kuml.layout.bridge.note.right
import dev.kuml.layout.bridge.note.top
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

/*
 * Boundary events (wave L1c). They are no layout nodes; this stage puts them on the border of their host activity and
 * moves the ends of their routes from the host to the event.
 */

/** Edge length of the node of a boundary event: just the circle, its label is placed separately. */
private const val EVENT_NODE_PX: Float = EVENT_SHAPE_BOTTOM_PX

/** Least distance of an event centre to the corners of the host. */
private const val CORNER_CLEARANCE_PX: Float = 24f

/** Least distance between the centres of two events of one host, across all sides. */
private const val EVENT_SPACING_PX: Float = 44f

/** Kept free around the loop or `+` marker at the bottom, and around a flow that ends on the host itself. */
private const val MARKER_CLEARANCE_PX: Float = 30f
private const val FOREIGN_END_CLEARANCE_PX: Float = 20f

/** Preferred offset of an event without a flow from the corners of the lower side. */
private const val DEFAULT_OFFSET_PX: Float = 30f

/** Distance between the host and the ring that rerouted flows run on. */
private const val RING_PX: Float = 24f
private const val RING_STEP_PX: Float = 8f
private const val MAX_RING_PX: Float = 40f
private const val MIN_RING_PX: Float = 18f

/** The port is this far outside the host; a straight continuation is only kept beyond it. */
private const val SHORT_CASE_REACH_PX: Float = EVENT_RADIUS_PX

private const val LOOP_OFFSET_PX: Float = 44f
private const val LOOP_CORNER_PX: Float = 12f
private const val LOOP_STEP_PX: Float = 8f
private const val LOOP_EVENT_CLEARANCE_PX: Float = 20f
private const val LOOP_FLOW_CLEARANCE_PX: Float = 8f

/** Order of preference when a point is equally near to two sides. */
private val SIDE_PREFERENCE = listOf(Side.BOTTOM, Side.TOP, Side.RIGHT, Side.LEFT)

/** Order in which events without a place on their own side look for one. */
private val SPILL_ORDER = listOf(Side.RIGHT, Side.LEFT, Side.BOTTOM, Side.TOP)

private val Side.isHorizontal: Boolean get() = this == Side.TOP || this == Side.BOTTOM

private fun Rect.sideStart(side: Side): Float = if (side.isHorizontal) left else top

private fun Rect.sideEnd(side: Side): Float = if (side.isHorizontal) right else bottom

/** The coordinate of the line a side lies on. */
private fun Rect.line(side: Side): Float =
    when (side) {
        Side.BOTTOM -> bottom
        Side.TOP -> top
        Side.RIGHT -> right
        Side.LEFT -> left
    }

private fun Point.along(side: Side): Float = if (side.isHorizontal) x else y

private fun Point.across(side: Side): Float = if (side.isHorizontal) y else x

private fun Rect.pointOn(
    side: Side,
    along: Float,
): Point = if (side.isHorizontal) Point(x = along, y = line(side)) else Point(x = line(side), y = along)

/** The side of [host] whose line is nearest to [p]. */
internal fun sideOf(
    host: Rect,
    p: Point,
): Side = SIDE_PREFERENCE.minByOrNull { abs(p.across(it) - host.line(it)) } ?: Side.BOTTOM

/** How far [p] lies outside [host] beyond [side]. */
private fun outward(
    host: Rect,
    side: Side,
    p: Point,
): Float =
    when (side) {
        Side.BOTTOM -> p.y - host.bottom
        Side.TOP -> host.top - p.y
        Side.RIGHT -> p.x - host.right
        Side.LEFT -> host.left - p.x
    }

private fun Point.movedOut(
    side: Side,
    ring: Rect,
): Point = if (side.isHorizontal) Point(x = x, y = ring.line(side)) else Point(x = ring.line(side), y = y)

/** The rectangle of the host, as a node or as the frame of an expanded sub-process. */
internal fun hostRect(
    layout: LayoutResult,
    hostId: String,
): Rect? = layout.nodes[NodeId(hostId)]?.bounds ?: layout.groups[GroupId(hostId)]?.bounds

private fun Rect.isFiniteRect(): Boolean = left.isFinite() && top.isFinite() && right.isFinite() && bottom.isFinite()

/** Ids of the flows that run between a boundary event and its own host (or two events of one host) and have no route. */
internal fun missingHostLoops(
    scene: RefineScene,
    layout: LayoutResult,
): List<String> {
    if (scene.boundary.isEmpty()) return emptyList()
    val hostOf = scene.boundary.associate { it.eventId to it.hostId }
    return scene.edgeEnds
        .filter { (id, ends) ->
            val (a, b) = ends
            a != b &&
                (a in hostOf || b in hostOf) &&
                (hostOf[a] ?: a) == (hostOf[b] ?: b) &&
                EdgeId(id) !in layout.edges
        }.keys
        .toList()
}

/** Where an event wants to sit: the side its decisive flow leaves the host on, or null without such a flow. */
private data class Wish(
    val eventId: String,
    val side: Side?,
    val along: Float,
)

private data class Slot(
    val side: Side,
    val centre: Point,
)

/** The free places on one side of the host: sorted closed intervals, from which open ranges are taken away. */
private class BorderSlots(
    private val host: Rect,
    private val side: Side,
) {
    private var free: List<Pair<Float, Float>>

    init {
        val start = host.sideStart(side)
        val end = host.sideEnd(side)
        free =
            if (end - start >= 2 * CORNER_CLEARANCE_PX) {
                listOf(start + CORNER_CLEARANCE_PX to end - CORNER_CLEARANCE_PX)
            } else {
                val middle = (start + end) / 2f
                listOf(middle to middle)
            }
    }

    fun block(
        from: Float,
        to: Float,
    ) {
        free =
            free.flatMap { (a, b) ->
                if (to <= a || from >= b) {
                    listOf(a to b)
                } else {
                    listOfNotNull(if (from >= a) a to from else null, if (to <= b) to to b else null)
                }
            }
    }

    /** Takes away what is nearer than [EVENT_SPACING_PX] to the event centred at [centre], whatever its side. */
    fun blockEvent(centre: Point) {
        val distance = abs(centre.across(side) - host.line(side))
        if (distance >= EVENT_SPACING_PX) return
        val half = sqrt(EVENT_SPACING_PX * EVENT_SPACING_PX - distance * distance)
        block(from = centre.along(side) - half, to = centre.along(side) + half)
    }

    fun nextFrom(x: Float): Float? = free.firstOrNull { it.second >= x }?.let { max(it.first, x) }

    fun lastUntil(x: Float): Float? = free.lastOrNull { it.first <= x }?.let { min(it.second, x) }

    fun nearest(
        x: Float,
        lo: Float = -Float.MAX_VALUE,
        hi: Float = Float.MAX_VALUE,
    ): Float? {
        var best: Float? = null
        for ((a, b) in free) {
            val from = max(a, lo)
            val to = min(b, hi)
            if (from > to) continue
            val candidate = x.coerceIn(from, to)
            if (best == null || abs(candidate - x) < abs(best - x)) best = candidate
        }
        return best
    }
}

/** Places the events of one host: first those with a flow on their wished side, then the others, then the rest. */
private fun distribute(
    host: Rect,
    wishes: List<Wish>,
    foreignEnds: List<Point>,
    taken: List<Point>,
    hasMarker: Boolean,
): Map<String, Slot> {
    val slots = SIDE_PREFERENCE.associateWith { BorderSlots(host = host, side = it) }
    if (hasMarker) slots.getValue(Side.BOTTOM).block(from = host.cx - MARKER_CLEARANCE_PX, to = host.cx + MARKER_CLEARANCE_PX)
    for (end in foreignEnds) {
        val side = sideOf(host = host, p = end)
        val x = end.along(side)
        slots.getValue(side).block(from = x - FOREIGN_END_CLEARANCE_PX, to = x + FOREIGN_END_CLEARANCE_PX)
    }
    for (centre in taken) slots.values.forEach { it.blockEvent(centre) }

    val out = LinkedHashMap<String, Slot>()

    fun place(
        eventId: String,
        side: Side,
        along: Float,
    ) {
        val centre = host.pointOn(side = side, along = along)
        out[eventId] = Slot(side = side, centre = centre)
        slots.values.forEach { it.blockEvent(centre) }
    }

    val overflow = mutableListOf<Wish>()
    for (side in SIDE_PREFERENCE) {
        val onSide = wishes.filter { it.side == side }
        if (onSide.isEmpty()) continue
        val own = slots.getValue(side)
        var capacity = 0
        var position = own.nextFrom(-Float.MAX_VALUE)
        while (position != null && capacity < onSide.size) {
            capacity++
            position = own.nextFrom(position + EVENT_SPACING_PX)
        }
        overflow += onSide.drop(capacity)
        val chosen = onSide.take(capacity).sortedBy { it.along }
        // Latest places from the back, so that the forward pass can always go on.
        val latest = FloatArray(chosen.size)
        var limit = Float.MAX_VALUE
        for (i in chosen.indices.reversed()) {
            val last = own.lastUntil(limit) ?: host.sideEnd(side)
            latest[i] = last
            limit = last - EVENT_SPACING_PX
        }
        val positions = mutableListOf<Pair<Wish, Float>>()
        var lowest = -Float.MAX_VALUE
        for ((i, wish) in chosen.withIndex()) {
            val at = own.nearest(x = wish.along, lo = lowest, hi = latest[i]) ?: own.nextFrom(lowest)
            if (at == null) {
                overflow += wish
                continue
            }
            positions += wish to at
            lowest = at + EVENT_SPACING_PX
        }
        for ((wish, at) in positions) place(eventId = wish.eventId, side = side, along = at)
    }

    val surplus = mutableListOf<Wish>()

    fun spill(wish: Wish) {
        for (side in SPILL_ORDER) {
            val middle = (host.sideStart(side) + host.sideEnd(side)) / 2f
            val at = slots.getValue(side).nearest(x = middle) ?: continue
            place(eventId = wish.eventId, side = side, along = at)
            return
        }
        surplus += wish
    }

    for (wish in wishes.filter { it.side == null }) {
        val bottom = slots.getValue(Side.BOTTOM)
        val preferred = listOf(host.right - DEFAULT_OFFSET_PX, host.left + DEFAULT_OFFSET_PX)
        val at = preferred.firstOrNull { x -> bottom.nearest(x = x) == x } ?: bottom.nearest(x = preferred.first())
        if (at != null) place(eventId = wish.eventId, side = Side.BOTTOM, along = at) else spill(wish)
    }
    for (wish in overflow) spill(wish)

    // Nothing is free any more: spread the rest along the lower side; only these may overlap.
    val from = min(host.left + CORNER_CLEARANCE_PX, host.cx)
    val to = max(host.right - CORNER_CLEARANCE_PX, host.cx)
    for ((i, wish) in surplus.withIndex()) {
        val x = if (surplus.size == 1) host.cx else from + (to - from) * i / (surplus.size - 1)
        out[wish.eventId] = Slot(side = Side.BOTTOM, centre = Point(x = x, y = host.bottom))
    }
    return out
}

private fun eventNode(centre: Point): NodeLayout =
    NodeLayout(
        bounds =
            Rect(
                origin = Point(x = centre.x - EVENT_NODE_PX / 2f, y = centre.y - EVENT_NODE_PX / 2f),
                size = Size(width = EVENT_NODE_PX, height = EVENT_NODE_PX),
            ),
    )

private fun portOf(slot: Slot): Point =
    when (slot.side) {
        Side.BOTTOM -> Point(x = slot.centre.x, y = slot.centre.y + EVENT_RADIUS_PX)
        Side.TOP -> Point(x = slot.centre.x, y = slot.centre.y - EVENT_RADIUS_PX)
        Side.RIGHT -> Point(x = slot.centre.x + EVENT_RADIUS_PX, y = slot.centre.y)
        Side.LEFT -> Point(x = slot.centre.x - EVENT_RADIUS_PX, y = slot.centre.y)
    }

/** Removes repeated points and points in the middle of a straight run. */
private fun simplify(points: List<Point>): List<Point> {
    fun same(
        a: Float,
        b: Float,
    ) = abs(a - b) <= GEOMETRY_EPS

    fun between(
        a: Float,
        m: Float,
        b: Float,
    ) = m >= min(a, b) - GEOMETRY_EPS && m <= max(a, b) + GEOMETRY_EPS
    val out = ArrayList<Point>(points.size)
    for (p in points) {
        if (out.isNotEmpty() && same(out.last().x, p.x) && same(out.last().y, p.y)) continue
        if (out.size >= 2) {
            val a = out[out.size - 2]
            val m = out.last()
            val straight =
                (same(a.x, m.x) && same(m.x, p.x) && between(a.y, m.y, p.y)) ||
                    (same(a.y, m.y) && same(m.y, p.y) && between(a.x, m.x, p.x))
            if (straight) out.removeAt(out.size - 1)
        }
        out.add(p)
    }
    return out
}

/** The shorter way along the border of [ring] from [from] to [to], both on the border. */
private fun ringPath(
    ring: Rect,
    from: Point,
    to: Point,
): List<Point> {
    val w = ring.size.width
    val h = ring.size.height
    val length = 2f * (w + h)
    if (!(length > 0f)) return listOf(from, to)

    fun position(p: Point): Float =
        when (sideOf(host = ring, p = p)) {
            Side.TOP -> p.x - ring.left
            Side.RIGHT -> w + (p.y - ring.top)
            Side.BOTTOM -> w + h + (ring.right - p.x)
            Side.LEFT -> 2f * w + h + (ring.bottom - p.y)
        }

    fun turn(d: Float): Float = ((d % length) + length) % length
    val start = position(from)
    val clockwise = turn(position(to) - start)
    val forward = clockwise <= length / 2f
    val distance = if (forward) clockwise else length - clockwise
    val corners =
        listOf(
            0f to Point(x = ring.left, y = ring.top),
            w to Point(x = ring.right, y = ring.top),
            w + h to Point(x = ring.right, y = ring.bottom),
            2f * w + h to Point(x = ring.left, y = ring.bottom),
        ).map { (at, corner) -> turn(if (forward) at - start else start - at) to corner }
            .filter { it.first > GEOMETRY_EPS && it.first < distance - GEOMETRY_EPS }
            .sortedBy { it.first }
            .map { it.second }
    return listOf(from) + corners + to
}

/** The parameter where the segment from [a] to [b] leaves [r], or null when it does not touch it. */
private fun exitParameter(
    a: Point,
    b: Point,
    r: Rect,
): Float? {
    var enter = 0f
    var leave = 1f
    val dx = b.x - a.x
    val dy = b.y - a.y
    for ((p, q) in listOf(-dx to a.x - r.left, dx to r.right - a.x, -dy to a.y - r.top, dy to r.bottom - a.y)) {
        if (p == 0f) {
            if (q < 0f) return null
        } else {
            val t = q / p
            if (p < 0f) enter = max(enter, t) else leave = min(leave, t)
        }
    }
    return if (enter <= leave) leave else null
}

private fun distanceTo(
    host: Rect,
    p: Point,
): Float {
    val dx = max(max(host.left - p.x, p.x - host.right), 0f)
    val dy = max(max(host.top - p.y, p.y - host.bottom), 0f)
    return sqrt(dx * dx + dy * dy)
}

/** Gives [points] (seen from the host outwards) a new start at the [port] of an event on [side], around the host. */
private fun routeFromPort(
    points: List<Point>,
    port: Point,
    side: Side,
    host: Rect,
    ring: Rect,
): List<Point> {
    val start = points.first()
    val target = points.last()
    val inside = target.x > host.left && target.x < host.right && target.y > host.top && target.y < host.bottom
    // A flow into the host itself (invalid BPMN) cannot avoid it.
    if (inside) return simplify(listOf(port) + points.drop(1))

    if (ring.contains(target)) {
        val gap = (distanceTo(host = host, p = target) / 2f).coerceIn(MIN_RING_PX, MAX_RING_PX)
        val near =
            rectOf(
                left = max(ring.left, host.left - gap),
                top = max(ring.top, host.top - gap),
                right = min(ring.right, host.right + gap),
                bottom = min(ring.bottom, host.bottom + gap),
            )
        val join = target.movedOut(side = sideOf(host = host, p = target), ring = near)
        return simplify(listOf(port) + ringPath(ring = near, from = port.movedOut(side = side, ring = near), to = join) + target)
    }
    var exit: Point = start
    var rest = points
    for (i in 0 until points.size - 1) {
        val a = points[i]
        val b = points[i + 1]
        val t = exitParameter(a = a, b = b, r = ring) ?: continue
        if (t >= 1f) continue
        exit = Point(x = a.x + (b.x - a.x) * t, y = a.y + (b.y - a.y) * t)
        rest = points.subList(i + 1, points.size)
    }
    return simplify(listOf(port) + ringPath(ring = ring, from = port.movedOut(side = side, ring = ring), to = exit) + rest)
}

private fun isShortCase(
    points: List<Point>,
    port: Point,
    side: Side,
    host: Rect,
): Boolean =
    points.size >= 2 &&
        sideOf(host = host, p = points.first()) == side &&
        abs(points.first().along(side) - port.along(side)) <= 0.5f &&
        outward(host = host, side = side, p = points[1]) > SHORT_CASE_REACH_PX

private fun boundsOf(points: List<Point>): Rect =
    rectOf(
        left = points.minOf { it.x },
        top = points.minOf { it.y },
        right = points.maxOf { it.x },
        bottom = points.maxOf { it.y },
    )

/**
 * A route built on the ring around [host] with [gap]. When the common container of its ends cannot hold it, the gap is
 * limited per side to the room inside that container.
 */
private fun onRing(
    scene: RefineScene,
    layout: LayoutResult,
    containerId: String?,
    host: Rect,
    gap: Float,
    canGrow: Boolean,
    build: (Rect) -> List<Point>,
): List<Point> {
    val wide = rectOf(left = host.left - gap, top = host.top - gap, right = host.right + gap, bottom = host.bottom + gap)
    val route = build(wide)
    val container = containerId?.let { scene.container(it) } ?: return route
    if (canGrow && canHoldLabel(scene = scene, layout = layout, containerId = container.id, box = boundsOf(route))) return route
    val frame = layout.groups[GroupId(container.id)]?.bounds ?: return route

    fun limited(room: Float): Float = min(gap, max(MIN_RING_PX, room - 2f))
    val bandLeft = if (container.horizontal) container.titleBandPx else 0f
    val bandTop = if (container.horizontal) 0f else container.titleBandPx
    return build(
        rectOf(
            left = host.left - limited(host.left - frame.left - bandLeft),
            top = host.top - limited(host.top - frame.top - bandTop),
            right = host.right + limited(frame.right - host.right),
            bottom = host.bottom + limited(frame.bottom - host.bottom),
        ),
    )
}

/** Endpoint on the host for a flow between the host and its own event, near the event. */
private fun loopEnd(
    host: Rect,
    slot: Slot,
    events: List<Point>,
    foreignEnds: List<Point>,
): Slot {
    val side = slot.side
    val at = slot.centre.along(side)
    val direction = if (host.sideEnd(side) - at >= at - host.sideStart(side)) 1f else -1f

    fun valid(
        candidateSide: Side,
        along: Float,
    ): Boolean {
        if (along < host.sideStart(candidateSide) + LOOP_CORNER_PX) return false
        if (along > host.sideEnd(candidateSide) - LOOP_CORNER_PX) return false
        val point = host.pointOn(side = candidateSide, along = along)
        val nearEvent =
            events.any {
                val dx = it.x - point.x
                val dy = it.y - point.y
                dx * dx + dy * dy < LOOP_EVENT_CLEARANCE_PX * LOOP_EVENT_CLEARANCE_PX
            }
        if (nearEvent) return false
        return foreignEnds.none {
            sideOf(host = host, p = it) == candidateSide && abs(it.along(candidateSide) - along) < LOOP_FLOW_CLEARANCE_PX
        }
    }
    for (d in listOf(direction, -direction)) {
        val along = at + d * LOOP_OFFSET_PX
        if (valid(candidateSide = side, along = along)) return Slot(side = side, centre = host.pointOn(side = side, along = along))
    }

    // Around one corner: the neighbour sides, seen from the corner shared with the event's side; then the opposite one.
    fun neighbour(d: Float): Side =
        if (side.isHorizontal) {
            if (d > 0f) Side.RIGHT else Side.LEFT
        } else {
            if (d > 0f) Side.BOTTOM else Side.TOP
        }
    val cornerIsEnd = side == Side.BOTTOM || side == Side.RIGHT
    val opposite =
        when (side) {
            Side.BOTTOM -> Side.TOP
            Side.TOP -> Side.BOTTOM
            Side.RIGHT -> Side.LEFT
            Side.LEFT -> Side.RIGHT
        }
    for (other in listOf(neighbour(direction), neighbour(-direction), opposite)) {
        val length = host.sideEnd(other) - host.sideStart(other)
        var offset = LOOP_CORNER_PX
        while (offset <= length - LOOP_CORNER_PX) {
            val along = if (cornerIsEnd) host.sideEnd(other) - offset else host.sideStart(other) + offset
            if (valid(candidateSide = other, along = along)) return Slot(side = other, centre = host.pointOn(side = other, along = along))
            offset += LOOP_STEP_PX
        }
    }
    val fallback = (at + direction * LOOP_OFFSET_PX).coerceIn(host.sideStart(side), host.sideEnd(side))
    return Slot(side = side, centre = host.pointOn(side = side, along = fallback))
}

private fun newRoute(points: List<Point>): EdgeRoute =
    EdgeRoute.OrthogonalRounded(
        source = points.first(),
        target = points.last(),
        waypoints = points.subList(1, points.size - 1),
        cornerRadiusPx = 0f,
    )

/**
 * Puts the boundary events among [events] that are no layout node yet on the border of their hosts and reroutes their
 * flows. All events of one host must be given together. Returns [layout] itself when there is nothing to place.
 * With [canGrow] false containers keep their size, so rerouted flows stay as close to the host as the frame needs.
 */
internal fun placeBoundaryEvents(
    scene: RefineScene,
    layout: LayoutResult,
    events: List<RefineBoundary>,
    canGrow: Boolean,
): LayoutResult {
    val open = events.filter { NodeId(it.eventId) !in layout.nodes && hostRect(layout = layout, hostId = it.hostId) != null }
    if (open.isEmpty()) return layout

    val boundaryIds = scene.boundary.mapTo(HashSet()) { it.eventId }
    val openByHost = open.groupBy { it.hostId }
    val eventsByHost = scene.boundary.groupBy { it.hostId }
    val edgesAt = HashMap<String, MutableList<String>>()
    for ((id, ends) in scene.edgeEnds) {
        if (ends.first == ends.second) continue
        for (end in listOf(ends.first, ends.second)) {
            if (end in boundaryIds || end in openByHost) edgesAt.getOrPut(end) { mutableListOf() }.add(id)
        }
    }
    val loops = missingHostLoops(scene = scene, layout = layout)
    val hostOf = scene.boundary.associate { it.eventId to it.hostId }
    val loopsByHost = loops.groupBy { id -> scene.edgeEnds.getValue(id).let { hostOf[it.first] ?: it.first } }

    val nodes = LinkedHashMap(layout.nodes)
    val edges = LinkedHashMap(layout.edges)

    fun snapshot(): LayoutResult = layout.copy(nodes = nodes, edges = edges)

    for ((hostId, onHost) in openByHost) {
        val host = hostRect(layout = layout, hostId = hostId) ?: continue
        if (!host.isFiniteRect()) {
            for (event in onHost) nodes[NodeId(event.eventId)] = eventNode(Point(x = host.cx, y = host.bottom))
            continue
        }
        val foreignEnds =
            edgesAt[hostId].orEmpty().flatMap { id ->
                val route = edges[EdgeId(id)] ?: return@flatMap emptyList()
                val ends = scene.edgeEnds.getValue(id)
                val points = route.points()
                listOfNotNull(
                    points.first().takeIf { ends.first == hostId },
                    points.last().takeIf { ends.second == hostId },
                )
            }
        val wishes =
            onHost.map { event ->
                wishOf(
                    scene = scene,
                    edges = edges,
                    edgeIds = edgesAt[event.eventId].orEmpty(),
                    hostOf = hostOf,
                    event = event,
                    host = host,
                )
            }
        val taken =
            eventsByHost[hostId].orEmpty().mapNotNull { e -> nodes[NodeId(e.eventId)]?.bounds?.let { Point(x = it.cx, y = it.cy) } }
        val slots =
            distribute(host = host, wishes = wishes, foreignEnds = foreignEnds, taken = taken, hasMarker = onHost.first().hasMarker)
        for (event in onHost) nodes[NodeId(event.eventId)] = eventNode(slots.getValue(event.eventId).centre)

        var rerouted = 0

        fun gap(): Float = min(RING_PX + RING_STEP_PX * rerouted, MAX_RING_PX)

        for (event in onHost) {
            val slot = slots.getValue(event.eventId)
            val port = portOf(slot)
            for (id in edgesAt[event.eventId].orEmpty()) {
                val route = edges[EdgeId(id)] ?: continue
                val ends = scene.edgeEnds.getValue(id)
                val atSource = ends.first == event.eventId
                val points = if (atSource) route.points() else route.points().asReversed()
                if (points.size < 2) continue
                val moved =
                    if (isShortCase(points = points, port = port, side = slot.side, host = host)) {
                        listOf(port) + points.drop(1)
                    } else {
                        val ringGap = gap()
                        rerouted++
                        onRing(
                            scene = scene,
                            layout = snapshot(),
                            containerId = scene.innermostCommon(a = ends.first, b = ends.second),
                            host = host,
                            gap = ringGap,
                            canGrow = canGrow,
                        ) { ring -> routeFromPort(points = points, port = port, side = slot.side, host = host, ring = ring) }
                    }
                edges[EdgeId(id)] = route.withPoints(if (atSource) moved else moved.asReversed())
            }
        }

        // Flows back to the host need all events of the host in place.
        if (eventsByHost[hostId].orEmpty().any { NodeId(it.eventId) !in nodes }) continue
        val centres =
            eventsByHost[hostId].orEmpty().mapNotNull { e -> nodes[NodeId(e.eventId)]?.bounds?.let { Point(x = it.cx, y = it.cy) } }

        fun slotOf(eventId: String): Slot? =
            nodes[NodeId(eventId)]?.bounds?.let {
                val centre = Point(x = it.cx, y = it.cy)
                Slot(side = sideOf(host = host, p = centre), centre = centre)
            }
        for (id in loopsByHost[hostId].orEmpty()) {
            val (a, b) = scene.edgeEnds.getValue(id)
            val from = if (a in hostOf) a else b
            val start = slotOf(from) ?: continue
            val port = portOf(start)
            val other = if (from == a) b else a
            val second = if (other in hostOf) slotOf(other) ?: continue else null
            val end =
                second ?: loopEnd(host = host, slot = start, events = centres, foreignEnds = foreignEnds)
            val endPoint = if (second != null) portOf(second) else end.centre
            val ringGap = gap()
            rerouted++
            val path =
                onRing(
                    scene = scene,
                    layout = snapshot(),
                    containerId = scene.innermostCommon(a = a, b = b),
                    host = host,
                    gap = ringGap,
                    canGrow = canGrow,
                ) { ring ->
                    val out = port.movedOut(side = start.side, ring = ring)
                    val back = endPoint.movedOut(side = end.side, ring = ring)
                    simplify(listOf(port) + ringPath(ring = ring, from = out, to = back) + endPoint)
                }
            if (path.size >= 2) edges[EdgeId(id)] = newRoute(if (from == a) path else path.asReversed())
        }
    }
    return snapshot()
}

/** The decisive flow of an event: the first outgoing sequence flow, else message flow, else association. */
private fun wishOf(
    scene: RefineScene,
    edges: Map<EdgeId, EdgeRoute>,
    edgeIds: List<String>,
    hostOf: Map<String, String>,
    event: RefineBoundary,
    host: Rect,
): Wish {
    fun ends(id: String) = scene.edgeEnds.getValue(id)
    val routed = edgeIds.filter { EdgeId(it) in edges }
    val sequence =
        edgeIds.firstOrNull {
            it !in scene.messageFlowIds && ends(it).first == event.eventId && ends(it).first !in scene.noteIds
        }
    // A flow back to the host has no route yet; it counts as "without a flow".
    val backToHost = sequence != null && (hostOf[ends(sequence).second] ?: ends(sequence).second) == event.hostId
    val decisive =
        if (backToHost) {
            null
        } else {
            routed.firstOrNull { it !in scene.messageFlowIds && ends(it).first == event.eventId }
                ?: routed.firstOrNull { it in scene.messageFlowIds }
                ?: routed.firstOrNull { ends(it).first in scene.noteIds }
        }
    val route = decisive?.let { edges[EdgeId(it)] } ?: return Wish(eventId = event.eventId, side = null, along = 0f)
    val points = route.points()
    val point = if (ends(decisive).first == event.eventId) points.first() else points.last()
    val side = sideOf(host = host, p = point)
    return Wish(eventId = event.eventId, side = side, along = point.along(side))
}
