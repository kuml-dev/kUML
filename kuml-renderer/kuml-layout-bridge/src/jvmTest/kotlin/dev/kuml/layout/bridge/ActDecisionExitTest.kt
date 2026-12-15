package dev.kuml.layout.bridge

import dev.kuml.core.model.DiagramType
import dev.kuml.core.model.KumlDiagram
import dev.kuml.core.model.layout.LayoutFlow
import dev.kuml.core.model.layout.LayoutSpec
import dev.kuml.layout.EdgeId
import dev.kuml.layout.EdgeRoute
import dev.kuml.layout.LayoutHints
import dev.kuml.layout.Point
import dev.kuml.layout.Rect
import dev.kuml.layout.Size
import dev.kuml.layout.bridge.uml.UmlActivityFrameGeometry
import dev.kuml.layout.elk.ElkLayoutEngine
import dev.kuml.uml.UmlActivity
import dev.kuml.uml.UmlActivityEdge
import dev.kuml.uml.UmlActivityNode
import dev.kuml.uml.UmlActivityNodeKind
import dev.kuml.uml.UmlActivityPartition
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe

/** Wave 78: the exits of a decision diamond leave without a hook and without running along a sibling. */
class ActDecisionExitTest :
    FunSpec({
        timeout = 30_000L

        fun rect(
            x: Float,
            y: Float,
            w: Float,
            h: Float,
        ) = Rect(origin = Point(x = x, y = y), size = Size(width = w, height = h))

        fun points(r: EdgeRoute): List<Point> = polylinePoints(r) ?: error("unexpected route $r")

        fun route(
            nodes: Map<String, Rect>,
            flows: List<Pair<String, String>>,
        ): Map<EdgeId, EdgeRoute> =
            ActOrthogonalRouter.routeAll(
                nodes = nodes,
                kinds = nodes.keys.associateWith { if (it == "D") ActRouteNodeKind.DECISION else ActRouteNodeKind.BOX },
                edges = flows.mapIndexed { i, (s, t) -> ActEdgeEnds(id = "e$i", source = s, target = t) },
                backEdges = emptySet(),
                laneOfNode = emptyMap(),
                corridorX = emptyMap(),
            )

        /** The direction of the first segment of the route that is longer than a pixel. */
        fun exitDirection(p: List<Point>): Point {
            val (a, b) = p.zipWithNext().first { (u, v) -> kotlin.math.abs(u.x - v.x) + kotlin.math.abs(u.y - v.y) > 1f }
            return Point(x = kotlin.math.sign(b.x - a.x), y = kotlin.math.sign(b.y - a.y))
        }

        fun assertNoDefects(routes: Map<EdgeId, EdgeRoute>) {
            val all = routes.mapValues { points(it.value) }
            for ((id, p) in all) {
                val siblings = all.filterKeys { it != id }.values.toList()
                ActOrthogonalRouter.hasHook(route = p, exitDirection = exitDirection(p), siblings = siblings) shouldBe false
            }
            // each tip carries at most one edge
            val starts = all.values.map { it.first() }
            for (tip in starts.filter { s -> starts.count { it.y == s.y && it.x == s.x } > 1 }) {
                error("two exits share the point $tip")
            }
        }

        // the diamond D (cx 100) with two targets one below the other and one target to the right
        val belowEachOther =
            linkedMapOf(
                "D" to rect(x = 75f, y = 100f, w = 50f, h = 50f),
                "Approve" to rect(x = 260f, y = 200f, w = 150f, h = 50f),
                "Reject" to rect(x = 25f, y = 200f, w = 150f, h = 50f),
                "Ship" to rect(x = 25f, y = 300f, w = 150f, h = 50f),
            )
        val belowFlows = listOf("D" to "Approve", "D" to "Ship", "D" to "Reject")

        test("two targets below each other and one to the right: no hook, no run along a sibling") {
            assertNoDefects(route(nodes = belowEachOther, flows = belowFlows))
        }

        test("a clean decision keeps its routes") {
            val nodes =
                linkedMapOf(
                    "D" to rect(x = 100f, y = 0f, w = 50f, h = 50f),
                    "A" to rect(x = 0f, y = 120f, w = 80f, h = 40f),
                    "B" to rect(x = 200f, y = 120f, w = 80f, h = 40f),
                )
            val routes = route(nodes = nodes, flows = listOf("D" to "A", "D" to "B"))
            assertNoDefects(routes)
            // left tip and bottom, as before the repair existed
            points(routes.getValue(EdgeId("e0"))).first() shouldBe Point(x = 100f, y = 25f)
            points(routes.getValue(EdgeId("e1"))).first() shouldBe Point(x = 125f, y = 50f)
        }

        test("two runs give the same routes") {
            route(nodes = belowEachOther, flows = belowFlows) shouldBe route(nodes = belowEachOther, flows = belowFlows)
        }

        test("more than four exits use the position rule and terminate") {
            val nodes = LinkedHashMap<String, Rect>()
            nodes["D"] = rect(x = 300f, y = 0f, w = 50f, h = 50f)
            val flows = ArrayList<Pair<String, String>>()
            for (i in 0 until 7) {
                nodes["T$i"] = rect(x = 40f + 90f * (i % 3), y = 150f + 70f * (i / 3), w = 80f, h = 40f)
                flows += "D" to "T$i"
            }
            route(nodes = nodes, flows = flows).size shouldBe 7
        }

        test("hasHook sees a turn near the tip and a run along a sibling") {
            val hook = listOf(Point(x = 0f, y = 0f), Point(x = -4f, y = 0f), Point(x = -4f, y = 6f), Point(x = 20f, y = 6f))
            ActOrthogonalRouter.hasHook(route = hook, exitDirection = Point(x = -1f, y = 0f), siblings = emptyList()) shouldBe true
            val clean = listOf(Point(x = 0f, y = 0f), Point(x = -4f, y = 0f), Point(x = -40f, y = 0f), Point(x = -40f, y = 50f))
            ActOrthogonalRouter.hasHook(route = clean, exitDirection = Point(x = -1f, y = 0f), siblings = emptyList()) shouldBe false
            val sibling = listOf(Point(x = 50f, y = 0f), Point(x = 50f, y = 100f))
            val along = listOf(Point(x = 50f, y = 10f), Point(x = 50f, y = 60f))
            ActOrthogonalRouter.hasHook(route = along, exitDirection = Point(x = 0f, y = 1f), siblings = listOf(sibling)) shouldBe true
        }

        // The same fixture through the lane layout in all four flow directions (the router runs transposed).
        fun laneDiagram(flow: LayoutFlow): KumlDiagram {
            fun node(
                id: String,
                partition: String,
                kind: UmlActivityNodeKind = UmlActivityNodeKind.ACTION,
            ) = UmlActivityNode(id = id, name = id, kind = kind, partitionIds = listOf("A.$partition"))

            fun edge(
                a: String,
                b: String,
                guard: String? = null,
            ) = UmlActivityEdge(id = "$a-$b", sourceId = a, targetId = b, guard = guard)
            return KumlDiagram(
                name = "D",
                type = DiagramType.ACTIVITY,
                elements =
                    listOf(
                        UmlActivity(
                            id = "A",
                            name = "Approval",
                            partitions =
                                listOf(
                                    UmlActivityPartition(id = "A.Shop", name = "Shop"),
                                    UmlActivityPartition(id = "A.Manager", name = "Manager"),
                                ),
                        ),
                        node("check", "Shop"),
                        node("ok", "Shop", UmlActivityNodeKind.DECISION),
                        node("ship", "Shop"),
                        node("reject", "Shop"),
                        node("approve", "Manager"),
                        edge("check", "ok"),
                        edge("ok", "approve", "order total exceeds the configured approval limit"),
                        edge("ok", "ship", "else"),
                        edge("ok", "reject", "invalid"),
                        edge("approve", "ship"),
                    ),
                layout = LayoutSpec(direction = flow),
            )
        }

        for (flow in listOf(LayoutFlow.Down, LayoutFlow.Right, LayoutFlow.Left, LayoutFlow.Up)) {
            test("lane layout $flow: the exits of the decision have no hook") {
                val d = laneDiagram(flow)
                val raw =
                    LayoutSpecRunner
                        .layout(
                            engine = ElkLayoutEngine(),
                            graph = UmlLayoutBridge.toLayoutGraph(diagram = d),
                            hints = LayoutHints.DEFAULT,
                            spec = d.layout,
                            kind = SpecDiagramKind.UML_ACTIVITY,
                        ).result
                val fit =
                    UmlActivityFrameGeometry.fitAuto(
                        layout = raw,
                        elements = d.elements,
                        padding = 0f,
                        frameInsetPx = 0f,
                        layoutSpec = d.layout,
                    )!!
                val exits =
                    fit.layout.edges
                        .filterKeys { it.value.startsWith("ok-") }
                        .mapValues { points(it.value) }
                exits.size shouldBe 3
                for ((id, p) in exits) {
                    val siblings = exits.filterKeys { it != id }.values.toList()
                    ActOrthogonalRouter.hasHook(route = p, exitDirection = exitDirection(p), siblings = siblings) shouldBe false
                }
            }
        }
    })
