package dev.kuml.layout.grid

import dev.kuml.layout.EdgeHints
import dev.kuml.layout.EdgeId
import dev.kuml.layout.EdgeRoute
import dev.kuml.layout.EdgeRouteStyle
import dev.kuml.layout.EndpointRef
import dev.kuml.layout.GroupId
import dev.kuml.layout.LayoutEdge
import dev.kuml.layout.LayoutGraph
import dev.kuml.layout.LayoutGroup
import dev.kuml.layout.LayoutHints
import dev.kuml.layout.LayoutNode
import dev.kuml.layout.LayoutResult
import dev.kuml.layout.NodeHints
import dev.kuml.layout.NodeId
import dev.kuml.layout.Point
import dev.kuml.layout.Rect
import dev.kuml.layout.Size
import dev.kuml.layout.polylinePoints
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.collections.shouldHaveSize
import io.kotest.matchers.comparables.shouldBeGreaterThan
import io.kotest.matchers.comparables.shouldBeLessThan
import io.kotest.matchers.shouldBe
import io.kotest.matchers.types.shouldBeInstanceOf
import kotlin.math.abs

private fun n(
    id: String,
    col: Int? = null,
    row: Int? = null,
    colSpan: Int = 1,
    rowSpan: Int = 1,
    w: Float = 100f,
    h: Float = 60f,
    group: GroupId? = null,
): LayoutNode =
    LayoutNode(
        id = NodeId(id),
        intrinsicSize = Size(width = w, height = h),
        hints = NodeHints(gridCol = col, gridRow = row, gridColSpan = colSpan, gridRowSpan = rowSpan),
        groupId = group,
    )

private fun e(
    id: String,
    from: String,
    to: String,
    style: EdgeRouteStyle? = null,
): LayoutEdge =
    LayoutEdge(
        id = EdgeId(id),
        source = EndpointRef(nodeId = NodeId(from)),
        target = EndpointRef(nodeId = NodeId(to)),
        hints = EdgeHints(routeStyle = style),
    )

private fun LayoutResult.crossings(edges: List<LayoutEdge>): List<String> {
    val boxes = nodes.map { it.key to it.value.bounds }
    return edges.flatMap { edge ->
        val ex = setOf(edge.source.nodeId, edge.target.nodeId)
        crossedNodes(
            points = edges.first { it.id == edge.id }.let { this.edges.getValue(it.id).polylinePoints() },
            boxes = boxes,
            exclude = ex,
        ).map { "${edge.id.value}->${it.value}" }
    }
}

private fun waypoints(r: EdgeRoute): List<Point> =
    when (r) {
        is EdgeRoute.OrthogonalRounded -> r.waypoints
        is EdgeRoute.TreeRounded -> r.waypoints
        else -> emptyList()
    }

private fun plain(
    r: LayoutResult,
    edge: LayoutEdge,
    style: EdgeRouteStyle = EdgeRouteStyle.OrthogonalRounded,
): EdgeRoute {
    val sb = r.nodes.getValue(edge.source.nodeId).bounds
    val tb = r.nodes.getValue(edge.target.nodeId).bounds
    return routeEdge(
        source = edgeIntersection(box = sb, target = centerOf(tb)),
        target = edgeIntersection(box = tb, target = centerOf(sb)),
        style = style,
    )
}

private fun assertAxisParallelInCanvas(r: LayoutResult) {
    for ((_, route) in r.edges) {
        val pts = route.polylinePoints()
        for (i in 0 until pts.size - 1) {
            val a = pts[i]
            val b = pts[i + 1]
            ((abs(a.x - b.x) < 0.01f) || (abs(a.y - b.y) < 0.01f)) shouldBe true
        }
        for (p in pts) {
            (p.x >= 0f && p.x <= r.canvas.width && p.y >= 0f && p.y <= r.canvas.height) shouldBe true
        }
    }
}

class GridEdgeAvoidanceTest :
    FunSpec({
        val engine = GridLayoutEngine()

        // Befund UML-0085: Window links, danach Area, Border, Canvas in einer Zeile.
        val rowNodes =
            listOf(
                n(id = "Window", col = 0, row = 0),
                n(id = "Area", col = 1, row = 0),
                n(id = "Border", col = 2, row = 0),
                n(id = "Canvas", col = 3, row = 0),
            )
        val rowEdges =
            listOf(
                e(id = "w-a", from = "Window", to = "Area"),
                e(id = "w-b", from = "Window", to = "Border"),
                e(id = "w-c", from = "Window", to = "Canvas"),
            )

        test("minimal finding: no edge crosses a foreign box, neighbour edge unchanged") {
            val r = engine.layout(graph = LayoutGraph(nodes = rowNodes, edges = rowEdges))
            r.crossings(rowEdges).shouldBeEmpty()
            r.warnings.filter { it.code == GRID_EDGE_CROSSES_NODE }.shouldBeEmpty()
            r.edges.getValue(EdgeId("w-a")) shouldBe plain(r = r, edge = rowEdges[0])
            val wb = r.edges.getValue(EdgeId("w-b"))
            val wc = r.edges.getValue(EdgeId("w-c"))
            val wbLane = waypoints(wb)[1].y
            val wcLane = waypoints(wc)[1].y
            // longer span lies further outside (smaller y) than the shorter one
            wcLane shouldBeLessThan wbLane
            // distinct exits on the window top; the far edge exits further left
            val windowTop =
                r.nodes
                    .getValue(NodeId("Window"))
                    .bounds.origin.y
            wb.source.y shouldBe windowTop
            wc.source.y shouldBe windowTop
            wc.source.x shouldBeLessThan wb.source.x
            assertAxisParallelInCanvas(r)
        }

        test("determinism: two runs are equal, node order does not change the routes") {
            val r1 = engine.layout(graph = LayoutGraph(nodes = rowNodes, edges = rowEdges))
            val r2 = engine.layout(graph = LayoutGraph(nodes = rowNodes, edges = rowEdges))
            r1 shouldBe r2
            val r3 = engine.layout(graph = LayoutGraph(nodes = rowNodes.reversed(), edges = rowEdges))
            r3.edges shouldBe r1.edges
        }

        test("source in the middle with two targets on each side: crossing free, anchors ordered") {
            val nodes =
                listOf(
                    n(id = "L2", col = 0, row = 0),
                    n(id = "L1", col = 1, row = 0),
                    n(id = "S", col = 2, row = 0),
                    n(id = "R1", col = 3, row = 0),
                    n(id = "R2", col = 4, row = 0),
                )
            val edges =
                listOf(
                    e(id = "a", from = "S", to = "L2"),
                    e(id = "b", from = "S", to = "R2"),
                    e(id = "c", from = "S", to = "L1"),
                    e(id = "d", from = "S", to = "R1"),
                )
            val r = engine.layout(graph = LayoutGraph(nodes = nodes, edges = edges))
            r.crossings(edges).shouldBeEmpty()
            assertAxisParallelInCanvas(r)
        }

        test("same column: detour on the left side stays inside the canvas") {
            val nodes = listOf(n(id = "a", col = 0, row = 0), n(id = "b", col = 0, row = 1), n(id = "c", col = 0, row = 2))
            val edges = listOf(e(id = "ac", from = "a", to = "c"))
            val r = engine.layout(graph = LayoutGraph(nodes = nodes, edges = edges))
            r.crossings(edges).shouldBeEmpty()
            val lane = waypoints(r.edges.getValue(EdgeId("ac"))).minOf { it.x }
            (lane >= 0f) shouldBe true
            lane shouldBeLessThan
                r.nodes
                    .getValue(NodeId("a"))
                    .bounds.origin.x
            assertAxisParallelInCanvas(r)
        }

        test("multiple rows: detour of a row-1 pair uses the channel between row 0 and row 1") {
            val nodes =
                listOf(
                    n(id = "t", col = 0, row = 0),
                    n(id = "a", col = 0, row = 1),
                    n(id = "x", col = 1, row = 1),
                    n(id = "b", col = 2, row = 1),
                )
            val edges = listOf(e(id = "ab", from = "a", to = "b"))
            val r = engine.layout(graph = LayoutGraph(nodes = nodes, edges = edges))
            r.crossings(edges).shouldBeEmpty()
            val lane = waypoints(r.edges.getValue(EdgeId("ab")))[0].y
            val rowTop =
                r.nodes
                    .getValue(NodeId("a"))
                    .bounds.origin.y
            val rowAboveBottom =
                r.nodes
                    .getValue(NodeId("t"))
                    .bounds
                    .let { it.origin.y + it.size.height }
            (lane < rowTop && lane > rowAboveBottom) shouldBe true
        }

        test("blocked channel above: falls back to the channel below") {
            // x spans rows 0..1 -> the channel above row 1 is blocked by it
            val nodes =
                listOf(n(id = "a", col = 0, row = 1), n(id = "x", col = 1, row = 0, rowSpan = 2, h = 300f), n(id = "b", col = 2, row = 1))
            val edges = listOf(e(id = "ab", from = "a", to = "b"))
            val r = engine.layout(graph = LayoutGraph(nodes = nodes, edges = edges))
            r.crossings(edges).shouldBeEmpty()
            val lane = waypoints(r.edges.getValue(EdgeId("ab")))[0].y
            val bottom =
                r.nodes
                    .getValue(NodeId("a"))
                    .bounds
                    .let { it.origin.y + it.size.height }
            (lane > bottom) shouldBe true
        }

        test("diagonal edge with an obstacle is rerouted without collision") {
            val nodes =
                listOf(
                    n(id = "a", col = 0, row = 0),
                    n(id = "x", col = 1, row = 0),
                    n(id = "y", col = 0, row = 1),
                    n(id = "b", col = 2, row = 1),
                    n(id = "z", col = 1, row = 1),
                )
            val edges = listOf(e(id = "ab", from = "a", to = "b"))
            val r = engine.layout(graph = LayoutGraph(nodes = nodes, edges = edges))
            r.crossings(edges).shouldBeEmpty()
            assertAxisParallelInCanvas(r)
        }

        test("adjacent edge stays unchanged even if other edges at the node are rerouted") {
            val r = engine.layout(graph = LayoutGraph(nodes = rowNodes, edges = rowEdges))
            r.edges.getValue(EdgeId("w-a")) shouldBe plain(r = r, edge = rowEdges[0])
        }

        test("explicit port: port point is kept exactly, first segment is a stub") {
            val nodes = listOf(n(id = "a", col = 0, row = 0), n(id = "x", col = 1, row = 0), n(id = "b", col = 2, row = 0))
            val edge =
                LayoutEdge(
                    id = EdgeId("ab"),
                    source = EndpointRef(nodeId = NodeId("a"), portId = dev.kuml.layout.PortId("p")),
                    target = EndpointRef(nodeId = NodeId("b")),
                )
            val r = engine.layout(graph = LayoutGraph(nodes = nodes, edges = listOf(edge)))
            r.crossings(listOf(edge)).shouldBeEmpty()
            val port =
                r.nodes
                    .getValue(NodeId("a"))
                    .ports
                    .getValue(dev.kuml.layout.PortId("p"))
            r.edges.getValue(EdgeId("ab")).source shouldBe port
        }

        test("groups are not obstacles") {
            val g = GroupId("g")
            val nodes =
                listOf(
                    n(id = "a", col = 0, row = 0, group = g),
                    n(id = "x", col = 1, row = 0, group = g),
                    n(id = "b", col = 2, row = 0, group = g),
                )
            val edges = listOf(e(id = "ab", from = "a", to = "b"))
            val withGroup = engine.layout(graph = LayoutGraph(nodes = nodes, edges = edges, groups = listOf(LayoutGroup(id = g))))
            val noGroup = engine.layout(graph = LayoutGraph(nodes = nodes.map { it.copy(groupId = null) }, edges = edges))
            withGroup.edges shouldBe noGroup.edges
        }

        test("Direct and Bezier edges are never touched, per edge and as default") {
            val edges =
                listOf(
                    e(id = "d", from = "Window", to = "Canvas", style = EdgeRouteStyle.Direct),
                    e(id = "z", from = "Window", to = "Border", style = EdgeRouteStyle.Bezier),
                )
            val r = engine.layout(graph = LayoutGraph(nodes = rowNodes, edges = edges))
            r.edges.getValue(EdgeId("d")).shouldBeInstanceOf<EdgeRoute.Direct>()
            r.edges.getValue(EdgeId("z")).shouldBeInstanceOf<EdgeRoute.Bezier>()
            r.warnings.filter { it.code == GRID_EDGE_CROSSES_NODE }.shouldBeEmpty()
            val rd =
                engine.layout(
                    graph = LayoutGraph(nodes = rowNodes, edges = rowEdges.take(2)),
                    hints = LayoutHints(defaultEdgeStyle = EdgeRouteStyle.Direct),
                )
            rd.edges.values.forEach { it.shouldBeInstanceOf<EdgeRoute.Direct>() }
        }

        test("self loop is unchanged") {
            val r =
                engine.layout(
                    graph = LayoutGraph(nodes = listOf(n(id = "a", col = 0, row = 0)), edges = listOf(e(id = "s", from = "a", to = "a"))),
                )
            r.warnings.filter { it.code == GRID_EDGE_CROSSES_NODE }.shouldBeEmpty()
        }

        test("TreeRounded keeps its type and avoids collisions") {
            val edges = listOf(e(id = "w-c", from = "Window", to = "Canvas", style = EdgeRouteStyle.TreeRounded))
            val r = engine.layout(graph = LayoutGraph(nodes = rowNodes, edges = edges))
            r.edges.getValue(EdgeId("w-c")).shouldBeInstanceOf<EdgeRoute.TreeRounded>()
            r.crossings(edges).shouldBeEmpty()
        }

        test("no solution: route kept and exactly one warning") {
            val nodes =
                listOf(n(id = "a", col = 0, row = 1), n(id = "x", col = 1, row = 0, rowSpan = 3, h = 400f), n(id = "b", col = 2, row = 1))
            val edges = listOf(e(id = "ab", from = "a", to = "b"))
            val r = engine.layout(graph = LayoutGraph(nodes = nodes, edges = edges))
            val ws = r.warnings.filter { it.code == GRID_EDGE_CROSSES_NODE }
            ws shouldHaveSize 1
            ws[0].affectedNodes shouldBe listOf(NodeId("x"))
            ws[0].affectedEdges shouldBe listOf(EdgeId("ab"))
            r.edges.getValue(EdgeId("ab")) shouldBe plain(r = r, edge = edges[0])
        }

        test("parallel edges use different lanes and anchors") {
            val nodes = listOf(n(id = "a", col = 0, row = 0), n(id = "x", col = 1, row = 0), n(id = "c", col = 2, row = 0))
            val edges = listOf(e(id = "e1", from = "a", to = "c"), e(id = "e2", from = "a", to = "c"))
            val r = engine.layout(graph = LayoutGraph(nodes = nodes, edges = edges))
            r.crossings(edges).shouldBeEmpty()
            val w1 = waypoints(r.edges.getValue(EdgeId("e1")))
            val w2 = waypoints(r.edges.getValue(EdgeId("e2")))
            (w1[1].y != w2[1].y) shouldBe true
            (r.edges.getValue(EdgeId("e1")).source != r.edges.getValue(EdgeId("e2")).source) shouldBe true
        }

        test("routes have no duplicate or collinear waypoints") {
            val r = engine.layout(graph = LayoutGraph(nodes = rowNodes, edges = rowEdges))
            for (id in listOf("w-b", "w-c")) {
                val pts = r.edges.getValue(EdgeId(id)).polylinePoints()
                for (i in 0 until pts.size - 1) (pts[i] != pts[i + 1]) shouldBe true
                for (i in 1 until pts.size - 1) {
                    val sameX = pts[i - 1].x == pts[i].x && pts[i].x == pts[i + 1].x
                    val sameY = pts[i - 1].y == pts[i].y && pts[i].y == pts[i + 1].y
                    (sameX || sameY) shouldBe false
                }
            }
        }

        test("helpers: segmentHitsInterior, simplify, channels") {
            val box = Rect(origin = Point(x = 10f, y = 10f), size = Size(width = 20f, height = 20f))
            segmentHitsInterior(a = Point(x = 0f, y = 10f), b = Point(x = 40f, y = 10f), box = box) shouldBe false // runs along the border
            segmentHitsInterior(a = Point(x = 0f, y = 20f), b = Point(x = 40f, y = 20f), box = box) shouldBe true
            segmentHitsInterior(a = Point(x = 0f, y = 5f), b = Point(x = 40f, y = 5f), box = box) shouldBe false
            segmentHitsInterior(a = Point(x = 20f, y = 0f), b = Point(x = 20f, y = 10.5f), box = box) shouldBe false // inside the inset
            segmentHitsInterior(a = Point(x = 20f, y = 0f), b = Point(x = 20f, y = 15f), box = box) shouldBe true
            simplify(
                listOf(Point(x = 0f, y = 0f), Point(x = 0f, y = 0f), Point(x = 5f, y = 0f), Point(x = 10f, y = 0f), Point(x = 10f, y = 5f)),
            ) shouldBe
                listOf(Point(x = 0f, y = 0f), Point(x = 10f, y = 0f), Point(x = 10f, y = 5f))
            sideOf(point = Point(x = 0f, y = 20f), box = box.copy(origin = Point(x = 0f, y = 10f))) shouldBe Side.Left
        }

        test("channel bands: gap 0, last gap and spanning obstacles") {
            val nodes = listOf(n(id = "a", col = 0, row = 0), n(id = "b", col = 0, row = 1))
            val graph = LayoutGraph(nodes = nodes, edges = emptyList())
            val placement = placeOnGrid(graph)
            val geo = computeGeometry(graph = graph, placement = placement, spacing = LayoutHints().spacing)
            val layouts =
                nodes.associate {
                    it.id to
                        dev.kuml.layout.NodeLayout(
                            bounds = geo.boundsFor(slot = placement.slots.getValue(it.id), nodeSize = it.intrinsicSize),
                        )
                }
            val top = rowChannel(gap = 0, slots = placement.slots, nodeLayouts = layouts, geometry = geo)!!
            top.lo shouldBe 0f
            top.hi shouldBe
                layouts
                    .getValue(NodeId("a"))
                    .bounds.origin.y
            val last = rowChannel(gap = 2, slots = placement.slots, nodeLayouts = layouts, geometry = geo)
            (last == null || last.hi == geo.canvasSize.height) shouldBe true
            val mid = rowChannel(gap = 1, slots = placement.slots, nodeLayouts = layouts, geometry = geo)!!
            mid.hi shouldBeGreaterThan mid.lo
        }

        test("DoS guard: 500 nodes and 1000 edges in one row finish quickly") {
            val nodes = (0 until 500).map { n(id = "n$it", col = it, row = 0, w = 40f, h = 30f) }
            val edges =
                (0 until 1000).map { e(id = "e$it", from = "n${it % 500}", to = "n${(it * 7 + 13) % 500}") }.filter {
                    it.source !=
                        it.target
                }
            val start = System.nanoTime()
            val r = engine.layout(graph = LayoutGraph(nodes = nodes, edges = edges))
            val ms = (System.nanoTime() - start) / 1_000_000
            (ms < 20_000) shouldBe true
            r.edges.size shouldBe edges.size
        }

        test("huge gridCol hint does not explode") {
            val nodes = listOf(n(id = "a", col = 0, row = 0), n(id = "x", col = 1, row = 0), n(id = "b", col = 3000, row = 1))
            val edges = listOf(e(id = "ab", from = "a", to = "b"))
            val r = engine.layout(graph = LayoutGraph(nodes = nodes, edges = edges))
            r.edges.size shouldBe 1
        }
    })
