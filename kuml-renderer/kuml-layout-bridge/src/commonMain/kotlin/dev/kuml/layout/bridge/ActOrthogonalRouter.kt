package dev.kuml.layout.bridge

import dev.kuml.layout.EdgeId
import dev.kuml.layout.EdgeRoute
import dev.kuml.layout.Point
import dev.kuml.layout.Rect
import dev.kuml.layout.bridge.port.IbdObstacleRouter

/** Public facade over the obstacle router for callers outside this module (the SVG renderer's pin routing). */
public object ActObstacleRouting {
    /**
     * Orthogonal polyline from [from] to [to] that keeps 8 px away from [obstacles]. [fromNormal] / [toNormal] are the
     * outward directions at the two ends. Bounded by the router's own search limits.
     */
    public fun route(
        from: Point,
        fromNormal: Point,
        to: Point,
        toNormal: Point,
        obstacles: List<Rect>,
    ): List<Point> = IbdObstacleRouter.route(from = from, fromDir = fromNormal, to = to, toDir = toNormal, obstacles = obstacles)

    /** `true` when a segment of [path] crosses the interior of one of [obstacles]. */
    public fun hits(
        path: List<Point>,
        obstacles: List<Rect>,
    ): Boolean = IbdObstacleRouter.collisions(path = path, obstacles = obstacles) > 0
}

/** One flow with the geometry the router needs. */
internal data class ActEdgeEnds(
    val id: String,
    val source: String,
    val target: String,
)

/**
 * Orthogonal routing for swimlane-column activity layouts (PAL wave 2F).
 *
 * Forward edges leave at the bottom of the source and arrive at the top of the target (decision diamonds with several
 * outgoing edges leave at their left / right tip). Several edges at one side share it evenly (minimum 8 px apart on a
 * box wide enough, never the same point). Back edges leave at the right of the source, run up in the right-hand
 * corridor of the source lane and come back at the target; foreign lanes are crossed horizontally at the height of the
 * target row only. Everything else is delegated to the obstacle router.
 */
internal object ActOrthogonalRouter {
    private const val SIDE_MARGIN = 2f
    private const val CORNER = 0f
    private const val STUB = 4f
    private const val SIDE_SLACK = 4f
    private const val MAX_MERGES = 64
    private const val MAX_MERGE_INPUTS = 16
    private const val MAX_PERMUTED_INPUTS = 4
    private const val MAX_DECISION_OUTS_PERMUTED = 4
    private const val MAX_DECISIONS = 64
    private const val HOOK_SEGMENTS = 3
    private const val HOOK_REACH = 3 * STUB
    private const val MIN_HOOK_LENGTH = 1f
    private const val MIN_OVERLAP = 4f
    private const val AXIS_EPS = 0.5f
    private val DOWN = Point(x = 0f, y = 1f)
    private val UP = Point(x = 0f, y = -1f)
    private val LEFT = Point(x = -1f, y = 0f)
    private val RIGHT = Point(x = 1f, y = 0f)

    fun routeAll(
        nodes: Map<String, Rect>,
        kinds: Map<String, ActRouteNodeKind>,
        edges: List<ActEdgeEnds>,
        backEdges: Set<String>,
        laneOfNode: Map<String, String>,
        corridorX: Map<String, Float>,
    ): Map<EdgeId, EdgeRoute> {
        val out = LinkedHashMap<EdgeId, EdgeRoute>()
        val live = edges.filter { it.source in nodes && it.target in nodes && it.source != it.target }

        fun cx(id: String) = nodes.getValue(id).let { it.origin.x + it.size.width / 2f }
        val forward = live.filter { it.id !in backEdges }
        val outBy = forward.groupBy { it.source }
        val inBy = forward.groupBy { it.target }

        // Sources: assign start point and direction per edge.
        val start = HashMap<String, Pair<Point, Point>>()
        for ((s, list) in outBy) {
            val r = nodes.getValue(s)
            val sorted = list.sortedWith(compareBy({ cx(it.target) }, { it.id }))
            val bottom = r.origin.y + r.size.height
            val diamond = kinds[s] == ActRouteNodeKind.DECISION || kinds[s] == ActRouteNodeKind.MERGE
            if (diamond && sorted.size >= 2) {
                val cy = r.origin.y + r.size.height / 2f
                val mid = sorted.drop(1).dropLast(1)
                start[sorted.first().id] = Point(x = r.origin.x, y = cy) to LEFT
                // Two outgoing edges use the left tip and the bottom, so the right side stays free for the node name.
                start[sorted.last().id] =
                    if (sorted.size ==
                        2
                    ) {
                        Point(x = r.origin.x + r.size.width / 2f, y = bottom) to DOWN
                    } else {
                        Point(x = r.origin.x + r.size.width, y = cy) to
                            RIGHT
                    }
                mid.forEachIndexed { i, e ->
                    start[e.id] = Point(x = spread(r = r, i = i, n = mid.size, wide = false), y = bottom) to DOWN
                }
            } else {
                sorted.forEachIndexed { i, e ->
                    start[e.id] =
                        Point(x = spread(r = r, i = i, n = sorted.size, wide = !diamond), y = bottom) to DOWN
                }
            }
        }
        val sideEntries =
            assignFinalSideEntries(nodes = nodes, kinds = kinds, inBy = inBy, start = start, cx = ::cx)
        val end = HashMap<String, Pair<Point, Point>>()
        for ((t, list) in inBy) {
            val r = nodes.getValue(t)
            val sorted = list.sortedWith(compareBy({ cx(it.source) }, { it.id })).filter { it.id !in sideEntries }
            sorted.forEachIndexed { i, e ->
                end[e.id] = Point(x = spread(r = r, i = i, n = sorted.size, wide = true), y = r.origin.y) to UP
            }
        }
        end.putAll(sideEntries)

        for (e in forward) {
            val (p0, d0) = start.getValue(e.id)
            val (p1, d1) = end.getValue(e.id)
            out[EdgeId(e.id)] = toRoute(routeEdge(nodes = nodes, e = e, p0 = p0, d0 = d0, p1 = p1, d1 = d1))
        }

        repairDecisionExits(nodes = nodes, kinds = kinds, outBy = outBy, start = start, end = end, out = out, cx = ::cx)

        reorderMergeInputs(
            nodes = nodes,
            kinds = kinds,
            inBy = inBy,
            sideEntries = sideEntries,
            start = start,
            end = end,
            out = out,
            cx = ::cx,
        )

        // Back edges: right side of the source, corridor of its lane, back into the target.
        val perLane = HashMap<String, Int>()
        for (e in live.filter { it.id in backEdges }) {
            val s = nodes.getValue(e.source)
            val t = nodes.getValue(e.target)
            val lane = laneOfNode[e.source]
            val idx = perLane[lane ?: ""] ?: 0
            perLane[lane ?: ""] = idx + 1
            val corridor = (lane?.let { corridorX[it] } ?: (s.origin.x + s.size.width + 12f)) - idx * 5f
            val sy = s.origin.y + s.size.height / 2f
            val ty = t.origin.y + t.size.height / 2f
            val enterRight = t.origin.x + t.size.width + 6f < corridor
            val tx = if (enterRight) t.origin.x + t.size.width else t.origin.x
            val pts =
                listOf(
                    Point(x = s.origin.x + s.size.width, y = sy),
                    Point(x = corridor, y = sy),
                    Point(x = corridor, y = ty),
                    Point(x = tx, y = ty),
                )
            val obstacles = nodes.filterKeys { it != e.source && it != e.target }.values.toList()
            val clean = IbdObstacleRouter.collisions(path = pts, obstacles = obstacles) == 0
            out[EdgeId(e.id)] =
                toRoute(
                    if (clean) {
                        pts
                    } else {
                        run {
                            val d = if (enterRight) RIGHT else LEFT
                            val a = Point(x = pts.first().x + STUB, y = pts.first().y)
                            val b = Point(x = pts.last().x + d.x * STUB, y = pts.last().y)
                            IbdObstacleRouter.simplifyPath(
                                listOf(pts.first()) +
                                    IbdObstacleRouter.route(from = a, fromDir = RIGHT, to = b, toDir = d, obstacles = obstacles) +
                                    listOf(pts.last()),
                            )
                        }
                    },
                )
        }
        return out
    }

    private enum class Spike { LEFT, RIGHT, BOTTOM }

    /**
     * Wave 78: decision exits without hooks. The usual assignment (left tip, bottom, right tip by the x of the targets)
     * can send two targets that lie below each other out of one side, so a route first leaves the tip, turns back, or
     * runs on the line of a sibling. Only when such a defect exists, the exits are re-assigned: each tip carries at
     * most one edge, the bottom takes the rest. The best assignment (hooks and overlaps, collisions with boxes,
     * crossings, bends; lexicographic) is adopted only if it is strictly better, so clean decisions stay byte-identical.
     * Candidates are tried in a fixed order (fewest right-tip exits, then by edge id), ties keep the first.
     */
    private fun repairDecisionExits(
        nodes: Map<String, Rect>,
        kinds: Map<String, ActRouteNodeKind>,
        outBy: Map<String, List<ActEdgeEnds>>,
        start: MutableMap<String, Pair<Point, Point>>,
        end: Map<String, Pair<Point, Point>>,
        out: MutableMap<EdgeId, EdgeRoute>,
        cx: (String) -> Float,
    ) {
        val decisions =
            outBy.entries
                .filter { kinds[it.key] == ActRouteNodeKind.DECISION && it.value.size >= 2 }
                .sortedBy { it.key }
                .take(MAX_DECISIONS)
        for ((s, list) in decisions) {
            val r = nodes.getValue(s)
            val edges = list.sortedWith(compareBy({ cx(it.target) }, { it.id }))
            val ids = edges.map { it.id }
            val cy = r.origin.y + r.size.height / 2f
            val bottom = r.origin.y + r.size.height

            fun pts(id: String): List<Point> = polylinePoints(out.getValue(EdgeId(id))) ?: emptyList()

            fun scoreOf(
                routes: Map<String, List<Point>>,
                dirs: Map<String, Point>,
            ): List<Int> {
                var defects = 0
                var collisions = 0
                var bends = 0
                for ((id, p) in routes) {
                    val sibs = routes.filterKeys { it != id }.values.toList()
                    defects += hookScore(route = p, exitDirection = dirs.getValue(id), siblings = sibs)
                    val target = edges.first { it.id == id }.target
                    collisions +=
                        IbdObstacleRouter.collisions(path = p, obstacles = nodes.filterKeys { k -> k != s && k != target }.values.toList())
                    bends += maxOf(0, p.size - 2)
                }
                val all =
                    out.entries.filter { it.key.value !in routes }.mapNotNull { polylinePoints(it.value) } + routes.values
                return listOf(defects, collisions, countCrossings(all), bends)
            }

            val current = ids.associateWith { pts(it) }
            val currentScore = scoreOf(routes = current, dirs = ids.associateWith { start.getValue(it).second })
            if (currentScore[0] == 0) continue

            val memo = HashMap<String, List<Point>>()

            fun route(
                e: ActEdgeEnds,
                p0: Point,
                d0: Point,
            ): List<Point> =
                memo.getOrPut("${e.id}|${p0.x}|${p0.y}") {
                    val (p1, d1) = end.getValue(e.id)
                    routeEdge(nodes = nodes, e = e, p0 = p0, d0 = d0, p1 = p1, d1 = d1)
                }

            val assignments: List<List<Spike>> =
                if (edges.size <= MAX_DECISION_OUTS_PERMUTED) {
                    allAssignments(edges.size)
                        .filter { a -> a.count { it == Spike.LEFT } <= 1 && a.count { it == Spike.RIGHT } <= 1 }
                        .sortedWith(
                            compareBy({ a -> a.count { it == Spike.RIGHT } }, { a -> a.joinToString("") { it.ordinal.toString() } }),
                        )
                } else {
                    listOf(positionRule(edges = edges, r = r, cx = cx))
                }
            var bestScore = currentScore
            var best: Pair<Map<String, List<Point>>, Map<String, Pair<Point, Point>>>? = null
            for (a in assignments) {
                val m = a.count { it == Spike.BOTTOM }
                var bi = 0
                val starts = HashMap<String, Pair<Point, Point>>()
                edges.forEachIndexed { i, e ->
                    starts[e.id] =
                        when (a[i]) {
                            Spike.LEFT -> Point(x = r.origin.x, y = cy) to LEFT
                            Spike.RIGHT -> Point(x = r.origin.x + r.size.width, y = cy) to RIGHT
                            Spike.BOTTOM -> Point(x = spread(r = r, i = bi++, n = m, wide = false), y = bottom) to DOWN
                        }
                }
                val routes =
                    edges.associate { e ->
                        e.id to
                            route(e = e, p0 = starts.getValue(e.id).first, d0 = starts.getValue(e.id).second)
                    }
                val score = scoreOf(routes = routes, dirs = starts.mapValues { it.value.second })
                if (lexLess(a = score, b = bestScore)) {
                    bestScore = score
                    best = routes to starts
                }
            }
            best?.let { (routes, starts) ->
                for ((id, p) in routes) out[EdgeId(id)] = toRoute(p)
                start.putAll(starts)
            }
        }
    }

    private fun lexLess(
        a: List<Int>,
        b: List<Int>,
    ): Boolean {
        for (i in a.indices) {
            if (a[i] != b[i]) return a[i] < b[i]
        }
        return false
    }

    private fun allAssignments(n: Int): List<List<Spike>> =
        if (n == 0) listOf(emptyList()) else allAssignments(n - 1).flatMap { rest -> Spike.entries.map { rest + it } }

    /** More than four exits: by the position of the target relative to the diamond; one edge per tip, the rest at the bottom. */
    private fun positionRule(
        edges: List<ActEdgeEnds>,
        r: Rect,
        cx: (String) -> Float,
    ): List<Spike> {
        val mid = r.origin.x + r.size.width / 2f
        val side = edges.map { e -> cx(e.target) - mid }
        val spikes = MutableList(edges.size) { Spike.BOTTOM }
        for ((dir, spike) in listOf(-1f to Spike.LEFT, 1f to Spike.RIGHT)) {
            val far =
                edges.indices
                    .filter { kotlin.math.abs(side[it]) > r.size.width / 2f && (side[it] < 0f) == (dir < 0f) }
                    .maxWithOrNull(compareBy({ kotlin.math.abs(side[it]) }, { -it }))
            if (far != null) spikes[far] = spike
        }
        return spikes
    }

    /**
     * Number of defects of an exit route: segments that run against [exitDirection] among the first three segments
     * (longer than 1 px) within 12 px of path length from the tip, plus segments lying on the line of a sibling route for at least 4 px.
     */
    internal fun hookScore(
        route: List<Point>,
        exitDirection: Point,
        siblings: List<List<Point>>,
    ): Int {
        var defects = 0
        var travelled = 0f
        for ((a, b) in route.zipWithNext().take(HOOK_SEGMENTS)) {
            val dx = b.x - a.x
            val dy = b.y - a.y
            val len = kotlin.math.abs(dx) + kotlin.math.abs(dy)
            // A turn-back far away from the tip is an ordinary approach to the target, not a hook.
            if (len > MIN_HOOK_LENGTH && dx * exitDirection.x + dy * exitDirection.y < 0f && travelled <= HOOK_REACH) defects++
            travelled += len
        }
        for ((a, b) in route.zipWithNext()) {
            if (siblings.any { sib ->
                    sib.zipWithNext().any { (c, d) -> collinearOverlap(a = a, b = b, c = c, d = d) >= MIN_OVERLAP }
                }
            ) {
                defects++
            }
        }
        return defects
    }

    /** `true` when [route] has a hook or runs along a sibling route. */
    internal fun hasHook(
        route: List<Point>,
        exitDirection: Point,
        siblings: List<List<Point>>,
    ): Boolean = hookScore(route = route, exitDirection = exitDirection, siblings = siblings) > 0

    private fun collinearOverlap(
        a: Point,
        b: Point,
        c: Point,
        d: Point,
    ): Float {
        val ah = kotlin.math.abs(a.y - b.y) <= AXIS_EPS
        val ch = kotlin.math.abs(c.y - d.y) <= AXIS_EPS
        val av = kotlin.math.abs(a.x - b.x) <= AXIS_EPS
        val cv = kotlin.math.abs(c.x - d.x) <= AXIS_EPS
        return when {
            ah && ch && kotlin.math.abs(a.y - c.y) <= AXIS_EPS ->
                minOf(maxOf(a.x, b.x), maxOf(c.x, d.x)) - maxOf(minOf(a.x, b.x), minOf(c.x, d.x))
            av && cv && kotlin.math.abs(a.x - c.x) <= AXIS_EPS ->
                minOf(maxOf(a.y, b.y), maxOf(c.y, d.y)) - maxOf(minOf(a.y, b.y), minOf(c.y, d.y))
            else -> 0f
        }
    }

    /**
     * PAL wave I (4): the inputs of a merge take their slots at the top edge in the order of their sources' x. When the
     * routes then cross because they approach from a different side, the slots are re-assigned in the order of the
     * routes' approach coordinate (x of the last bend before the slot; ties by id). Adopted only if the number of
     * crossings among all routes strictly drops, so already clean merges stay byte-identical.
     */
    private fun reorderMergeInputs(
        nodes: Map<String, Rect>,
        kinds: Map<String, ActRouteNodeKind>,
        inBy: Map<String, List<ActEdgeEnds>>,
        sideEntries: Map<String, Pair<Point, Point>>,
        start: Map<String, Pair<Point, Point>>,
        end: MutableMap<String, Pair<Point, Point>>,
        out: MutableMap<EdgeId, EdgeRoute>,
        cx: (String) -> Float,
    ) {
        for ((t, list) in inBy.entries.take(MAX_MERGES)) {
            if (kinds[t] != ActRouteNodeKind.MERGE) continue
            val inputs = list.filter { it.id !in sideEntries }.take(MAX_MERGE_INPUTS)
            if (inputs.size < 2) continue
            val r = nodes.getValue(t)
            val current = inputs.sortedWith(compareBy({ cx(it.source) }, { it.id }))

            fun approachX(e: ActEdgeEnds): Float {
                val pts = polylinePoints(out.getValue(EdgeId(e.id))) ?: return cx(e.source)
                val last = pts.last()
                return pts.asReversed().firstOrNull { kotlin.math.abs(it.x - last.x) > 1f }?.x ?: last.x
            }
            val heuristic = inputs.sortedWith(compareBy({ approachX(it) }, { it.id }))
            val orders =
                (if (inputs.size <= MAX_PERMUTED_INPUTS) permutations(current) else emptyList()) + listOf(heuristic)
            val currentIds = current.map { it.id }
            val crossingsBefore = countCrossings(out.values.mapNotNull { polylinePoints(it) })
            if (crossingsBefore == 0) continue
            var best: Triple<Int, LinkedHashMap<EdgeId, EdgeRoute>, Map<String, Pair<Point, Point>>>? = null
            for (order in orders) {
                if (order.map { it.id } == currentIds) continue
                val candidate = LinkedHashMap(out)
                val newEnds = HashMap<String, Pair<Point, Point>>()
                order.forEachIndexed { i, e ->
                    val p1 = Point(x = spread(r = r, i = i, n = order.size, wide = true), y = r.origin.y)
                    newEnds[e.id] = p1 to UP
                    val (p0, d0) = start.getValue(e.id)
                    candidate[EdgeId(e.id)] = toRoute(routeEdge(nodes = nodes, e = e, p0 = p0, d0 = d0, p1 = p1, d1 = UP))
                }
                val crossings = countCrossings(candidate.values.mapNotNull { polylinePoints(it) })
                if (crossings < crossingsBefore && (best == null || crossings < best.first)) best = Triple(crossings, candidate, newEnds)
            }
            best?.let {
                out.putAll(it.second)
                end.putAll(it.third)
            }
        }
    }

    private fun <T> permutations(items: List<T>): List<List<T>> =
        if (items.size <= 1) {
            listOf(items)
        } else {
            items.flatMapIndexed { i, x -> permutations(items.filterIndexed { j, _ -> j != i }).map { listOf(x) + it } }
        }

    /** Obstacle-routed path of one forward edge between the given end points (with the short stubs outside the boxes). */
    private fun routeEdge(
        nodes: Map<String, Rect>,
        e: ActEdgeEnds,
        p0: Point,
        d0: Point,
        p1: Point,
        d1: Point,
    ): List<Point> {
        val obstacles = nodes.filterKeys { it != e.source && it != e.target }.values.toList()
        // The router keeps 2 px away from the two connected boxes, so it starts at a short stub outside them.
        val a = Point(x = p0.x + d0.x * STUB, y = p0.y + d0.y * STUB)
        val b = Point(x = p1.x + d1.x * STUB, y = p1.y + d1.y * STUB)
        val mid =
            IbdObstacleRouter.route(
                from = a,
                fromDir = d0,
                to = b,
                toDir = d1,
                obstacles = obstacles,
                endObstacles = listOf(nodes.getValue(e.source), nodes.getValue(e.target)),
            )
        return IbdObstacleRouter.simplifyPath(listOf(p0) + mid + listOf(p1))
    }

    /** (collisions with foreign boxes, bends); lexicographically smaller is better. */
    private fun routeScore(
        pts: List<Point>,
        obstacles: List<Rect>,
    ): Pair<Int, Int> = IbdObstacleRouter.collisions(path = pts, obstacles = obstacles) to maxOf(0, pts.size - 2)

    private fun isBetter(
        a: Pair<Int, Int>,
        b: Pair<Int, Int>,
    ): Boolean = a.first < b.first || (a.first == b.first && a.second < b.second)

    /**
     * Final nodes with two or more incoming forward flows: at most one flow per side enters the circle at its left or
     * right tip (centre height) instead of the top, so the arrowheads do not pile up on a 24 px circle. A side entry is
     * kept only if its route is strictly better (fewer collisions, then fewer bends) than the usual top entry.
     */
    private fun assignFinalSideEntries(
        nodes: Map<String, Rect>,
        kinds: Map<String, ActRouteNodeKind>,
        inBy: Map<String, List<ActEdgeEnds>>,
        start: Map<String, Pair<Point, Point>>,
        cx: (String) -> Float,
    ): Map<String, Pair<Point, Point>> {
        val result = HashMap<String, Pair<Point, Point>>()
        for ((t, list) in inBy) {
            val kind = kinds[t]
            if ((kind != ActRouteNodeKind.FINAL && kind != ActRouteNodeKind.FLOW_FINAL) || list.size < 2) continue
            val r = nodes.getValue(t)
            val cy = r.origin.y + r.size.height / 2f
            val left = r.origin.x
            val right = r.origin.x + r.size.width
            val topOrder = list.sortedWith(compareBy({ cx(it.source) }, { it.id }))
            for (leftSide in listOf(true, false)) {
                val candidates =
                    list.filter { e ->
                        val src = nodes.getValue(e.source)
                        val bottom = src.origin.y + src.size.height
                        val x = cx(e.source)
                        e.id !in result && bottom <= cy && (if (leftSide) x < left - SIDE_SLACK else x > right + SIDE_SLACK)
                    }
                val e =
                    candidates
                        .sortedWith(compareBy({ -(nodes.getValue(it.source).let { s -> s.origin.y + s.size.height }) }, { it.id }))
                        .firstOrNull() ?: continue
                val (p0, d0) = start.getValue(e.id)
                val obstacles = nodes.filterKeys { it != e.source && it != e.target }.values.toList()
                val sidePoint = Point(x = if (leftSide) left else right, y = cy)
                val sideRoute =
                    routeEdge(nodes = nodes, e = e, p0 = p0, d0 = d0, p1 = sidePoint, d1 = if (leftSide) LEFT else RIGHT)
                val topPoint = Point(x = spread(r = r, i = topOrder.indexOf(e), n = topOrder.size, wide = true), y = r.origin.y)
                val topRoute = routeEdge(nodes = nodes, e = e, p0 = p0, d0 = d0, p1 = topPoint, d1 = UP)
                if (isBetter(
                        a = routeScore(pts = sideRoute, obstacles = obstacles),
                        b = routeScore(pts = topRoute, obstacles = obstacles),
                    )
                ) {
                    result[e.id] = sidePoint to (if (leftSide) LEFT else RIGHT)
                }
            }
        }
        return result
    }

    private fun spread(
        r: Rect,
        i: Int,
        n: Int,
        wide: Boolean,
    ): Float {
        if (n <= 1) return r.origin.x + r.size.width / 2f
        return if (wide && r.size.width > 40f) {
            r.origin.x + r.size.width * (i + 1) / (n + 1)
        } else {
            val span = r.size.width - 2 * SIDE_MARGIN
            r.origin.x + SIDE_MARGIN + span * i / (n - 1)
        }
    }

    private fun toRoute(pts: List<Point>): EdgeRoute =
        if (pts.size <= 2) {
            EdgeRoute.Direct(source = pts.first(), target = pts.last())
        } else {
            EdgeRoute.OrthogonalRounded(
                source = pts.first(),
                target = pts.last(),
                waypoints = pts.subList(1, pts.size - 1),
                cornerRadiusPx = CORNER,
            )
        }
}
