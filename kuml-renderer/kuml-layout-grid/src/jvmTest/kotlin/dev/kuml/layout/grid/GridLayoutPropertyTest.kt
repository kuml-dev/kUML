package dev.kuml.layout.grid

import dev.kuml.layout.EdgeId
import dev.kuml.layout.EdgeRoute
import dev.kuml.layout.EndpointRef
import dev.kuml.layout.LayoutEdge
import dev.kuml.layout.LayoutGraph
import dev.kuml.layout.LayoutHints
import dev.kuml.layout.LayoutNode
import dev.kuml.layout.NodeHints
import dev.kuml.layout.NodeId
import dev.kuml.layout.Rect
import dev.kuml.layout.Size
import dev.kuml.layout.polylinePoints
import io.kotest.common.ExperimentalKotest
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.kotest.property.Arb
import io.kotest.property.PropTestConfig
import io.kotest.property.arbitrary.float
import io.kotest.property.arbitrary.int
import io.kotest.property.arbitrary.list
import io.kotest.property.arbitrary.pair
import io.kotest.property.checkAll

/**
 * Property-Tests für die Grid-Engine — prüfen Invarianten, die für JEDEN
 * akzeptierten Input gelten müssen:
 *
 *  - **Keine Knotenüberlappung**: Bounds zweier verschiedener Knoten dürfen
 *    sich nicht schneiden.
 *  - **Alle Knoten platziert**: für jeden Input-Knoten gibt es ein NodeLayout.
 *  - **Bounds innerhalb des Canvas**: jeder Knoten liegt innerhalb der
 *    berechneten Canvas-Fläche.
 *  - **Canvas-Dimensionen positiv**.
 *
 *  - **Kanten meiden fremde Boxen** (UML-0085): jede orthogonale Kante kreuzt
 *    keine fremde Box oder steht in einer `grid.edge.crosses_node`-Warnung;
 *    Kanten ohne Kollision bleiben unverändert (Raskin-Invariante).
 */
private fun overlaps(
    a: Rect,
    b: Rect,
): Boolean {
    val aRight = a.origin.x + a.size.width
    val aBottom = a.origin.y + a.size.height
    val bRight = b.origin.x + b.size.width
    val bBottom = b.origin.y + b.size.height
    // Strict overlap, allow edge-touching (gap could be exactly 0 in degenerate inputs).
    return a.origin.x < bRight &&
        b.origin.x < aRight &&
        a.origin.y < bBottom &&
        b.origin.y < aBottom
}

@OptIn(ExperimentalKotest::class)
class GridLayoutPropertyTest :
    FunSpec({

        val engine = GridLayoutEngine()
        val config = PropTestConfig(iterations = 50)

        test("no two nodes' bounds overlap — for any 1..30 unhinted nodes") {
            checkAll(config, Arb.list(Arb.float(min = 20f, max = 200f), 2..30)) { widths ->
                val nodes =
                    widths.mapIndexed { idx, w ->
                        LayoutNode(id = NodeId("n$idx"), intrinsicSize = Size(width = w, height = w * 0.6f))
                    }
                val result = engine.layout(graph = LayoutGraph(nodes = nodes, edges = emptyList()))
                val bounds = result.nodes.values.map { it.bounds }
                for (i in bounds.indices) {
                    for (j in i + 1 until bounds.size) {
                        overlaps(a = bounds[i], b = bounds[j]) shouldBe false
                    }
                }
            }
        }

        test("every input node is present in the layout result") {
            checkAll(config, Arb.int(0..50)) { count ->
                val nodes = (0 until count).map { LayoutNode(id = NodeId("n$it"), intrinsicSize = Size(width = 80f, height = 40f)) }
                val result = engine.layout(graph = LayoutGraph(nodes = nodes, edges = emptyList()))
                result.nodes.size shouldBe count
                for (n in nodes) {
                    (n.id in result.nodes) shouldBe true
                }
            }
        }

        test("every node bound lies within the canvas") {
            checkAll(config, Arb.int(1..40)) { count ->
                val nodes = (0 until count).map { LayoutNode(id = NodeId("n$it"), intrinsicSize = Size(width = 80f, height = 40f)) }
                val result = engine.layout(graph = LayoutGraph(nodes = nodes, edges = emptyList()))
                val canvasW = result.canvas.width
                val canvasH = result.canvas.height
                for ((_, layout) in result.nodes) {
                    val b = layout.bounds
                    (b.origin.x >= 0f) shouldBe true
                    (b.origin.y >= 0f) shouldBe true
                    (b.origin.x + b.size.width <= canvasW + 0.001f) shouldBe true
                    (b.origin.y + b.size.height <= canvasH + 0.001f) shouldBe true
                }
            }
        }

        test("seed-respecting determinism: same seed yields equal results across two runs") {
            checkAll(config, Arb.int(2..20)) { count ->
                val nodes = (0 until count).map { LayoutNode(id = NodeId("n$it"), intrinsicSize = Size(width = 80f, height = 40f)) }
                val graph = LayoutGraph(nodes = nodes, edges = emptyList())
                val hints = LayoutHints(deterministicSeed = 7L)
                val r1 = engine.layout(graph = graph, hints = hints)
                val r2 = engine.layout(graph = graph, hints = hints)
                r1 shouldBe r2
            }
        }

        test("P1/P2: orthogonal edges avoid foreign boxes or warn; collision-free edges stay unchanged") {
            val cellArb = Arb.int(0..3)
            checkAll(
                config,
                Arb.list(Arb.pair(cellArb, cellArb), 3..9),
                Arb.list(Arb.pair(Arb.int(0..8), Arb.int(0..8)), 1..10),
            ) { cells, pairs ->
                val used = cells.distinct()
                val nodes =
                    used.mapIndexed { i, (c, r) ->
                        LayoutNode(
                            id = NodeId("n$i"),
                            intrinsicSize = Size(width = 80f, height = 40f),
                            hints = NodeHints(gridCol = c, gridRow = r),
                        )
                    }
                val edges =
                    pairs.mapIndexedNotNull { i, (a, b) ->
                        val x = a % nodes.size
                        val y = b % nodes.size
                        if (x ==
                            y
                        ) {
                            null
                        } else {
                            LayoutEdge(
                                id = EdgeId("e$i"),
                                source = EndpointRef(nodeId = NodeId("n$x")),
                                target = EndpointRef(nodeId = NodeId("n$y")),
                            )
                        }
                    }
                val result = engine.layout(graph = LayoutGraph(nodes = nodes, edges = edges))
                val boxes = result.nodes.map { it.key to it.value.bounds }
                for (edge in edges) {
                    val route = result.edges.getValue(edge.id)
                    val exclude = setOf(edge.source.nodeId, edge.target.nodeId)
                    val crossed = crossedNodes(points = route.polylinePoints(), boxes = boxes, exclude = exclude)
                    val warned = result.warnings.any { it.code == GRID_EDGE_CROSSES_NODE && edge.id in it.affectedEdges }
                    (crossed.isEmpty() || warned) shouldBe true
                    // Raskin invariant: a plain route without collision is kept byte-identical.
                    val sb = result.nodes.getValue(edge.source.nodeId).bounds
                    val tb = result.nodes.getValue(edge.target.nodeId).bounds
                    val plain =
                        routeEdge(
                            source = edgeIntersection(box = sb, target = centerOf(tb)),
                            target = edgeIntersection(box = tb, target = centerOf(sb)),
                            style = dev.kuml.layout.EdgeRouteStyle.OrthogonalRounded,
                        )
                    if (crossedNodes(points = plain.polylinePoints(), boxes = boxes, exclude = exclude).isEmpty()) {
                        (route as EdgeRoute) shouldBe plain
                    }
                }
            }
        }
    })
