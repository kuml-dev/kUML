package dev.kuml.io.svg.uml

import dev.kuml.core.model.KumlElement
import dev.kuml.io.svg.ArrowStyle
import dev.kuml.io.svg.SvgBuilder
import dev.kuml.io.svg.fmt2
import dev.kuml.io.svg.renderInlineArrow
import dev.kuml.layout.EdgeRoute
import dev.kuml.layout.Point
import dev.kuml.layout.Rect
import dev.kuml.layout.Size
import dev.kuml.layout.bridge.port.PortEdgeClamp
import dev.kuml.layout.polylinePoints
import dev.kuml.renderer.theme.core.KumlTheme
import dev.kuml.uml.GeneralizationSets
import dev.kuml.uml.UmlClassifier
import dev.kuml.uml.UmlGeneralization
import dev.kuml.uml.UmlGeneralizationSet
import kotlin.math.abs
import kotlin.math.min
import kotlin.math.sqrt

/**
 * Draws the generalization sets of a class diagram (UML-0001, UML-0002) on top of the already drawn edges.
 *
 * A set with a shared arrowhead whose member routes end in one point gets one triangle there and its label
 * beside the common stem. Every other set (separate arrowheads, or an engine that did not join the ends) is
 * shown by a dashed line across its members, so that it never disappears and is never drawn wrongly. A dashed
 * line is only drawn across at least two member paths (UML-0028); a set drawn per arrow (UML-0030), or a piece of
 * a set with a single path, puts its label at the arrow itself. Every label sits on a path of its own set and not
 * nearer to the paths of another set (UML-0029). Generalizations with an own label outside such sets are labelled
 * at their arrow, too (UML-0030).
 */
internal object UmlGeneralizationSetSvg {
    private const val SAME_POINT_PX = 0.5f
    private const val CROSS_DISTANCE_PX = 32f
    private const val CROSS_MIN_LENGTH_PX = 48f
    private const val CROSS_OVERHANG_PX = 12f
    private const val CHAR_PX = 5.4f
    private const val LINE_PX = 15f
    private const val BASELINE_PX = 11f
    private const val HALO_PX = 2f
    private const val CLEARANCE_PX = 4f
    private const val STEM_GAP_PX = 8f
    private const val MAX_LABELS = 500
    private const val MAX_FORK_SEGMENTS = 256
    private const val SIDE_STEPS = 6
    private const val SIDE_STEP_PX = 24f
    private val ANCHOR_FRACTIONS = listOf(0.5f, 0.35f, 0.65f)

    /** One drawn piece of a set: the members of a set that have the same general classifier. */
    internal class Group(
        val set: UmlGeneralizationSet,
        val labelLines: List<String>,
        /** Route points per member in declaration order, from the arrowhead tip backwards. */
        val paths: List<List<Point>>,
        val memberIds: List<String>,
        val shared: Boolean,
        /** The set is drawn per arrow: no cross line, no shared head, the label at every member arrow. */
        val perArrow: Boolean = false,
        /** Own label per member (parallel to [paths]), `null` where the member has none. */
        val memberLabels: List<String?> = emptyList(),
        val nameLine: String? = null,
        val constraintLine: String? = null,
    )

    /** A generalization outside a per-arrow set that has a label of its own; [path] runs from the arrowhead tip back. */
    internal class StandaloneLabel(
        val text: String,
        val path: List<Point>,
    )

    internal class SetRenderPlan(
        val groups: List<Group>,
        /** Bounding boxes of all drawn edge segments; labels avoid them where they can. */
        val edgeSegments: List<Rect>,
        /** The drawn segments of the member paths of every set, by set ID; a label belongs to the nearest set. */
        val segmentsBySet: Map<String, List<Pair<Point, Point>>> = emptyMap(),
        val standalone: List<StandaloneLabel> = emptyList(),
    )

    /** Members whose own triangle is not drawn, because their shared set draws one for all of them. */
    fun suppressedArrowheads(plan: SetRenderPlan): Set<String> = plan.groups.filter { it.shared }.flatMapTo(mutableSetOf()) { it.memberIds }

    /** @param routes the routes as drawn (canvas padding applied), by edge ID. */
    fun plan(
        sets: List<UmlGeneralizationSet>,
        elements: Map<String, KumlElement>,
        routes: Map<String, EdgeRoute>,
        diagramMergeEdges: Boolean,
    ): SetRenderPlan {
        val generalizations = elements.values.filterIsInstance<UmlGeneralization>().associateBy { it.id }
        val deciding =
            GeneralizationSets.decidingSetByGeneralization(
                sets = sets,
                generalizations = generalizations,
                diagramMergeEdges = diagramMergeEdges,
            )
        val groups = mutableListOf<Group>()
        for (set in sets) {
            val powertype = set.powertypeId?.let { (elements[it] as? UmlClassifier)?.name }
            val lines = GeneralizationSets.labelLines(set = set, powertypeName = powertype)
            val nameLine = GeneralizationSets.nameLine(set = set, powertypeName = powertype)
            val constraintLine = GeneralizationSets.constraintLine(set = set)
            val perArrow = GeneralizationSets.isPerArrow(set)
            val members =
                set.generalizationIds
                    .distinct()
                    .mapNotNull { generalizations[it] }
                    .filter { it.id in routes }
            for ((_, group) in members.groupBy { it.generalId }) {
                val paths = group.map { routes.getValue(it.id).polylinePoints().asReversed() }
                val shared =
                    group.all { deciding[it.id]?.first?.id == set.id && deciding[it.id]?.second == true } &&
                        paths.all { distance(a = it.first(), b = paths[0].first()) <= SAME_POINT_PX }
                groups +=
                    Group(
                        set = set,
                        labelLines = lines,
                        paths = paths,
                        memberIds = group.map { it.id },
                        shared = shared,
                        perArrow = perArrow,
                        memberLabels = group.map(GeneralizationSets::memberLabel),
                        nameLine = nameLine,
                        constraintLine = constraintLine,
                    )
            }
        }
        val segmentsBySet =
            sets.associate { set ->
                set.id to
                    set.generalizationIds
                        .distinct()
                        .mapNotNull { id -> routes[id]?.polylinePoints() }
                        .flatMap { points -> points.zipWithNext() }
            }
        val labelledInPerArrowSets = groups.filter { it.perArrow }.flatMapTo(mutableSetOf()) { it.memberIds }
        val standalone =
            generalizations.values
                .filter { it.id !in labelledInPerArrowSets }
                .mapNotNull { generalization ->
                    val text = GeneralizationSets.memberLabel(generalization) ?: return@mapNotNull null
                    val route = routes[generalization.id] ?: return@mapNotNull null
                    StandaloneLabel(text = text, path = route.polylinePoints().asReversed())
                }
        val segments =
            routes.values.flatMap { route ->
                route.polylinePoints().zipWithNext { a, b ->
                    Rect(origin = Point(x = min(a.x, b.x), y = min(a.y, b.y)), size = Size(width = abs(a.x - b.x), height = abs(a.y - b.y)))
                }
            }
        return SetRenderPlan(groups = groups, edgeSegments = segments, segmentsBySet = segmentsBySet, standalone = standalone)
    }

    fun render(
        plan: SetRenderPlan,
        nodeRects: List<Rect>,
        placedLabelRects: List<Rect>,
        canvas: Rect,
        theme: KumlTheme,
        builder: SvgBuilder,
    ) {
        val obstacles = (nodeRects + placedLabelRects).toMutableList()
        var labels = 0
        val constraintPlaced = mutableSetOf<String>()
        for ((setId, groups) in plan.groups.groupBy { it.set.id }) {
            val belongs = belongsTo(setId = setId, plan = plan)
            builder.tag(name = "g", attrs = mapOf("id" to setId, "class" to "kuml-generalization-set")) {
                for (group in groups) {
                    val stops = if (group.shared || group.perArrow) emptyList() else group.paths.map(::crossStop)
                    val crossLine = !group.shared && !group.perArrow && hasCrossLine(stops)
                    if (group.shared || crossLine) {
                        val candidates =
                            if (group.shared) {
                                drawSharedHead(group = group, theme = theme, builder = this)
                            } else {
                                drawCrossLine(group = group, stops = stops, builder = this)
                            }
                        if (group.labelLines.isEmpty() || labels >= MAX_LABELS) continue
                        labels++
                        val rect =
                            choose(
                                candidates = candidates(sizeOf(group.labelLines)),
                                obstacles = obstacles,
                                avoid = plan.edgeSegments,
                                canvas = canvas,
                                belongs = belongs,
                                nodes = nodeRects,
                            )
                        obstacles += rect
                        drawLabel(lines = group.labelLines, rect = rect, theme = theme, builder = this)
                    } else {
                        // Per arrow, or too few paths for a cross line: the label sits on the arrow itself.
                        for ((index, lines) in arrowLabels(group = group, constraintPlaced = constraintPlaced)) {
                            if (lines.isEmpty() || labels >= MAX_LABELS) continue
                            labels++
                            val rect =
                                choose(
                                    candidates = pathCandidates(path = group.paths[index], size = sizeOf(lines)),
                                    obstacles = obstacles,
                                    avoid = plan.edgeSegments,
                                    canvas = canvas,
                                    belongs = belongs,
                                    nodes = nodeRects,
                                )
                            obstacles += rect
                            drawLabel(lines = lines, rect = rect, theme = theme, builder = this)
                        }
                    }
                }
            }
        }
        if (plan.standalone.isNotEmpty() && labels < MAX_LABELS) {
            builder.tag(name = "g", attrs = mapOf("class" to "kuml-generalization-labels")) {
                for (standalone in plan.standalone) {
                    if (labels >= MAX_LABELS) break
                    labels++
                    val lines = listOf(standalone.text)
                    val rect =
                        choose(
                            candidates = pathCandidates(path = standalone.path, size = sizeOf(lines)),
                            obstacles = obstacles,
                            avoid = plan.edgeSegments,
                            canvas = canvas,
                            belongs = null,
                            nodes = nodeRects,
                        )
                    obstacles += rect
                    drawLabel(lines = lines, rect = rect, theme = theme, builder = this)
                }
            }
        }
    }

    /** `true` when [stops] describe a line across at least two different points. */
    private fun hasCrossLine(stops: List<Pair<Point, Point>>): Boolean =
        stops.size >= 2 && stops.any { distance(a = it.first, b = stops[0].first) > SAME_POINT_PX }

    /**
     * The label of every member arrow of [group] that gets one, by member index. A set drawn per arrow shows the own
     * label of a member or else its name; the constraints go once per set, under the label of its first member.
     * Any other group has one label at its first arrow.
     */
    private fun arrowLabels(
        group: Group,
        constraintPlaced: MutableSet<String>,
    ): List<Pair<Int, List<String>>> {
        if (!group.perArrow) return if (group.paths.isEmpty()) emptyList() else listOf(0 to group.labelLines)
        return group.paths.indices.map { index ->
            val first = group.memberLabels.getOrNull(index) ?: group.nameLine
            val constraint = group.constraintLine?.takeIf { constraintPlaced.add(group.set.id) }
            index to listOfNotNull(first, constraint)
        }
    }

    /**
     * Whether a label rectangle may stand for the set [setId]: it is not nearer to the paths of another set than to
     * the paths of its own. `null` when the diagram has only one set, so that nothing can be mistaken.
     */
    private fun belongsTo(
        setId: String,
        plan: SetRenderPlan,
    ): ((Rect) -> Boolean)? {
        if (plan.segmentsBySet.size < 2) return null
        val own = plan.segmentsBySet[setId].orEmpty()
        val others =
            plan.segmentsBySet
                .filterKeys { it != setId }
                .values
                .flatten()
        if (own.isEmpty() || others.isEmpty()) return null
        return { rect ->
            val centre = Point(x = rect.origin.x + rect.size.width / 2f, y = rect.origin.y + rect.size.height / 2f)
            nearest(point = centre, segments = own) <= nearest(point = centre, segments = others)
        }
    }

    private fun nearest(
        point: Point,
        segments: List<Pair<Point, Point>>,
    ): Float = segments.minOfOrNull { distanceToSegment(point = point, a = it.first, b = it.second) } ?: Float.MAX_VALUE

    private fun distanceToSegment(
        point: Point,
        a: Point,
        b: Point,
    ): Float {
        val dx = b.x - a.x
        val dy = b.y - a.y
        val lengthSquared = dx * dx + dy * dy
        if (lengthSquared <= 0f) return distance(a = point, b = a)
        val t = (((point.x - a.x) * dx + (point.y - a.y) * dy) / lengthSquared).coerceIn(0f, 1f)
        return distance(a = point, b = Point(x = a.x + dx * t, y = a.y + dy * t))
    }

    /**
     * Label spots beside [path] (tip first): at the middle, then at 35 % and 65 % of its length, each on the right
     * or below the path first and on the other side second.
     */
    private fun pathCandidates(
        path: List<Point>,
        size: Size,
    ): List<Rect> =
        ANCHOR_FRACTIONS.flatMap { fraction ->
            val (point, direction) = pointAlong(path = path, fraction = fraction)
            var normal = Point(x = -direction.y, y = direction.x)
            if (normal.x < 0f || (normal.x == 0f && normal.y < 0f)) normal = Point(x = -normal.x, y = -normal.y)
            listOf(normal, Point(x = -normal.x, y = -normal.y)).map { n ->
                val reach = CLEARANCE_PX + abs(n.x) * size.width / 2f + abs(n.y) * size.height / 2f
                val centre = Point(x = point.x + n.x * reach, y = point.y + n.y * reach)
                Rect(origin = Point(x = centre.x - size.width / 2f, y = centre.y - size.height / 2f), size = size)
            }
        }

    /** The point at [fraction] of the length of [path] and the direction of the path there; never throws. */
    private fun pointAlong(
        path: List<Point>,
        fraction: Float,
    ): Pair<Point, Point> {
        val fallback = Point(x = 0f, y = 1f)
        val first = path.firstOrNull() ?: return Point(x = 0f, y = 0f) to fallback
        val total = path.zipWithNext { a, b -> distance(a = a, b = b) }.sum()
        if (total <= 0f) return first to fallback
        var remaining = total * fraction
        for ((a, b) in path.zipWithNext()) {
            val length = distance(a = a, b = b)
            if (length > 0f && remaining <= length) {
                val direction = Point(x = (b.x - a.x) / length, y = (b.y - a.y) / length)
                return Point(x = a.x + direction.x * remaining, y = a.y + direction.y * remaining) to direction
            }
            remaining -= length
        }
        return first to fallback
    }

    /** Draws the common triangle (after all member lines, so that none runs through it); returns the label spots. */
    private fun drawSharedHead(
        group: Group,
        theme: KumlTheme,
        builder: SvgBuilder,
    ): (Size) -> List<Rect> {
        val first = group.paths.first()
        val tip = first[0]
        val before = first.firstOrNull { distance(a = it, b = tip) > SAME_POINT_PX } ?: return { listOf(Rect(origin = tip, size = it)) }
        renderInlineArrow(from = before, tip = tip, style = ArrowStyle.TRIANGLE, theme = theme, builder = builder)
        val fork = forkPoint(paths = group.paths)
        val length = distance(a = before, b = tip)
        val back = Point(x = (before.x - tip.x) / length, y = (before.y - tip.y) / length)
        val base = Point(x = tip.x + back.x * PortEdgeClamp.ARROW_LEN_PX, y = tip.y + back.y * PortEdgeClamp.ARROW_LEN_PX)
        val vertical = abs(back.y) >= abs(back.x)
        return { size ->
            val w = size.width
            val h = size.height
            if (vertical) {
                val middle = (base.y + fork.y) / 2f - h / 2f
                val beyond = if (back.y >= 0f) fork.y + CLEARANCE_PX else fork.y - CLEARANCE_PX - h
                listOf(
                    Point(x = tip.x + STEM_GAP_PX, y = middle),
                    Point(x = tip.x - STEM_GAP_PX - w, y = middle),
                    // Between tip and fork, pushed away from the fork bar when the middle does not fit.
                    Point(x = tip.x + STEM_GAP_PX, y = if (back.y >= 0f) fork.y - CLEARANCE_PX - h else fork.y + CLEARANCE_PX),
                    Point(x = tip.x - STEM_GAP_PX - w, y = if (back.y >= 0f) fork.y - CLEARANCE_PX - h else fork.y + CLEARANCE_PX),
                    Point(x = tip.x + STEM_GAP_PX, y = beyond),
                    Point(x = tip.x - STEM_GAP_PX - w, y = beyond),
                )
            } else {
                val middle = (base.x + fork.x) / 2f - w / 2f
                val beyond = if (back.x >= 0f) fork.x + CLEARANCE_PX else fork.x - CLEARANCE_PX - w
                listOf(
                    Point(x = middle, y = tip.y + STEM_GAP_PX),
                    Point(x = middle, y = tip.y - STEM_GAP_PX - h),
                    Point(x = beyond, y = tip.y + STEM_GAP_PX),
                    Point(x = beyond, y = tip.y - STEM_GAP_PX - h),
                )
            }.map { Rect(origin = it, size = size) }
        }
    }

    /** The last point all [paths] (tip first) have in common. */
    private fun forkPoint(paths: List<List<Point>>): Point {
        var current = paths.first().first()
        val index = IntArray(paths.size) { 1 }
        repeat(MAX_FORK_SEGMENTS) {
            val steps =
                paths.mapIndexed { i, path ->
                    while (index[i] < path.size && distance(a = path[index[i]], b = current) <= SAME_POINT_PX) index[i]++
                    path.getOrNull(index[i]) ?: return current
                }
            val shortest = steps.minOf { distance(a = current, b = it) }
            val points =
                steps.map {
                    val length = distance(a = current, b = it)
                    Point(x = current.x + (it.x - current.x) / length * shortest, y = current.y + (it.y - current.y) / length * shortest)
                }
            if (points.any { distance(a = it, b = points[0]) > SAME_POINT_PX }) return current
            current = points[0]
        }
        return current
    }

    /** The dashed line across the members of [group] at [stops] (at least two different points); returns the label spots. */
    private fun drawCrossLine(
        group: Group,
        stops: List<Pair<Point, Point>>,
        builder: SvgBuilder,
    ): (Size) -> List<Rect> {
        // Direction of the line: perpendicular to the way most members enter the general classifier.
        val horizontal = stops.count { abs(it.second.y) >= abs(it.second.x) } * 2 >= stops.size
        val points = stops.map { it.first }.sortedBy { if (horizontal) it.x else it.y }
        val line: List<Point> =
            listOf(extend(from = points[1], end = points[0])) + points +
                extend(from = points[points.size - 2], end = points[points.size - 1])
        builder.tag(
            name = "polyline",
            attrs =
                mapOf(
                    "points" to line.joinToString(" ") { "${fmt2(it.x)},${fmt2(it.y)}" },
                    "class" to "kuml-edge",
                    "stroke-dasharray" to "6 4",
                ),
        )
        val low = line.first()
        val high = line.last()
        return { size ->
            if (horizontal) {
                listOf(
                    Point(x = high.x + CLEARANCE_PX, y = high.y - size.height / 2f),
                    Point(x = low.x - CLEARANCE_PX - size.width, y = low.y - size.height / 2f),
                    Point(x = high.x + CLEARANCE_PX, y = high.y - size.height + LINE_PX / 2f),
                    Point(x = low.x - CLEARANCE_PX - size.width, y = low.y - size.height + LINE_PX / 2f),
                    Point(x = high.x + CLEARANCE_PX, y = high.y - LINE_PX / 2f),
                    Point(x = low.x - CLEARANCE_PX - size.width, y = low.y - LINE_PX / 2f),
                )
            } else {
                val below = high.y + CLEARANCE_PX
                val above = low.y - CLEARANCE_PX - size.height
                // Centred first; then stepped sideways, for a line next to a box or between other edges.
                val centred = listOf(Point(x = high.x - size.width / 2f, y = below), Point(x = low.x - size.width / 2f, y = above))
                centred +
                    (0 until SIDE_STEPS).flatMap { step ->
                        val shift = CLEARANCE_PX + step * SIDE_STEP_PX
                        listOf(
                            Point(x = high.x + shift, y = below),
                            Point(x = high.x - shift - size.width, y = below),
                            Point(x = low.x + shift, y = above),
                            Point(x = low.x - shift - size.width, y = above),
                        )
                    }
            }.map { Rect(origin = it, size = size) }
        }
    }

    /** The point where the cross line meets a member path (tip first), with the path direction there. */
    private fun crossStop(path: List<Point>): Pair<Point, Point> {
        val total = path.zipWithNext { a, b -> distance(a = a, b = b) }.sum()
        var remaining = if (total < CROSS_MIN_LENGTH_PX) total / 2f else CROSS_DISTANCE_PX
        for ((a, b) in path.zipWithNext()) {
            val length = distance(a = a, b = b)
            if (length > 0f && remaining <= length) {
                val direction = Point(x = (b.x - a.x) / length, y = (b.y - a.y) / length)
                return Point(x = a.x + direction.x * remaining, y = a.y + direction.y * remaining) to direction
            }
            remaining -= length
        }
        return path.first() to Point(x = 0f, y = 1f)
    }

    private fun extend(
        from: Point,
        end: Point,
    ): Point {
        val length = distance(a = from, b = end)
        if (length <= 0f) return end
        return Point(
            x = end.x + (end.x - from.x) / length * CROSS_OVERHANG_PX,
            y = end.y + (end.y - from.y) / length * CROSS_OVERHANG_PX,
        )
    }

    private fun sizeOf(lines: List<String>): Size = Size(width = lines.maxOf { it.length } * CHAR_PX, height = lines.size * LINE_PX)

    /**
     * The first candidate that is inside the canvas and clear of every obstacle and edge segment; else the first
     * one that is at least clear of the obstacles; else the first one, clamped. With [belongs] only candidates that
     * belong to the set count first; the others are used only when no own spot is left.
     */
    private fun choose(
        candidates: List<Rect>,
        obstacles: List<Rect>,
        avoid: List<Rect>,
        canvas: Rect,
        belongs: ((Rect) -> Boolean)?,
        nodes: List<Rect>,
    ): Rect {
        val free =
            candidates.filter { candidate ->
                inside(rect = candidate, canvas = canvas) && obstacles.none { overlaps(a = candidate, b = it) }
            }
        val own = if (belongs == null) free else free.filter(belongs)
        own.firstOrNull { candidate -> avoid.none { overlaps(a = candidate, b = it) } }?.let { return it }
        own.firstOrNull()?.let { return it }
        if (belongs != null) {
            // No free spot of its own: stay on the own path, even if the spot touches other labels, but not a box.
            candidates
                .firstOrNull { inside(rect = it, canvas = canvas) && belongs(it) && nodes.none { node -> overlaps(a = it, b = node) } }
                ?.let { return it }
        }
        return free.firstOrNull { candidate -> avoid.none { overlaps(a = candidate, b = it) } }
            ?: free.firstOrNull()
            ?: clamp(rect = candidates.first(), canvas = canvas)
    }

    private fun inside(
        rect: Rect,
        canvas: Rect,
    ): Boolean =
        rect.origin.x - HALO_PX >= canvas.origin.x &&
            rect.origin.y - HALO_PX >= canvas.origin.y &&
            rect.origin.x + rect.size.width + HALO_PX <= canvas.origin.x + canvas.size.width &&
            rect.origin.y + rect.size.height + HALO_PX <= canvas.origin.y + canvas.size.height

    private fun clamp(
        rect: Rect,
        canvas: Rect,
    ): Rect {
        val maxX = canvas.origin.x + canvas.size.width - rect.size.width - HALO_PX
        val maxY = canvas.origin.y + canvas.size.height - rect.size.height - HALO_PX
        return rect.copy(
            origin =
                Point(
                    x =
                        rect.origin.x
                            .coerceAtMost(maxX)
                            .coerceAtLeast(canvas.origin.x + HALO_PX),
                    y =
                        rect.origin.y
                            .coerceAtMost(maxY)
                            .coerceAtLeast(canvas.origin.y + HALO_PX),
                ),
        )
    }

    private fun overlaps(
        a: Rect,
        b: Rect,
    ): Boolean =
        a.origin.x - CLEARANCE_PX < b.origin.x + b.size.width &&
            b.origin.x < a.origin.x + a.size.width + CLEARANCE_PX &&
            a.origin.y - CLEARANCE_PX < b.origin.y + b.size.height &&
            b.origin.y < a.origin.y + a.size.height + CLEARANCE_PX

    private fun drawLabel(
        lines: List<String>,
        rect: Rect,
        theme: KumlTheme,
        builder: SvgBuilder,
    ) {
        builder.tag(
            name = "rect",
            attrs =
                mapOf(
                    "class" to "kuml-generalization-set-label",
                    "x" to fmt2(rect.origin.x - HALO_PX),
                    "y" to fmt2(rect.origin.y - HALO_PX),
                    "width" to fmt2(rect.size.width + 2 * HALO_PX),
                    "height" to fmt2(rect.size.height + 2 * HALO_PX),
                    "style" to "fill:${theme.colors.background.toHex()};stroke:none;",
                ),
        )
        lines.forEachIndexed { i, line ->
            builder.tag(
                name = "text",
                attrs =
                    mapOf(
                        "class" to "kuml-edge-label",
                        "x" to fmt2(rect.origin.x + rect.size.width / 2f),
                        "y" to fmt2(rect.origin.y + BASELINE_PX + i * LINE_PX),
                        "text-anchor" to "middle",
                    ),
            ) { text(line) }
        }
    }

    private fun distance(
        a: Point,
        b: Point,
    ): Float {
        val dx = a.x - b.x
        val dy = a.y - b.y
        return sqrt(dx * dx + dy * dy)
    }
}
