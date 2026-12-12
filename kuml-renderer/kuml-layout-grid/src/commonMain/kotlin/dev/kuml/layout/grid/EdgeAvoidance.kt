package dev.kuml.layout.grid

import dev.kuml.layout.EdgeId
import dev.kuml.layout.EdgeRoute
import dev.kuml.layout.EdgeRouteStyle
import dev.kuml.layout.LayoutEdge
import dev.kuml.layout.LayoutWarning
import dev.kuml.layout.NodeId
import dev.kuml.layout.NodeLayout
import dev.kuml.layout.Point
import dev.kuml.layout.Rect
import dev.kuml.layout.Spacing
import dev.kuml.layout.polylinePoints
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/** Warning code: an orthogonal edge crosses a foreign node and no free grid channel was found (UML-0085). */
internal const val GRID_EDGE_CROSSES_NODE: String = "grid.edge.crosses_node"

/** Boxes are shrunk by this much before the collision test: touching a border is not a collision. */
internal const val BOX_INSET_PX: Float = 1f

/** Minimum distance between a lane and the band border. */
internal const val LANE_BOX_CLEARANCE_PX: Float = 4f

/** Preferred minimum length of the stub between a box and its lane. */
internal const val MIN_STUB_PX: Float = 16f

/** Upper bound of detour candidates examined per edge (DoS guard, e.g. for huge `gridCol` hints). */
internal const val MAX_CANDIDATES_PER_EDGE: Int = 64

private const val CORNER_RADIUS_PX: Float = 8f
private const val GEOMETRY_EPS: Float = 0.01f

internal enum class Side { Top, Right, Bottom, Left }

/** [Row]: a horizontal lane at a fixed y. [Col]: a vertical lane at a fixed x. */
internal enum class Axis { Row, Col }

/** Free strip between two grid rows (axis [Axis.Row]) or columns ([Axis.Col]); gap `g` lies before row/column `g`. */
internal data class Channel(
    val axis: Axis,
    val gap: Int,
    val lo: Float,
    val hi: Float,
)

internal enum class DetourKind { RowAbove, RowBelow, ColLeft, ColRight, DiagHvh, DiagVhv }

internal data class AvoidanceResult(
    val routes: Map<EdgeId, EdgeRoute>,
    val warnings: List<LayoutWarning>,
)

private class EndPlan(
    val nodeId: NodeId,
    val box: Rect,
    val side: Side,
    val port: Point?,
    val counterCenter: Point,
) {
    var anchor: Point = port ?: sideMid(box = box, side = side)
}

private class Plan(
    val edge: LayoutEdge,
    val style: EdgeRouteStyle,
    val kind: DetourKind,
    val channel: Channel,
    val src: EndPlan,
    val tgt: EndPlan,
    val span: Float,
) {
    var lane: Float = (channel.lo + channel.hi) / 2f
}

private class Candidate(
    val kind: DetourKind,
    val axis: Axis,
    val gap: Int,
    val srcSide: Side,
    val tgtSide: Side,
)

/**
 * Post-processes the plain grid routes (UML-0085): an orthogonal edge whose route runs through a foreign
 * box is rerouted through a free channel between grid rows / columns. Edges without a collision are
 * returned unchanged (same object), `Direct` and `Bezier` edges are never touched. If no free channel
 * exists the route is kept and a [GRID_EDGE_CROSSES_NODE] warning is emitted.
 */
internal fun avoidForeignNodes(
    edges: List<LayoutEdge>,
    initial: Map<EdgeId, EdgeRoute>,
    styles: Map<EdgeId, EdgeRouteStyle>,
    nodeLayouts: Map<NodeId, NodeLayout>,
    slots: Map<NodeId, GridSlot>,
    geometry: CanvasGeometry,
    spacing: Spacing,
): AvoidanceResult {
    val boxes: List<Pair<NodeId, Rect>> = nodeLayouts.entries.map { it.key to it.value.bounds }
    val channelCache = mutableMapOf<Pair<Axis, Int>, Channel?>()

    fun channel(
        axis: Axis,
        gap: Int,
    ): Channel? =
        channelCache.getOrPut(axis to gap) {
            if (axis ==
                Axis.Row
            ) {
                rowChannel(gap = gap, slots = slots, nodeLayouts = nodeLayouts, geometry = geometry)
            } else {
                colChannel(gap = gap, slots = slots, nodeLayouts = nodeLayouts, geometry = geometry)
            }
        }

    val warnings = mutableListOf<LayoutWarning>()
    val plans = mutableListOf<Plan>()

    for (edge in edges) {
        val style = styles[edge.id] ?: continue
        if (style != EdgeRouteStyle.OrthogonalRounded && style != EdgeRouteStyle.TreeRounded) continue
        val route = initial[edge.id] ?: continue
        val sId = edge.source.nodeId
        val tId = edge.target.nodeId
        if (sId == tId) continue
        val sLayout = nodeLayouts[sId] ?: continue
        val tLayout = nodeLayouts[tId] ?: continue
        val sSlot = slots[sId] ?: continue
        val tSlot = slots[tId] ?: continue
        val pts = route.polylinePoints()
        if (!pts.all { it.isFinite() } || !isFinite(sLayout.bounds) || !isFinite(tLayout.bounds)) continue
        if (interiorsOverlap(a = sLayout.bounds, b = tLayout.bounds)) continue
        val exclude = setOf(sId, tId)
        val crossed = crossedNodes(points = pts, boxes = boxes, exclude = exclude)
        if (crossed.isEmpty()) continue

        val sPort = edge.source.portId?.let { sLayout.ports[it] }
        val tPort = edge.target.portId?.let { tLayout.ports[it] }
        val candidates =
            candidatesFor(sBox = sLayout.bounds, tBox = tLayout.bounds, sSlot = sSlot, tSlot = tSlot, initialPts = pts, geometry = geometry)
        var chosen: Plan? = null
        for (cand in candidates) {
            val ch = channel(cand.axis, cand.gap) ?: continue
            val sSide = resolveSide(cand = cand, isSource = true, port = sPort, box = sLayout.bounds) ?: continue
            val tSide = resolveSide(cand = cand, isSource = false, port = tPort, box = tLayout.bounds) ?: continue
            val sCenter = centerOf(sLayout.bounds)
            val tCenter = centerOf(tLayout.bounds)
            val span = if (cand.axis == Axis.Row) abs(tCenter.x - sCenter.x) else abs(tCenter.y - sCenter.y)
            val plan =
                Plan(
                    edge = edge,
                    style = style,
                    kind = cand.kind,
                    channel = ch,
                    src = EndPlan(nodeId = sId, box = sLayout.bounds, side = sSide, port = sPort, counterCenter = tCenter),
                    tgt = EndPlan(nodeId = tId, box = tLayout.bounds, side = tSide, port = tPort, counterCenter = sCenter),
                    span = span,
                )
            if (!collides(plan = plan, boxes = boxes, exclude = exclude)) {
                chosen = plan
                break
            }
        }
        if (chosen != null) {
            plans += chosen
        } else {
            warnings += crossWarning(id = edge.id, crossed = crossed, reason = "no free grid channel, route kept")
        }
    }

    if (plans.isEmpty()) return AvoidanceResult(routes = initial, warnings = warnings)

    spreadAnchors(plans)
    assignLanes(plans = plans, spacing = spacing)

    val replaced = mutableMapOf<EdgeId, EdgeRoute>()
    for (plan in plans) {
        val exclude = setOf(plan.src.nodeId, plan.tgt.nodeId)
        val pts = simplify(routePoints(plan = plan, lane = plan.lane))
        val ok = pts.size >= 2 && pts.all { it.isFinite() } && crossedNodes(points = pts, boxes = boxes, exclude = exclude).isEmpty()
        if (!ok) {
            // Safety net, not a regular path: the swept checks make this unreachable.
            warnings +=
                crossWarning(
                    id = plan.edge.id,
                    crossed = crossedNodes(points = initial.getValue(plan.edge.id).polylinePoints(), boxes = boxes, exclude = exclude),
                    reason = "rerouting failed, route kept",
                )
            continue
        }
        val waypoints = pts.subList(1, pts.size - 1).toList()
        replaced[plan.edge.id] =
            when (plan.style) {
                EdgeRouteStyle.TreeRounded ->
                    EdgeRoute.TreeRounded(
                        source = pts.first(),
                        target = pts.last(),
                        waypoints = waypoints,
                        cornerRadiusPx = CORNER_RADIUS_PX,
                    )
                else ->
                    EdgeRoute.OrthogonalRounded(
                        source = pts.first(),
                        target = pts.last(),
                        waypoints = waypoints,
                        cornerRadiusPx = CORNER_RADIUS_PX,
                    )
            }
    }

    val result = LinkedHashMap<EdgeId, EdgeRoute>(edges.size * 2)
    for (edge in edges) {
        val r = replaced[edge.id] ?: initial[edge.id] ?: continue
        result[edge.id] = r
    }
    return AvoidanceResult(routes = result, warnings = warnings)
}

private fun crossWarning(
    id: EdgeId,
    crossed: List<NodeId>,
    reason: String,
): LayoutWarning =
    LayoutWarning(
        code = GRID_EDGE_CROSSES_NODE,
        message =
            "Edge '${id.value}' crosses node(s) " +
                crossed.joinToString(", ") { "'${it.value}'" } + "; $reason.",
        affectedEdges = listOf(id),
        affectedNodes = crossed,
    )

// ── Candidates ───────────────────────────────────────────────────────────────

private fun candidatesFor(
    sBox: Rect,
    tBox: Rect,
    sSlot: GridSlot,
    tSlot: GridSlot,
    initialPts: List<Point>,
    geometry: CanvasGeometry,
): List<Candidate> {
    val yOverlap = sBox.top < tBox.bottom && tBox.top < sBox.bottom
    val xOverlap = sBox.left < tBox.right && tBox.left < sBox.right
    val rowAbove =
        Candidate(kind = DetourKind.RowAbove, axis = Axis.Row, gap = min(sSlot.row, tSlot.row), srcSide = Side.Top, tgtSide = Side.Top)
    val rowBelow =
        Candidate(
            kind = DetourKind.RowBelow,
            axis = Axis.Row,
            gap = max(sSlot.row + sSlot.rowSpan, tSlot.row + tSlot.rowSpan),
            srcSide = Side.Bottom,
            tgtSide = Side.Bottom,
        )
    val colLeft =
        Candidate(kind = DetourKind.ColLeft, axis = Axis.Col, gap = min(sSlot.col, tSlot.col), srcSide = Side.Left, tgtSide = Side.Left)
    val colRight =
        Candidate(
            kind = DetourKind.ColRight,
            axis = Axis.Col,
            gap = max(sSlot.col + sSlot.colSpan, tSlot.col + tSlot.colSpan),
            srcSide = Side.Right,
            tgtSide = Side.Right,
        )
    val out = mutableListOf<Candidate>()
    when {
        yOverlap -> {
            out += rowAbove
            out += rowBelow
        }
        xOverlap -> {
            out += colLeft
            out += colRight
        }
        else -> {
            val first = initialPts.first()
            val last = initialPts.last()
            // (a) vertical lanes in column gaps between the two columns.
            val srcLeft = sBox.right <= tBox.left
            val lSlot = if (srcLeft) sSlot else tSlot
            val rSlot = if (srcLeft) tSlot else sSlot
            val midX = (first.x + last.x) / 2f
            for (k in orderedGaps(from = lSlot.col + lSlot.colSpan, to = rSlot.col, lines = geometry.colX, mid = midX)) {
                val sSide = if (srcLeft) Side.Right else Side.Left
                out += Candidate(kind = DetourKind.DiagHvh, axis = Axis.Col, gap = k, srcSide = sSide, tgtSide = opposite(sSide))
            }
            // (b) horizontal lanes in row gaps between the two rows.
            val srcAbove = sBox.bottom <= tBox.top
            val uSlot = if (srcAbove) sSlot else tSlot
            val dSlot = if (srcAbove) tSlot else sSlot
            val midY = (first.y + last.y) / 2f
            for (k in orderedGaps(from = uSlot.row + uSlot.rowSpan, to = dSlot.row, lines = geometry.rowY, mid = midY)) {
                val sSide = if (srcAbove) Side.Bottom else Side.Top
                out += Candidate(kind = DetourKind.DiagVhv, axis = Axis.Row, gap = k, srcSide = sSide, tgtSide = opposite(sSide))
            }
            out += rowAbove
            out += rowBelow
            out += colLeft
            out += colRight
        }
    }
    return if (out.size > MAX_CANDIDATES_PER_EDGE) out.subList(0, MAX_CANDIDATES_PER_EDGE) else out
}

/** Gaps `from..to` ordered by distance of their grid line to [mid] (tie: smaller gap), capped. */
private fun orderedGaps(
    from: Int,
    to: Int,
    lines: FloatArray,
    mid: Float,
): List<Int> {
    if (to < from || from < 0 || to >= lines.size) return emptyList()
    var lo = from
    var hi = to
    if (hi - lo + 1 > MAX_CANDIDATES_PER_EDGE) {
        // Binary search for the grid line closest to mid (lines are non-decreasing), then take a window.
        var a = from
        var b = to
        while (a < b) {
            val m = (a + b) / 2
            if (lines[m] < mid) a = m + 1 else b = m
        }
        lo = max(from, a - MAX_CANDIDATES_PER_EDGE / 2)
        hi = min(to, a + MAX_CANDIDATES_PER_EDGE / 2)
    }
    return (lo..hi).sortedWith(compareBy<Int> { abs(lines[it] - mid) }.thenBy { it })
}

private fun opposite(side: Side): Side =
    when (side) {
        Side.Top -> Side.Bottom
        Side.Bottom -> Side.Top
        Side.Left -> Side.Right
        Side.Right -> Side.Left
    }

private fun resolveSide(
    cand: Candidate,
    isSource: Boolean,
    port: Point?,
    box: Rect,
): Side? {
    val want = if (isSource) cand.srcSide else cand.tgtSide
    if (port == null) return want
    val actual = sideOf(point = port, box = box)
    val allowed: Set<Side> =
        when (cand.kind) {
            DetourKind.RowAbove -> setOf(Side.Top, Side.Left, Side.Right)
            DetourKind.RowBelow -> setOf(Side.Bottom, Side.Left, Side.Right)
            DetourKind.ColLeft -> setOf(Side.Left, Side.Top, Side.Bottom)
            DetourKind.ColRight -> setOf(Side.Right, Side.Top, Side.Bottom)
            DetourKind.DiagHvh, DetourKind.DiagVhv -> setOf(want)
        }
    return if (actual in allowed) actual else null
}

// ── Channels ─────────────────────────────────────────────────────────────────

internal fun rowChannel(
    gap: Int,
    slots: Map<NodeId, GridSlot>,
    nodeLayouts: Map<NodeId, NodeLayout>,
    geometry: CanvasGeometry,
): Channel? {
    if (gap < 0 || gap > geometry.rowHeights.size) return null
    var lo = 0f
    var hi = geometry.canvasSize.height
    for ((id, slot) in slots) {
        val b = nodeLayouts[id]?.bounds ?: continue
        if (slot.row + slot.rowSpan <= gap) {
            lo = max(lo, b.bottom)
        } else if (slot.row >= gap) {
            hi = min(hi, b.top)
        }
    }
    return if (hi - lo < 2f * LANE_BOX_CLEARANCE_PX + 1f) null else Channel(axis = Axis.Row, gap = gap, lo = lo, hi = hi)
}

internal fun colChannel(
    gap: Int,
    slots: Map<NodeId, GridSlot>,
    nodeLayouts: Map<NodeId, NodeLayout>,
    geometry: CanvasGeometry,
): Channel? {
    if (gap < 0 || gap > geometry.colWidths.size) return null
    var lo = 0f
    var hi = geometry.canvasSize.width
    for ((id, slot) in slots) {
        val b = nodeLayouts[id]?.bounds ?: continue
        if (slot.col + slot.colSpan <= gap) {
            lo = max(lo, b.right)
        } else if (slot.col >= gap) {
            hi = min(hi, b.left)
        }
    }
    return if (hi - lo < 2f * LANE_BOX_CLEARANCE_PX + 1f) null else Channel(axis = Axis.Col, gap = gap, lo = lo, hi = hi)
}

// ── Route construction ───────────────────────────────────────────────────────

private fun outward(side: Side): Point =
    when (side) {
        Side.Top -> Point(x = 0f, y = -1f)
        Side.Right -> Point(x = 1f, y = 0f)
        Side.Bottom -> Point(x = 0f, y = 1f)
        Side.Left -> Point(x = -1f, y = 0f)
    }

private fun endPoints(
    e: EndPlan,
    axis: Axis,
    lane: Float,
): List<Point> {
    val a = e.anchor
    val lateral =
        if (axis == Axis.Row) e.side == Side.Left || e.side == Side.Right else e.side == Side.Top || e.side == Side.Bottom
    if (!lateral) {
        return listOf(a, if (axis == Axis.Row) Point(x = a.x, y = lane) else Point(x = lane, y = a.y))
    }
    val d = outward(e.side)
    val p = Point(x = a.x + d.x * MIN_STUB_PX, y = a.y + d.y * MIN_STUB_PX)
    return listOf(a, p, if (axis == Axis.Row) Point(x = p.x, y = lane) else Point(x = lane, y = p.y))
}

private fun routePoints(
    plan: Plan,
    lane: Float,
): List<Point> =
    endPoints(e = plan.src, axis = plan.channel.axis, lane = lane) +
        endPoints(e = plan.tgt, axis = plan.channel.axis, lane = lane).reversed()

/** Exact check of the centre-anchored route plus conservative swept checks for the stubs and the lane band. */
private fun collides(
    plan: Plan,
    boxes: List<Pair<NodeId, Rect>>,
    exclude: Set<NodeId>,
): Boolean {
    val axis = plan.channel.axis
    val lane0 = (plan.channel.lo + plan.channel.hi) / 2f
    val pts = routePoints(plan = plan, lane = lane0)
    if (crossedNodes(points = pts, boxes = boxes, exclude = exclude).isNotEmpty()) return true
    val swept = mutableListOf<Rect>()
    for (e in listOf(plan.src, plan.tgt)) {
        if (e.port != null) continue
        val b = e.box
        swept +=
            if (axis == Axis.Row) {
                val edgeY = if (e.side == Side.Top) b.top else b.bottom
                rectOf(x0 = b.left, y0 = min(edgeY, lane0), x1 = b.right, y1 = max(edgeY, lane0))
            } else {
                val edgeX = if (e.side == Side.Left) b.left else b.right
                rectOf(x0 = min(edgeX, lane0), y0 = b.top, x1 = max(edgeX, lane0), y1 = b.bottom)
            }
    }
    val minX = pts.minOf { it.x }
    val maxX = pts.maxOf { it.x }
    val minY = pts.minOf { it.y }
    val maxY = pts.maxOf { it.y }
    val c = plan.channel
    swept +=
        if (axis == Axis.Row) {
            rectOf(x0 = minX, y0 = c.lo + LANE_BOX_CLEARANCE_PX, x1 = maxX, y1 = c.hi - LANE_BOX_CLEARANCE_PX)
        } else {
            rectOf(x0 = c.lo + LANE_BOX_CLEARANCE_PX, y0 = minY, x1 = c.hi - LANE_BOX_CLEARANCE_PX, y1 = maxY)
        }
    for ((id, box) in boxes) {
        if (id in exclude) continue
        if (swept.any { sweptHitsInterior(rect = it, box = box) }) return true
    }
    return false
}

// ── Anchor spreading (rule 8) and lanes (rule 9) ─────────────────────────────

private class AnchorEntry(
    val plan: Plan,
    val end: EndPlan,
    val negative: Boolean,
    val span: Float,
)

private fun spreadAnchors(plans: List<Plan>) {
    val groups = LinkedHashMap<Pair<String, Side>, MutableList<AnchorEntry>>()
    for (plan in plans) {
        for (end in listOf(plan.src, plan.tgt)) {
            if (end.port != null) continue
            val own = centerOf(end.box)
            val horizontalSide = end.side == Side.Top || end.side == Side.Bottom
            val delta = if (horizontalSide) end.counterCenter.x - own.x else end.counterCenter.y - own.y
            groups.getOrPut(end.nodeId.value to end.side) { mutableListOf() } +=
                AnchorEntry(plan = plan, end = end, negative = delta < 0f, span = abs(delta))
        }
    }
    for ((key, entries) in groups) {
        val side = key.second
        val neg =
            entries.filter { it.negative }.sortedWith(compareBy<AnchorEntry> { it.span }.thenBy { it.plan.edge.id.value })
        val pos =
            entries.filter { !it.negative }.sortedWith(
                compareByDescending<AnchorEntry> { it.span }.thenByDescending { it.plan.edge.id.value },
            )
        val ordered = neg + pos
        val n = ordered.size
        for ((i, entry) in ordered.withIndex()) {
            val b = entry.end.box
            val ratio = (i + 1).toFloat() / (n + 1).toFloat()
            entry.end.anchor =
                when (side) {
                    Side.Top -> Point(x = b.left + b.width * ratio, y = b.top)
                    Side.Bottom -> Point(x = b.left + b.width * ratio, y = b.bottom)
                    Side.Left -> Point(x = b.left, y = b.top + b.height * ratio)
                    Side.Right -> Point(x = b.right, y = b.top + b.height * ratio)
                }
        }
    }
}

private fun assignLanes(
    plans: List<Plan>,
    spacing: Spacing,
) {
    val byChannel = LinkedHashMap<Pair<Axis, Int>, MutableList<Plan>>()
    for (plan in plans) byChannel.getOrPut(plan.channel.axis to plan.channel.gap) { mutableListOf() } += plan
    val e2e = if (spacing.edgeToEdge.isFinite() && spacing.edgeToEdge > 0f) spacing.edgeToEdge else 12f
    for (list in byChannel.values) {
        val ch = list.first().channel
        val g1 =
            list
                .filter { it.kind == DetourKind.RowBelow || it.kind == DetourKind.ColRight }
                .sortedWith(compareBy<Plan> { it.span }.thenBy { it.edge.id.value })
        val g2 =
            list
                .filter { it.kind == DetourKind.DiagHvh || it.kind == DetourKind.DiagVhv }
                .sortedBy { it.edge.id.value }
        val g3 =
            list
                .filter { it.kind == DetourKind.RowAbove || it.kind == DetourKind.ColLeft }
                .sortedWith(compareByDescending<Plan> { it.span }.thenByDescending { it.edge.id.value })
        val ordered = g1 + g2 + g3
        val n = ordered.size
        val mid = (ch.lo + ch.hi) / 2f
        val step = min(e2e, (ch.hi - ch.lo - 2f * LANE_BOX_CLEARANCE_PX) / (n + 1)).coerceAtLeast(0f)
        val ys = FloatArray(n) { i -> mid + (i - (n - 1) / 2f) * step }
        // Keep the innermost stubs at least MIN_STUB_PX long where the band allows it.
        val needLow = g1.isNotEmpty() || g2.isNotEmpty()
        val needHigh = g3.isNotEmpty() || g2.isNotEmpty()
        val down = if (needLow) max(0f, MIN_STUB_PX - (ys.first() - ch.lo)) else 0f
        val up = if (needHigh) max(0f, MIN_STUB_PX - (ch.hi - ys.last())) else 0f
        val minShift = ch.lo + LANE_BOX_CLEARANCE_PX - ys.first()
        val maxShift = ch.hi - LANE_BOX_CLEARANCE_PX - ys.last()
        val shift = (down - up).coerceIn(min(minShift, maxShift), max(minShift, maxShift))
        for ((i, plan) in ordered.withIndex()) plan.lane = ys[i] + shift
    }
}

// ── Geometry helpers ─────────────────────────────────────────────────────────

private val Rect.left: Float get() = origin.x
private val Rect.top: Float get() = origin.y
private val Rect.right: Float get() = origin.x + size.width
private val Rect.bottom: Float get() = origin.y + size.height
private val Rect.width: Float get() = size.width
private val Rect.height: Float get() = size.height

private fun Point.isFinite(): Boolean = x.isFinite() && y.isFinite()

private fun isFinite(r: Rect): Boolean = r.origin.isFinite() && r.size.width.isFinite() && r.size.height.isFinite()

private fun rectOf(
    x0: Float,
    y0: Float,
    x1: Float,
    y1: Float,
): Rect = Rect(origin = Point(x = min(x0, x1), y = min(y0, y1)), size = dev.kuml.layout.Size(width = abs(x1 - x0), height = abs(y1 - y0)))

private fun interiorsOverlap(
    a: Rect,
    b: Rect,
): Boolean = a.left < b.right && b.left < a.right && a.top < b.bottom && b.top < a.bottom

/**
 * `true` when the segment `a`–`b` passes through the open interior of [box] shrunk by [inset]
 * (Liang–Barsky with strict inequalities: touching the border does not count).
 */
internal fun segmentHitsInterior(
    a: Point,
    b: Point,
    box: Rect,
    inset: Float = BOX_INSET_PX,
): Boolean {
    val minX = box.left + inset
    val maxX = box.right - inset
    val minY = box.top + inset
    val maxY = box.bottom - inset
    if (minX >= maxX || minY >= maxY) return false
    var t0 = 0f
    var t1 = 1f
    val dx = b.x - a.x
    val dy = b.y - a.y
    if (dx == 0f) {
        if (!(a.x > minX && a.x < maxX)) return false
    } else {
        val ta = (minX - a.x) / dx
        val tb = (maxX - a.x) / dx
        t0 = max(t0, min(ta, tb))
        t1 = min(t1, max(ta, tb))
    }
    if (dy == 0f) {
        if (!(a.y > minY && a.y < maxY)) return false
    } else {
        val ta = (minY - a.y) / dy
        val tb = (maxY - a.y) / dy
        t0 = max(t0, min(ta, tb))
        t1 = min(t1, max(ta, tb))
    }
    return t0 < t1 || (dx == 0f && dy == 0f)
}

/** Conservative overlap test of a swept rectangle with the interior of [box] shrunk by [inset]. */
internal fun sweptHitsInterior(
    rect: Rect,
    box: Rect,
    inset: Float = BOX_INSET_PX,
): Boolean =
    rect.left < box.right - inset &&
        rect.right > box.left + inset &&
        rect.top < box.bottom - inset &&
        rect.bottom > box.top + inset

/** Ids (sorted) of the boxes, not in [exclude], whose interior is crossed by the polyline [points]. */
internal fun crossedNodes(
    points: List<Point>,
    boxes: List<Pair<NodeId, Rect>>,
    exclude: Set<NodeId>,
): List<NodeId> {
    val hit = mutableListOf<NodeId>()
    for ((id, box) in boxes) {
        if (id in exclude) continue
        for (i in 0 until points.size - 1) {
            if (segmentHitsInterior(a = points[i], b = points[i + 1], box = box)) {
                hit += id
                break
            }
        }
    }
    return hit.sortedBy { it.value }
}

/** Side of [box] closest to [point] (tie order: Top, Right, Bottom, Left). */
internal fun sideOf(
    point: Point,
    box: Rect,
): Side {
    val dTop = abs(point.y - box.top)
    val dRight = abs(point.x - box.right)
    val dBottom = abs(point.y - box.bottom)
    val dLeft = abs(point.x - box.left)
    val m = minOf(dTop, dRight, dBottom, dLeft)
    return when (m) {
        dTop -> Side.Top
        dRight -> Side.Right
        dBottom -> Side.Bottom
        else -> Side.Left
    }
}

private fun sideMid(
    box: Rect,
    side: Side,
): Point =
    when (side) {
        Side.Top -> Point(x = box.left + box.width / 2f, y = box.top)
        Side.Bottom -> Point(x = box.left + box.width / 2f, y = box.bottom)
        Side.Left -> Point(x = box.left, y = box.top + box.height / 2f)
        Side.Right -> Point(x = box.right, y = box.top + box.height / 2f)
    }

/** Removes duplicate and collinear points (first and last point are kept). */
internal fun simplify(points: List<Point>): List<Point> {
    val dedup = mutableListOf<Point>()
    for (p in points) {
        val last = dedup.lastOrNull()
        if (last == null || abs(last.x - p.x) > GEOMETRY_EPS || abs(last.y - p.y) > GEOMETRY_EPS) dedup += p
    }
    if (dedup.size < 3) return dedup
    val out = mutableListOf(dedup.first())
    for (i in 1 until dedup.size - 1) {
        val a = out.last()
        val b = dedup[i]
        val c = dedup[i + 1]
        val sameX = abs(a.x - b.x) <= GEOMETRY_EPS && abs(b.x - c.x) <= GEOMETRY_EPS
        val sameY = abs(a.y - b.y) <= GEOMETRY_EPS && abs(b.y - c.y) <= GEOMETRY_EPS
        if (!sameX && !sameY) out += b
    }
    out += dedup.last()
    return out
}
