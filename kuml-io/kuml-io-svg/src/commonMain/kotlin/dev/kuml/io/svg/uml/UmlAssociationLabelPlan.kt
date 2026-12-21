package dev.kuml.io.svg.uml

import dev.kuml.core.model.KumlElement
import dev.kuml.io.svg.arrowDirection
import dev.kuml.io.svg.ownedDotCenter
import dev.kuml.io.svg.sourceArrowDirection
import dev.kuml.layout.EdgeRoute
import dev.kuml.layout.Point
import dev.kuml.layout.Rect
import dev.kuml.layout.Size
import dev.kuml.layout.bridge.label.LabelEnd
import dev.kuml.layout.bridge.label.LabelPlacer
import dev.kuml.layout.bridge.label.LabelRequest
import dev.kuml.layout.bridge.label.LabelRole
import dev.kuml.layout.bridge.label.PlacedLabel
import dev.kuml.layout.bridge.note.ObstacleIndex
import dev.kuml.layout.bridge.note.ObstacleKind
import dev.kuml.renderer.theme.core.KumlTheme
import dev.kuml.uml.AggregationKind
import dev.kuml.uml.UmlAssociation
import dev.kuml.uml.UmlAssociationClass
import dev.kuml.uml.UmlAssociationEnd
import dev.kuml.uml.UmlCommunicationPath
import dev.kuml.uml.UmlConnector
import dev.kuml.uml.UmlDependency
import dev.kuml.uml.UmlExtend
import dev.kuml.uml.UmlGeneralization
import dev.kuml.uml.UmlInclude
import dev.kuml.uml.UmlInterfaceRealization
import dev.kuml.uml.labelLines
import dev.kuml.uml.multiplicityLabel

/** Keys of the labels one association edge carries in a label plan. */
public object UmlLabelKeys {
    public const val CENTER: String = "center"
    public const val SOURCE_MULT: String = "srcMult"
    public const val SOURCE_ROLE: String = "srcRole"
    public const val TARGET_MULT: String = "tgtMult"
    public const val TARGET_ROLE: String = "tgtRole"
}

/**
 * Plans the labels of UML associations (name / stereotype in the middle, multiplicity and role at both ends) with the
 * shared [LabelPlacer] (PAL wave 2B-b): one cost-based placement instead of fixed offsets, so labels keep clear of
 * nodes, other labels and foreign edges. Sizes are estimated (font independent), as for notes.
 */
public object UmlAssociationLabelPlan {
    private const val CENTER_CHAR_PX = 6.6f
    private const val CENTER_LINE_PX = 15f
    private const val CENTER_PAD_PX = 8f
    private const val GUARD_WRAP_PX = 160f
    private const val GUARD_OVERFLOW_PX = 20f
    private const val SMALL_CHAR_PX = 6f
    private const val SMALL_H_PX = 13f
    private const val SMALL_PAD_PX = 6f

    // Exactly the dot: label boxes carry their own padding; a larger obstacle pushes self-loop labels into each other.
    private const val DOT_OBSTACLE_PX = 6f

    /**
     * The plan for a UML [diagram] laid out as [layout] (no canvas padding); the same code path the SVG renderer uses.
     */
    public fun planFor(
        diagram: dev.kuml.core.model.KumlDiagram,
        layout: dev.kuml.layout.LayoutResult,
        theme: KumlTheme,
    ): Map<String, Map<String, PlacedLabel>> =
        planFor(
            layout = layout,
            elements =
                dev.kuml.io.svg.KumlSvgRenderer
                    .buildKumlElementIndex(diagram.elements),
            theme = theme,
            padding = 0f,
        )

    /** Plan for the edges of [layout] as drawn with canvas [padding]; keys of the result are edge ids. */
    internal fun planFor(
        layout: dev.kuml.layout.LayoutResult,
        elements: Map<String, KumlElement>,
        theme: KumlTheme,
        padding: Float,
        selfLoopPlan: Map<String, dev.kuml.layout.bridge.SelfLoopPlacement> =
            dev.kuml.layout.bridge.SelfLoopRouter
                .planAll(layout = layout, elementLookup = { id -> elements[id] }),
    ): Map<String, Map<String, PlacedLabel>> {
        val nodeLookup: (String) -> dev.kuml.layout.NodeLayout? = { id -> layout.nodes[dev.kuml.layout.NodeId(id)] }
        val drawn = LinkedHashMap<String, EdgeRoute>()
        for ((edgeId, route) in layout.edges) {
            val el = elements[edgeId.value] ?: continue
            drawn[edgeId.value] =
                dev.kuml.io.svg.KumlSvgRenderer.shiftRoute(
                    route =
                        dev.kuml.layout.bridge.SelfLoopRouter
                            .adjust(
                                element = el,
                                originalRoute = route,
                                nodeLookup = nodeLookup,
                                plan = selfLoopPlan,
                                edgeId = edgeId.value,
                            ),
                    dx = padding,
                )
        }
        val drawnNodes =
            layout.nodes.entries.associate { (id, nl) ->
                id.value to
                    nl.bounds.copy(origin = nl.bounds.origin.copy(x = nl.bounds.origin.x + padding, y = nl.bounds.origin.y + padding))
            }
        // Nacharbeit 132: the pocket between the legs of a loop above or below a class is not a label position.
        val pockets =
            selfLoopPlan.values
                .mapNotNull {
                    dev.kuml.layout.bridge.SelfLoopRouter
                        .verticalInterior(it)
                }.map {
                    it.copy(origin = Point(x = it.origin.x + padding, y = it.origin.y + padding))
                }
        val verticalLoops =
            selfLoopPlan
                .filterValues {
                    dev.kuml.layout.bridge.SelfLoopRouter
                        .verticalInterior(it) != null
                }.keys
        // UML-0003: labels keep clear of the template parameter boxes.
        val templateBoxes =
            drawnNodes.mapNotNull { (id, bounds) ->
                val params = (elements[id] as? dev.kuml.uml.UmlTemplateable)?.templateParameters.orEmpty()
                if (params.isEmpty()) return@mapNotNull null
                val box =
                    dev.kuml.layout.bridge.UmlTemplateGeometry
                        .boxSize(params)
                val out = dev.kuml.layout.bridge.UmlTemplateGeometry.TEMPLATE_OUT
                Rect(origin = Point(x = bounds.origin.x + bounds.size.width + out - box.width, y = bounds.origin.y - out), size = box)
            }
        return compute(
            routes = drawn,
            nodes = drawnNodes,
            elements = elements,
            theme = theme,
            fixedObstacles = pockets + templateBoxes,
            verticalLoops = verticalLoops,
        )
    }

    /**
     * @param routes the edges as drawn (padding already applied), by edge id
     * @param nodes node rectangles as drawn, by node id
     * @param elements the diagram's elements by id
     * @return placed labels per edge id (only edges with at least one label)
     */
    internal fun compute(
        routes: Map<String, EdgeRoute>,
        nodes: Map<String, Rect>,
        elements: Map<String, KumlElement>,
        theme: KumlTheme,
        fixedObstacles: List<Rect> = emptyList(),
        verticalLoops: Set<String> = emptySet(),
    ): Map<String, Map<String, PlacedLabel>> {
        // UML-0051: the labels are placed on the route as the renderer draws it, shortened by the qualifier boxes
        // (same helper as the renderer), and keep clear of those boxes.
        val qualifierBoxes = mutableListOf<Pair<String, Rect>>()
        val routes =
            routes.mapValues { (edgeId, route) ->
                val ends = qualifierEndsOf(elements[edgeId])
                if (ends.none { it.qualifiers.isNotEmpty() }) {
                    route
                } else {
                    val applied =
                        dev.kuml.layout.bridge.UmlQualifierGeometry
                            .apply(route = route, ends = ends)
                    applied.boxes.forEachIndexed { i, box -> qualifierBoxes += "qualifier#$edgeId#$i" to box.rect }
                    applied.route
                }
            }
        val polylines = routes.entries.sortedBy { it.key }.associate { it.key to polylineOf(it.value) }

        val (blockedGuards, settledGuards) = activityGuardSpots(routes = routes, nodes = nodes, elements = elements)

        fun newIndex(): ObstacleIndex {
            val index = ObstacleIndex()
            for ((owner, rect) in qualifierBoxes) index.addRect(kind = ObstacleKind.ROLE, r = rect, ownerId = owner)
            for ((id, r) in nodes.entries.sortedBy { it.key }) index.addRect(kind = ObstacleKind.NODE, r = r, ownerId = id)
            for ((i, rect) in fixedObstacles.withIndex()) index.addRect(kind = ObstacleKind.ROLE, r = rect, ownerId = "fixed#$i")
            // A guard that stays at its usual spot is in the way of the guards that have to move.
            for ((id, rect) in settledGuards) index.addRect(kind = ObstacleKind.ROLE, r = rect, ownerId = "guard#$id")
            for ((id, pts) in polylines) index.addPolyline(kind = ObstacleKind.EDGE, pts = pts, ownerId = id)
            addOwnedDotObstacles(index = index, routes = routes, elements = elements)
            return index
        }

        val activityGuards = LinkedHashMap<String, String>()
        val requests = ArrayList<LabelRequest>()
        for ((edgeId, pts) in polylines) {
            if (pts.size < 2) continue
            val lines: List<String>
            var ends: List<UmlAssociationEnd> = emptyList()
            when (val el = elements[edgeId]) {
                is UmlAssociation -> {
                    lines = listOfNotNull(StereotypeHelper.headerLabel(element = el, theme = theme.stereotypes), el.name)
                    ends = el.ends
                }
                is UmlAssociationClass -> {
                    lines = listOfNotNull(StereotypeHelper.headerLabel(element = el, theme = theme.stereotypes), el.name)
                    ends = el.ends
                }
                is UmlDependency -> lines = listOfNotNull(StereotypeHelper.headerLabel(element = el, theme = theme.stereotypes), el.name)
                is UmlConnector -> lines = listOfNotNull(StereotypeHelper.headerLabel(element = el, theme = theme.stereotypes), el.name)
                is UmlCommunicationPath ->
                    lines =
                        listOfNotNull(StereotypeHelper.headerLabel(element = el, theme = theme.stereotypes), el.name)
                is UmlGeneralization -> lines = listOfNotNull(StereotypeHelper.headerLabel(element = el, theme = theme.stereotypes))
                is UmlInterfaceRealization -> lines = listOfNotNull(StereotypeHelper.headerLabel(element = el, theme = theme.stereotypes))
                is dev.kuml.uml.UmlRealization ->
                    lines =
                        listOfNotNull(StereotypeHelper.headerLabel(element = el, theme = theme.stereotypes))
                is UmlInclude -> lines = listOf("«include»")
                is UmlExtend -> lines = listOf("«extend»")
                is dev.kuml.uml.UmlTemplateBinding -> lines = el.labelLines()
                is dev.kuml.uml.UmlSubstitution ->
                    lines = listOfNotNull(StereotypeHelper.headerLabel(element = el, theme = theme.stereotypes), "«substitute»")
                is dev.kuml.uml.UmlManifestation ->
                    lines = listOfNotNull(StereotypeHelper.headerLabel(element = el, theme = theme.stereotypes), manifestationLabel(el))
                is dev.kuml.uml.UmlDeploymentSpecLink ->
                    lines =
                        listOfNotNull(
                            StereotypeHelper.headerLabel(element = el, theme = theme.stereotypes),
                            dev.kuml.uml.UmlDeploymentSpecification.KEYWORD,
                        )
                is dev.kuml.uml.UmlActivityEdge -> {
                    // Wave 78: only a guard whose usual spot is blocked is planned; every other one is drawn as before.
                    val text = dev.kuml.uml.activityEdgeLabel(guard = el.guard, weight = el.weight)
                    if (text != null && edgeId in blockedGuards) activityGuards[edgeId] = text
                    continue
                }
                else -> continue
            }
            if (lines.isNotEmpty()) {
                requests +=
                    LabelRequest(
                        id = "$edgeId#${UmlLabelKeys.CENTER}",
                        role = LabelRole.EDGE_CENTER,
                        ownerId = edgeId,
                        size =
                            Size(
                                width = lines.maxOf { it.length } * CENTER_CHAR_PX + CENTER_PAD_PX,
                                height = lines.size * CENTER_LINE_PX,
                            ),
                        polyline = pts,
                    )
            }
            if (ends.size >= 2) {
                // Nacharbeit 132: a loop above or below its class: end labels outside the legs (source left, target right).
                val vertical = edgeId in verticalLoops
                requests +=
                    endRequests(edgeId = edgeId, end = ends[0], side = LabelEnd.SOURCE, pts = pts, outsideX = if (vertical) -1 else null)
                requests +=
                    endRequests(edgeId = edgeId, end = ends[1], side = LabelEnd.TARGET, pts = pts, outsideX = if (vertical) 1 else null)
            }
        }
        val guardRequests =
            activityGuards.map { (edgeId, text) ->
                guardRequest(edgeId = edgeId, lines = listOf(text), pts = polylines.getValue(edgeId))
            }
        if (requests.isEmpty() && guardRequests.isEmpty()) return emptyMap()
        var placed = LabelPlacer.place(requests = requests + guardRequests, index = newIndex())
        // A wide guard that stays unclean, or that reaches out of the drawing, is wrapped (never shortened); adopted only
        // if the wrapped text is clean and stays inside the drawing.
        val xs = nodes.values.flatMap { listOf(it.origin.x, it.origin.x + it.size.width) } + polylines.values.flatten().map { it.x }
        val ys = nodes.values.flatMap { listOf(it.origin.y, it.origin.y + it.size.height) } + polylines.values.flatten().map { it.y }
        val drawing =
            if (xs.isEmpty()) {
                null
            } else {
                Rect(
                    origin = Point(x = xs.min() - GUARD_OVERFLOW_PX, y = ys.min() - GUARD_OVERFLOW_PX),
                    size = Size(width = xs.max() - xs.min() + 2 * GUARD_OVERFLOW_PX, height = ys.max() - ys.min() + 2 * GUARD_OVERFLOW_PX),
                )
            }

        fun inside(rect: Rect) =
            drawing == null ||
                (
                    rect.origin.x >= drawing.origin.x &&
                        rect.origin.y >= drawing.origin.y &&
                        rect.origin.x + rect.size.width <= drawing.origin.x + drawing.size.width &&
                        rect.origin.y + rect.size.height <= drawing.origin.y + drawing.size.height
                )
        val wideUnclean =
            activityGuards.filter { (edgeId, text) ->
                val p = placed["$edgeId#${UmlLabelKeys.CENTER}"]
                text.length * CENTER_CHAR_PX > GUARD_WRAP_PX && p != null && (!p.clean || p.onLine || !inside(p.rect))
            }
        if (wideUnclean.isNotEmpty() && drawing != null) {
            val outside = outsideOf(drawing)
            val wrapped =
                guardRequests.map { req ->
                    val edgeId = req.ownerId
                    val text = wideUnclean[edgeId] ?: return@map req
                    guardRequest(edgeId = edgeId, lines = wrapGuard(text), pts = polylines.getValue(edgeId)).copy(avoid = outside)
                }
            val second = LabelPlacer.place(requests = requests + wrapped, index = newIndex())
            val wrappedClean =
                wideUnclean.keys.all { second["$it#${UmlLabelKeys.CENTER}"]?.let { p -> p.clean && !p.onLine && inside(p.rect) } == true }
            if (wrappedClean && second.values.count { !it.clean } <= placed.values.count { !it.clean }) placed = second
        }
        // An on-line guard spot is no improvement over the usual position: drop it and draw as before.
        placed = placed.filter { (id, label) -> !(label.onLine && id.substringBefore('#') in activityGuards) }
        val byEdge = LinkedHashMap<String, MutableMap<String, PlacedLabel>>()
        for ((id, label) in placed) {
            val (edgeId, key) = id.split('#', limit = 2).let { it[0] to it[1] }
            byEdge.getOrPut(edgeId) { LinkedHashMap() }[key] = label
        }
        return byEdge
    }

    /** Lines of a guard text wrapped at [GUARD_WRAP_PX]; the renderer calls the same function. */
    internal fun wrapGuard(text: String): List<String> =
        dev.kuml.layout.bridge.ActTextWrap
            .wrap(text = text, maxWidthPx = GUARD_WRAP_PX, maxLines = 4, charPx = CENTER_CHAR_PX)
            .lines

    /** Four large rectangles around [drawing]: everything outside of it. */
    private fun outsideOf(drawing: Rect): List<Rect> {
        val big = 100_000f
        val x0 = drawing.origin.x
        val y0 = drawing.origin.y
        val x1 = x0 + drawing.size.width
        val y1 = y0 + drawing.size.height
        return listOf(
            Rect(origin = Point(x = x0 - big, y = y0 - big), size = Size(width = big, height = 2 * big)),
            Rect(origin = Point(x = x1, y = y0 - big), size = Size(width = big, height = 2 * big)),
            Rect(origin = Point(x = x0, y = y0 - big), size = Size(width = x1 - x0, height = big)),
            Rect(origin = Point(x = x0, y = y1), size = Size(width = x1 - x0, height = big)),
        )
    }

    private fun guardRequest(
        edgeId: String,
        lines: List<String>,
        pts: List<Point>,
    ) = LabelRequest(
        id = "$edgeId#${UmlLabelKeys.CENTER}",
        role = LabelRole.EDGE_CENTER,
        ownerId = edgeId,
        size = Size(width = lines.maxOf { it.length } * CENTER_CHAR_PX + CENTER_PAD_PX, height = lines.size * CENTER_LINE_PX),
        polyline = pts,
    )

    /**
     * The usual guard spots that are free, by edge id, and the ids of the edges whose guard text, drawn at its usual spot (centred on the route's label point, baseline
     * 4 px above it), would touch a node, a foreign edge (1 px tolerance) or the usual spot of another guard.
     */
    private fun activityGuardSpots(
        routes: Map<String, EdgeRoute>,
        nodes: Map<String, Rect>,
        elements: Map<String, KumlElement>,
    ): Pair<Set<String>, Map<String, Rect>> {
        val usual = LinkedHashMap<String, Rect>()
        for ((edgeId, route) in routes.entries.sortedBy { it.key }) {
            val el = elements[edgeId] as? dev.kuml.uml.UmlActivityEdge ?: continue
            val text = dev.kuml.uml.activityEdgeLabel(guard = el.guard, weight = el.weight) ?: continue
            val (mx, baseline) = routeLabelMid(route)
            val w = text.length * CENTER_CHAR_PX + CENTER_PAD_PX
            usual[edgeId] = Rect(origin = Point(x = mx - w / 2f, y = baseline - 11f), size = Size(width = w, height = CENTER_LINE_PX))
        }
        val blocked = LinkedHashSet<String>()
        val ids = usual.keys.toList()
        for ((edgeId, box) in usual) {
            val core =
                Rect(
                    origin = Point(x = box.origin.x + 1f, y = box.origin.y + 1f),
                    size =
                        Size(
                            width = box.size.width - 2f,
                            height =
                                box.size.height - 2f,
                        ),
                )
            val hitsNode = nodes.values.any { overlaps(a = core, b = it) }
            val own = polylineOf(routes.getValue(edgeId))
            // An edge that runs on the very same line as this one is no foreign edge for its label.
            val hitsEdge =
                routes.entries.any { (otherId, route) ->
                    val pts = polylineOf(route)
                    otherId != edgeId &&
                        !pts.all { onPolyline(p = it, line = own) } &&
                        pts.zipWithNext().any { (a, b) -> segmentHitsRect(a = a, b = b, r = core) }
                }
            // Guards of edges that run on one and the same line stay where they are: no position beside the line separates them.
            val hitsLabel =
                ids.any {
                    it != edgeId &&
                        overlaps(a = core, b = usual.getValue(it)) &&
                        !polylineOf(routes.getValue(it)).all { p -> onPolyline(p = p, line = own) }
                }
            if (hitsNode || hitsEdge || hitsLabel) blocked += edgeId
        }
        return blocked to usual.filterKeys { it !in blocked }
    }

    private fun onPolyline(
        p: Point,
        line: List<Point>,
    ): Boolean =
        line.zipWithNext().any { (a, b) ->
            p.x >= minOf(a.x, b.x) - 1f &&
                p.x <= maxOf(a.x, b.x) + 1f &&
                p.y >= minOf(a.y, b.y) - 1f &&
                p.y <= maxOf(a.y, b.y) + 1f &&
                (kotlin.math.abs(a.x - b.x) <= 1f || kotlin.math.abs(a.y - b.y) <= 1f)
        }

    private fun overlaps(
        a: Rect,
        b: Rect,
    ): Boolean =
        a.origin.x < b.origin.x + b.size.width &&
            b.origin.x < a.origin.x + a.size.width &&
            a.origin.y < b.origin.y + b.size.height &&
            b.origin.y < a.origin.y + a.size.height

    /** `true` when the segment a-b passes through the interior of [r] (Liang-Barsky). */
    private fun segmentHitsRect(
        a: Point,
        b: Point,
        r: Rect,
    ): Boolean {
        var t0 = 0f
        var t1 = 1f
        val dx = b.x - a.x
        val dy = b.y - a.y
        val p = floatArrayOf(-dx, dx, -dy, dy)
        val q = floatArrayOf(a.x - r.origin.x, r.origin.x + r.size.width - a.x, a.y - r.origin.y, r.origin.y + r.size.height - a.y)
        for (i in 0..3) {
            if (p[i] == 0f) {
                if (q[i] <= 0f) return false
            } else {
                val t = q[i] / p[i]
                if (p[i] < 0f) {
                    if (t > t1) return false
                    if (t > t0) t0 = t
                } else {
                    if (t < t0) return false
                    if (t < t1) t1 = t
                }
            }
        }
        return t0 < t1
    }

    /** The ends of a binary association or association class whose element may carry qualifiers; empty otherwise. */
    private fun qualifierEndsOf(element: KumlElement?): List<UmlAssociationEnd> =
        when (element) {
            is UmlAssociation -> element.ends
            is UmlAssociationClass -> element.ends
            else -> emptyList()
        }

    /**
     * Keeps labels off the ownership dots. Positions come from the same [ownedDotCenter] the renderer uses,
     * on the route itself (not the polyline), so Bezier tangents match.
     */
    private fun addOwnedDotObstacles(
        index: ObstacleIndex,
        routes: Map<String, EdgeRoute>,
        elements: Map<String, KumlElement>,
    ) {
        for ((edgeId, route) in routes.entries.sortedBy { it.key }) {
            val el = elements[edgeId]
            val ends: List<UmlAssociationEnd>
            val aggregation: AggregationKind
            when (el) {
                is UmlAssociation -> {
                    ends = el.ends
                    aggregation = el.aggregation
                }
                is UmlAssociationClass -> {
                    ends = el.ends
                    aggregation = el.aggregation
                }
                else -> continue
            }
            for ((i, end) in ends.take(2).withIndex()) {
                if (!end.ownedByClassifier) continue
                val (from, tip) = if (i == 0) route.sourceArrowDirection() else route.arrowDirection()
                val behindDiamond = i == 0 && aggregation != AggregationKind.NONE
                val c = ownedDotCenter(from = from, tip = tip, behindDiamond = behindDiamond) ?: continue
                index.addRect(
                    kind = ObstacleKind.ROLE,
                    r =
                        Rect(
                            origin = Point(x = c.x - DOT_OBSTACLE_PX / 2f, y = c.y - DOT_OBSTACLE_PX / 2f),
                            size = Size(width = DOT_OBSTACLE_PX, height = DOT_OBSTACLE_PX),
                        ),
                    ownerId = "dot#$edgeId#$i",
                )
            }
        }
    }

    private fun endRequests(
        edgeId: String,
        end: UmlAssociationEnd,
        side: LabelEnd,
        pts: List<Point>,
        outsideX: Int? = null,
    ): List<LabelRequest> {
        val out = ArrayList<LabelRequest>(2)
        val mult = end.multiplicityLabel()
        val prefix = if (side == LabelEnd.SOURCE) "src" else "tgt"
        if (mult != null) {
            out +=
                small(
                    id = "$edgeId#${prefix}Mult",
                    role = LabelRole.MULTIPLICITY,
                    edgeId = edgeId,
                    text = mult,
                    side = side,
                    pts = pts,
                    outsideX = outsideX,
                )
        }
        end.role?.let {
            out +=
                small(
                    id = "$edgeId#${prefix}Role",
                    role = LabelRole.ROLE,
                    edgeId = edgeId,
                    text = it,
                    side = side,
                    pts = pts,
                    outsideX = outsideX,
                )
        }
        return out
    }

    private fun small(
        id: String,
        role: LabelRole,
        edgeId: String,
        text: String,
        side: LabelEnd,
        pts: List<Point>,
        outsideX: Int? = null,
    ) = LabelRequest(
        id = id,
        role = role,
        ownerId = edgeId,
        size = Size(width = text.length * SMALL_CHAR_PX + SMALL_PAD_PX, height = SMALL_H_PX),
        polyline = pts,
        end = side,
        outsideX = outsideX,
    )

    private fun polylineOf(route: EdgeRoute): List<Point> =
        when (route) {
            is EdgeRoute.Direct -> listOf(route.source, route.target)
            is EdgeRoute.OrthogonalRounded -> listOf(route.source) + route.waypoints + listOf(route.target)
            is EdgeRoute.TreeRounded -> listOf(route.source) + route.waypoints + listOf(route.target)
            is EdgeRoute.Bezier -> listOf(route.source, route.target)
        }

    /** The rectangle's centre. */
    internal fun center(r: Rect): Point = Point(x = r.origin.x + r.size.width / 2f, y = r.origin.y + r.size.height / 2f)
}
