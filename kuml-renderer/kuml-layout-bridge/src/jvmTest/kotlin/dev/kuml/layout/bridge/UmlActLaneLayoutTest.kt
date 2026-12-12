package dev.kuml.layout.bridge

import dev.kuml.core.model.DiagramType
import dev.kuml.core.model.KumlDiagram
import dev.kuml.core.model.KumlElement
import dev.kuml.core.model.layout.LayoutCodes
import dev.kuml.core.model.layout.LayoutFlow
import dev.kuml.core.model.layout.LayoutSpec
import dev.kuml.layout.EdgeRoute
import dev.kuml.layout.LayoutHints
import dev.kuml.layout.LayoutResult
import dev.kuml.layout.NodeId
import dev.kuml.layout.Point
import dev.kuml.layout.Rect
import dev.kuml.layout.bridge.uml.UmlActivityFrameGeometry
import dev.kuml.layout.elk.ElkLayoutEngine
import dev.kuml.uml.ParameterDirection
import dev.kuml.uml.UmlActivity
import dev.kuml.uml.UmlActivityEdge
import dev.kuml.uml.UmlActivityNode
import dev.kuml.uml.UmlActivityNodeKind
import dev.kuml.uml.UmlActivityPartition
import dev.kuml.uml.UmlParameter
import dev.kuml.uml.UmlPin
import dev.kuml.uml.UmlPinDirection
import dev.kuml.uml.UmlTypeRef
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.collections.shouldHaveSize
import io.kotest.matchers.shouldBe
import io.kotest.matchers.shouldNotBe

/** UML-0091: activity partitions become swimlane columns around the nodes; unsupported cases warn and stay unchanged. */
class UmlActLaneLayoutTest :
    FunSpec({
        fun node(
            id: String,
            vararg partitions: String,
            kind: UmlActivityNodeKind = UmlActivityNodeKind.ACTION,
            pins: List<UmlPin> = emptyList(),
            owner: String? = null,
            parameterId: String? = null,
        ) = UmlActivityNode(
            id = id,
            name = id,
            kind = kind,
            partitionIds = partitions.toList(),
            pins = pins,
            ownerActivityId = owner,
            parameterId = parameterId,
        )

        fun edge(
            a: String,
            b: String,
            guard: String? = null,
            weight: String? = null,
        ) = UmlActivityEdge(id = "$a-$b", sourceId = a, targetId = b, guard = guard, weight = weight)

        fun part(name: String) = UmlActivityPartition(id = "A.$name", name = name)

        fun diagram(
            vararg elements: KumlElement,
            spec: LayoutSpec? = null,
        ) = KumlDiagram(name = "D", type = DiagramType.ACTIVITY, elements = elements.toList(), layout = spec)

        fun raw(d: KumlDiagram): LayoutResult {
            val graph = UmlLayoutBridge.toLayoutGraph(diagram = d)
            return LayoutSpecRunner
                .layout(
                    engine = ElkLayoutEngine(),
                    graph = graph,
                    hints = LayoutHints.DEFAULT,
                    spec = d.layout,
                    kind = SpecDiagramKind.UML_ACTIVITY,
                ).result
        }

        fun fit(d: KumlDiagram) =
            UmlActivityFrameGeometry.fitAuto(
                layout = raw(d),
                elements = d.elements,
                padding = 0f,
                frameInsetPx = 0f,
                layoutSpec = d.layout,
            )!!

        fun inside(
            inner: Rect,
            outer: Rect,
        ) = inner.origin.x >= outer.origin.x - 0.01f &&
            inner.origin.y >= outer.origin.y - 0.01f &&
            inner.origin.x + inner.size.width <= outer.origin.x + outer.size.width + 0.01f &&
            inner.origin.y + inner.size.height <= outer.origin.y + outer.size.height + 0.01f

        fun centreX(r: Rect) = r.origin.x + r.size.width / 2f

        val threeLanes =
            diagram(
                UmlActivity(id = "A", name = "Order", partitions = listOf(part("Customer"), part("Shop"), part("Warehouse"))),
                node("start", "A.Customer", kind = UmlActivityNodeKind.INITIAL),
                node("order", "A.Customer"),
                node("check", "A.Shop", kind = UmlActivityNodeKind.DECISION),
                node("pack", "A.Warehouse"),
                node("reject", "A.Shop"),
                node("stray"),
                node("end", "A.Warehouse", kind = UmlActivityNodeKind.ACTIVITY_FINAL),
                edge("start", "order"),
                edge("order", "check"),
                edge("check", "pack", guard = "ok", weight = "*"),
                edge("check", "reject", guard = "no"),
                edge("pack", "end"),
                edge("reject", "stray"),
            )

        test("lanes lie inside the frame and every node lies inside the lane of its first partition") {
            val f = fit(threeLanes)
            val plan = f.plans.single()
            plan.lanes.map { it.id } shouldBe listOf("A.Customer", "A.Shop", "A.Warehouse")
            for (lane in plan.lanes) {
                inside(lane.rect, plan.frame) shouldBe true
                // the frame header must stay above the lane headers
                (lane.rect.origin.y >= plan.frame.origin.y + UmlActivityFrameGeometry.HEADER_ONE_LINE - 0.01f) shouldBe true
            }
            val laneOf =
                mapOf(
                    "start" to "A.Customer",
                    "order" to "A.Customer",
                    "check" to "A.Shop",
                    "pack" to "A.Warehouse",
                    "reject" to "A.Shop",
                )
            for ((n, l) in laneOf) {
                val lane = plan.lanes.first { it.id == l }
                val b =
                    f.layout.nodes
                        .getValue(NodeId(n))
                        .bounds
                val laneRight = lane.rect.origin.x + lane.rect.size.width
                (b.origin.x >= lane.rect.origin.x - 0.01f && b.origin.x + b.size.width <= laneRight + 0.01f) shouldBe true
                (b.origin.y >= lane.rect.origin.y + lane.headerHeight - 0.01f) shouldBe true
            }
        }

        test("the lane groups are not left in the layout and a node without a partition sits right of all lanes inside the frame") {
            val f = fit(threeLanes)
            val plan = f.plans.single()
            f.layout.groups.isEmpty() shouldBe true
            val stray =
                f.layout.nodes
                    .getValue(NodeId("stray"))
                    .bounds
            val lastRight = plan.lanes.maxOf { it.rect.origin.x + it.rect.size.width }
            (stray.origin.x >= lastRight - 0.01f) shouldBe true
            inside(stray, plan.frame) shouldBe true
        }

        test("all lane headers have the same positive height and lanes are ordered by declaration") {
            val plan = fit(threeLanes).plans.single()
            plan.lanes.map { it.headerHeight }.toSet() shouldHaveSize 1
            (plan.lanes.first().headerHeight > 0f) shouldBe true
            plan.lanes.map { centreX(it.rect) } shouldBe plan.lanes.map { centreX(it.rect) }.sorted()
        }

        test("two runs give the same result") {
            val a = fit(threeLanes)
            val b = fit(threeLanes)
            a.plans shouldBe b.plans
            a.layout.nodes shouldBe b.layout.nodes
            a.layout.edges shouldBe b.layout.edges
        }

        test("edges are routed again and end on the borders of their nodes") {
            val f = fit(threeLanes)
            for (e in threeLanes.elements.filterIsInstance<UmlActivityEdge>()) {
                val route = f.layout.edges[dev.kuml.layout.EdgeId(e.id)]
                route shouldNotBe null
                val target =
                    f.layout.nodes
                        .getValue(NodeId(e.targetId))
                        .bounds
                val end = route!!.target
                val near =
                    end.x >= target.origin.x - 2f &&
                        end.x <= target.origin.x + target.size.width + 2f &&
                        end.y >= target.origin.y - 2f &&
                        end.y <= target.origin.y + target.size.height + 2f
                near shouldBe true
            }
        }

        test("the first partition wins when a node is in two") {
            val d =
                diagram(
                    UmlActivity(id = "A", name = "X", partitions = listOf(part("L"), part("R"))),
                    node("n1", "A.L", "A.R"),
                    node("n2", "A.R", "A.L"),
                    edge("n1", "n2"),
                )
            val plan = fit(d).plans.single()
            val f = fit(d)
            val l = plan.lanes.first { it.id == "A.L" }
            val r = plan.lanes.first { it.id == "A.R" }
            (
                centreX(
                    f.layout.nodes
                        .getValue(NodeId("n1"))
                        .bounds,
                ) < l.rect.origin.x + l.rect.size.width
            ) shouldBe true
            (
                centreX(
                    f.layout.nodes
                        .getValue(NodeId("n2"))
                        .bounds,
                ) > r.rect.origin.x
            ) shouldBe true
        }

        test("an empty partition has no lane and a partition id that is unknown is ignored") {
            val d =
                diagram(
                    UmlActivity(id = "A", name = "X", partitions = listOf(part("Used"), part("Empty"))),
                    node("n1", "A.Used"),
                    node("n2", "A.Ghost"),
                    edge("n1", "n2"),
                )
            val plan = fit(d).plans.single()
            plan.lanes.map { it.id } shouldBe listOf("A.Used")
        }

        test("no lanes and no change without partitions or when all partitions are empty") {
            val plain = diagram(UmlActivity(id = "A", name = "X"), node("n1"), node("n2"), edge("n1", "n2"))
            val emptyParts =
                diagram(UmlActivity(id = "A", name = "X", partitions = listOf(part("E"))), node("n1"), node("n2"), edge("n1", "n2"))
            fit(plain)
                .plans
                .single()
                .lanes
                .shouldBeEmpty()
            fit(emptyParts)
                .plans
                .single()
                .lanes
                .shouldBeEmpty()
            fit(emptyParts).layout.nodes shouldBe fit(plain).layout.nodes
            fit(emptyParts).layout.warnings.shouldBeEmpty()
        }

        test("a single frame whose nodes name it as owner (the DSL does that) gets lanes too") {
            val d =
                diagram(
                    UmlActivity(id = "A", name = "X", partitions = listOf(part("L"), part("M"))),
                    node("n1", "A.L", owner = "A"),
                    node("n2", "A.M", owner = "A"),
                    edge("n1", "n2"),
                )
            val f = fit(d)
            f.plans shouldHaveSize 1
            f.plans.single().lanes shouldHaveSize 2
            f.layout.groups.isEmpty() shouldBe true
            f.layout.warnings.shouldBeEmpty()
        }

        test("grouped mode with partitions warns and draws no lane") {
            val d =
                diagram(
                    UmlActivity(id = "A", name = "A", partitions = listOf(part("L"))),
                    UmlActivity(id = "B", name = "B"),
                    node("n1", "A.L", owner = "A"),
                    node("n2", owner = "B"),
                )
            val f = fit(d)
            f.plans.all { it.lanes.isEmpty() } shouldBe true
            f.layout.warnings.map { it.code } shouldBe listOf(LayoutCodes.ACTIVITY_PARTITIONS_NOT_DRAWN)
        }

        test("a direction other than Down warns, Down and none do not") {
            fun d(flow: LayoutFlow?) =
                diagram(
                    UmlActivity(id = "A", name = "X", partitions = listOf(part("L"))),
                    node("n1", "A.L"),
                    node("n2", "A.L"),
                    edge("n1", "n2"),
                    spec = flow?.let { LayoutSpec(direction = it) },
                )
            for (flow in listOf(LayoutFlow.Right, LayoutFlow.Left, LayoutFlow.Up)) {
                val f = fit(d(flow))
                f.plans
                    .single()
                    .lanes
                    .shouldBeEmpty()
                f.layout.warnings.map { it.code } shouldBe listOf(LayoutCodes.ACTIVITY_PARTITIONS_NOT_DRAWN)
            }
            for (flow in listOf(LayoutFlow.Down, null)) {
                val f = fit(d(flow))
                f.plans.single().lanes shouldHaveSize 1
                f.layout.warnings.shouldBeEmpty()
            }
        }

        test("a parameter node stays on the frame edge and outside the lanes' content") {
            val d =
                diagram(
                    UmlActivity(
                        id = "A",
                        name = "X",
                        partitions = listOf(part("L")),
                        parameters =
                            listOf(
                                UmlParameter(id = "A.p", name = "p", type = UmlTypeRef(name = "T"), direction = ParameterDirection.IN),
                            ),
                    ),
                    node("A.p", kind = UmlActivityNodeKind.ACTIVITY_PARAMETER, parameterId = "A.p"),
                    node("n1", "A.L"),
                    node("n2", "A.L"),
                    edge("A.p", "n1"),
                    edge("n1", "n2"),
                )
            val f = fit(d)
            val plan = f.plans.single()
            val p =
                f.layout.nodes
                    .getValue(NodeId("A.p"))
                    .bounds
            centreX(p) shouldBe plan.frame.origin.x
        }

        test("pins give the node room inside its lane") {
            val pins =
                listOf(
                    UmlPin(id = "n1.i", name = "in", direction = UmlPinDirection.IN),
                    UmlPin(id = "n1.o", name = "out", direction = UmlPinDirection.OUT),
                )
            val d =
                diagram(
                    UmlActivity(id = "A", name = "X", partitions = listOf(part("L"))),
                    node("n1", "A.L", pins = pins),
                    node("n2", "A.L"),
                    edge("n1", "n2"),
                )
            val f = fit(d)
            val lane =
                f.plans
                    .single()
                    .lanes
                    .single()
            val b =
                f.layout.nodes
                    .getValue(NodeId("n1"))
                    .bounds
            (b.origin.x - lane.rect.origin.x >= ACT_PIN_LABEL_ROOM) shouldBe true
            (lane.rect.origin.x + lane.rect.size.width - (b.origin.x + b.size.width) >= ACT_PIN_LABEL_ROOM) shouldBe true
        }

        test("every node kind maps to a router kind") {
            for (k in UmlActivityNodeKind.entries) UmlActLaneLayout.toRouterKind(k) shouldNotBe null
        }

        test("hostile input: cycle, many partitions, many memberships, duplicate ids and unknown ids stay bounded") {
            val parts = (1..40).map { part("P$it") }
            val ids = parts.map { it.id }
            val nodes = (1..60).map { i -> node("n$i", *ids.drop(i % 30).take(12).toTypedArray()) }
            val edges = (1 until 60).map { edge("n$it", "n${it + 1}") } + edge("n60", "n1") + edge("n3", "n3")
            val d =
                diagram(UmlActivity(id = "A", name = "X", partitions = parts + parts.first()), *nodes.toTypedArray(), *edges.toTypedArray())
            val f = fit(d)
            (
                f.plans
                    .single()
                    .lanes.size <= UmlActivity.MAX_PARTITIONS
            ) shouldBe true
            f.layout.nodes.keys.size shouldBe 60
            f.layout.edges.values.forEach { r ->
                val pts = listOf(r.source, r.target) + (if (r is EdgeRoute.OrthogonalRounded) r.waypoints else emptyList<Point>())
                pts.all { it.x.isFinite() && it.y.isFinite() } shouldBe true
            }
        }
    })
