package dev.kuml.layout.bridge

import dev.kuml.core.model.DiagramType
import dev.kuml.core.model.KumlDiagram
import dev.kuml.core.model.KumlElement
import dev.kuml.core.model.layout.LayoutCodes
import dev.kuml.core.model.layout.LayoutFlow
import dev.kuml.core.model.layout.LayoutSpec
import dev.kuml.layout.EdgeRoute
import dev.kuml.layout.LayoutDirection
import dev.kuml.layout.LayoutHints
import dev.kuml.layout.LayoutResult
import dev.kuml.layout.NodeId
import dev.kuml.layout.Point
import dev.kuml.layout.Rect
import dev.kuml.layout.Size
import dev.kuml.layout.bridge.uml.UmlActivityFrameGeometry
import dev.kuml.layout.elk.ElkLayoutEngine
import dev.kuml.uml.ParameterDirection
import dev.kuml.uml.UmlActivity
import dev.kuml.uml.UmlActivityEdge
import dev.kuml.uml.UmlActivityNode
import dev.kuml.uml.UmlActivityNodeKind
import dev.kuml.uml.UmlActivityPartition
import dev.kuml.uml.UmlExpansionKind
import dev.kuml.uml.UmlExpansionNode
import dev.kuml.uml.UmlInterruptibleRegion
import dev.kuml.uml.UmlParameter
import dev.kuml.uml.UmlPin
import dev.kuml.uml.UmlPinDirection
import dev.kuml.uml.UmlTypeRef
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.collections.shouldHaveSize
import io.kotest.matchers.shouldBe
import io.kotest.matchers.shouldNotBe

/** Upper bounds for the lane extent across the flow; a layout that lines the layers up side by side is far wider. */
private const val CHAIN_LANE_BREADTH = 260f
private const val BRANCH_LANE_BREADTH = 560f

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

        test("two frames side by side draw the lanes of their own partitions without a warning") {
            val d =
                diagram(
                    UmlActivity(id = "A", name = "A", partitions = listOf(part("L"))),
                    UmlActivity(id = "B", name = "B"),
                    node("n1", "A.L", owner = "A"),
                    node("n2", owner = "B"),
                )
            val f = fit(d)
            f.plans.map { it.lanes.size } shouldBe listOf(1, 0)
            f.layout.warnings.shouldBeEmpty()
        }

        test("every direction draws the lanes without a warning") {
            fun d(flow: LayoutFlow?) =
                diagram(
                    UmlActivity(id = "A", name = "X", partitions = listOf(part("L"))),
                    node("n1", "A.L"),
                    node("n2", "A.L"),
                    edge("n1", "n2"),
                    spec = flow?.let { LayoutSpec(direction = it) },
                )
            for (flow in listOf(LayoutFlow.Down, LayoutFlow.Right, LayoutFlow.Left, LayoutFlow.Up, null)) {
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
        // ── UML-0090: sub-partitions ────────────────────────────────────────────────────────

        fun subPart(
            name: String,
            parent: String? = null,
        ) = UmlActivityPartition(id = "A.$name", name = name, superPartitionId = parent?.let { "A.$it" })

        fun nestedDiagram(
            partitions: List<UmlActivityPartition>,
            vararg members: Pair<String, String>,
        ): KumlDiagram {
            val nodes = members.map { (id, p) -> node(id, "A.$p") }
            val edges = members.toList().zipWithNext().map { (a, b) -> edge(a.first, b.first) }
            return diagram(
                UmlActivity(id = "A", name = "X", partitions = partitions),
                *nodes.toTypedArray(),
                *edges.toTypedArray(),
            )
        }

        fun bottom(r: Rect) = r.origin.y + r.size.height

        fun rightOf(r: Rect) = r.origin.x + r.size.width

        val company =
            listOf(subPart("Company"), subPart("Sales", "Company"), subPart("Inside", "Sales"), subPart("Field", "Sales"), subPart("Ship"))

        val companyDiagram = nestedDiagram(company, "a" to "Inside", "b" to "Field", "c" to "Sales", "d" to "Ship")

        test("groups come first, the own column stands first and the columns of a group are adjacent") {
            val plan = fit(companyDiagram).plans.single()
            plan.lanes.map { it.id } shouldBe
                listOf("A.Company", "A.Sales", "A.Sales#own", "A.Inside", "A.Field", "A.Ship")
            plan.lanes.first { it.id == "A.Sales#own" }.title shouldBe ""
            val byId = plan.lanes.associateBy { it.id }
            val columns = listOf("A.Sales#own", "A.Inside", "A.Field", "A.Ship").map { byId.getValue(it).rect }
            for ((l, r) in columns.zipWithNext()) (kotlin.math.abs(rightOf(l) - r.origin.x) < 0.01f) shouldBe true
            val sales = byId.getValue("A.Sales").rect
            for (id in listOf("A.Sales#own", "A.Inside", "A.Field")) inside(byId.getValue(id).rect, sales) shouldBe true
            inside(sales, byId.getValue("A.Company").rect) shouldBe true
            for (lane in plan.lanes) inside(lane.rect, plan.frame) shouldBe true
        }

        test("headers are stacked without gaps: every child starts where the header of its parent ends") {
            val plan = fit(companyDiagram).plans.single()
            val byId = plan.lanes.associateBy { it.id }

            fun headerBottom(id: String) = byId.getValue(id).let { it.rect.origin.y + it.headerHeight }
            (
                kotlin.math.abs(
                    byId
                        .getValue("A.Sales")
                        .rect.origin.y - headerBottom("A.Company"),
                ) < 0.01f
            ) shouldBe true
            for (id in listOf("A.Sales#own", "A.Inside", "A.Field")) {
                (
                    kotlin.math.abs(
                        byId
                            .getValue(id)
                            .rect.origin.y - headerBottom("A.Sales"),
                    ) < 0.01f
                ) shouldBe true
            }
            // All columns end their header on the same line and share the bottom edge.
            val columns = listOf("A.Sales#own", "A.Inside", "A.Field", "A.Ship")
            columns.map { headerBottom(it) }.distinct().size shouldBe 1
            plan.lanes
                .map { bottom(it.rect) }
                .distinct()
                .size shouldBe 1
        }

        test("nodes lie in their column below the headers and the frame header stays above") {
            val f = fit(companyDiagram)
            val plan = f.plans.single()
            val byId = plan.lanes.associateBy { it.id }
            for ((n, l) in listOf("a" to "A.Inside", "b" to "A.Field", "c" to "A.Sales#own", "d" to "A.Ship")) {
                val b =
                    f.layout.nodes
                        .getValue(NodeId(n))
                        .bounds
                val lane = byId.getValue(l)
                inside(b, lane.rect) shouldBe true
                (b.origin.y >= lane.rect.origin.y + lane.headerHeight - 0.01f) shouldBe true
            }
            (plan.lanes.minOf { it.rect.origin.y } >= plan.frame.origin.y + UmlActivityFrameGeometry.HEADER_ONE_LINE - 0.01f) shouldBe
                true
            f.layout.groups.isEmpty() shouldBe true
        }

        test("a super partition with only own nodes is a plain lane with its name") {
            val plan =
                fit(
                    nestedDiagram(listOf(subPart("Sales"), subPart("Inside", "Sales"), subPart("Ship")), "c" to "Sales", "d" to "Ship"),
                ).plans.single()
            plan.lanes.map { it.id to it.title } shouldBe listOf("A.Sales" to "Sales", "A.Ship" to "Ship")
            plan.lanes.map { it.headerHeight }.toSet() shouldHaveSize 1
        }

        test("an invalid hierarchy is laid out like a flat list") {
            val cyclic = listOf(subPart("L", "R"), subPart("R", "L"))
            val flat = listOf(subPart("L"), subPart("R"))
            val a = fit(nestedDiagram(cyclic, "x" to "L", "y" to "R"))
            val b = fit(nestedDiagram(flat, "x" to "L", "y" to "R"))
            a.plans.single().lanes shouldBe b.plans.single().lanes
            a.layout.nodes shouldBe b.layout.nodes
        }

        test("a sub-partition whose ID equals that of a region keeps its band") {
            val d =
                diagram(
                    UmlActivity(
                        id = "A",
                        name = "X",
                        partitions =
                            listOf(
                                subPart("region"),
                                UmlActivityPartition(id = "A.region.x", name = "x", superPartitionId = "A.region"),
                            ),
                        regions = listOf(UmlInterruptibleRegion(id = "A.region.x", name = "x")),
                    ),
                    UmlActivityNode(
                        id = "n",
                        name = "n",
                        kind = UmlActivityNodeKind.ACTION,
                        partitionIds = listOf("A.region.x"),
                        regionIds = listOf("A.region.x"),
                    ),
                )
            fit(d)
                .plans
                .single()
                .lanes
                .map { it.id } shouldBe listOf("A.region", "A.region.x")
        }

        test("a partition named like an own column does not collide with it") {
            val partitions =
                listOf(subPart("G"), subPart("K", "G"), UmlActivityPartition(id = "A.G#own", name = "trap"))
            val plan = fit(nestedDiagram(partitions, "x" to "G", "y" to "K", "z" to "G#own")).plans.single()
            plan.lanes.map { it.id } shouldBe listOf("A.G", "A.G#own#", "A.K", "A.G#own")
        }

        // ── UML-0090: external and dimension partitions ────────────────────────────────

        fun flagged(
            external: Boolean,
            dimension: Boolean,
        ) = diagram(
            UmlActivity(
                id = "A",
                name = "X",
                partitions =
                    listOf(
                        UmlActivityPartition(id = "A.D", name = "D", isDimension = dimension, isExternal = external),
                        UmlActivityPartition(id = "A.S", name = "S", superPartitionId = "A.D"),
                        UmlActivityPartition(id = "A.O", name = "O", isExternal = external),
                    ),
            ),
            node("n1", "A.S"),
            node("n2", "A.O"),
            edge("n1", "n2"),
        )

        test("an external partition has a header 16 px higher, for a lane and for a group") {
            val plain =
                fit(flagged(external = false, dimension = false))
                    .plans
                    .single()
                    .lanes
                    .associateBy { it.id }
            val external =
                fit(flagged(external = true, dimension = false))
                    .plans
                    .single()
                    .lanes
                    .associateBy { it.id }
            external.getValue("A.D").headerHeight shouldBe plain.getValue("A.D").headerHeight + 16f
            external.getValue("A.O").headerHeight shouldBe plain.getValue("A.O").headerHeight + 32f
            external.getValue("A.O").isExternal shouldBe true
            external.getValue("A.D").isExternal shouldBe true
            external.getValue("A.S").isExternal shouldBe false
        }

        test("the bands carry dimension and sub-partition flags") {
            val bands =
                fit(flagged(external = false, dimension = true))
                    .plans
                    .single()
                    .lanes
                    .associateBy { it.id }
            bands.getValue("A.D").isDimension shouldBe true
            bands.getValue("A.D").hasSubPartitions shouldBe true
            bands.getValue("A.S").hasSubPartitions shouldBe false
            bands.getValue("A.O").isDimension shouldBe false
        }

        // ── UML-0092: the other flow directions ─────────────────────────────────────────

        val others = listOf(LayoutFlow.Right, LayoutFlow.Left, LayoutFlow.Up)

        fun horizontal(flow: LayoutFlow) = flow == LayoutFlow.Right || flow == LayoutFlow.Left

        fun KumlDiagram.flowing(flow: LayoutFlow) = copy(layout = LayoutSpec(direction = flow))

        fun box(
            f: UmlActivityFrameGeometry.FitGrouped,
            id: String,
        ) = f.layout.nodes
            .getValue(NodeId(id))
            .bounds

        fun centreY(r: Rect) = r.origin.y + r.size.height / 2f

        /** Position along the flow, growing in flow direction. */
        fun along(
            r: Rect,
            flow: LayoutFlow,
        ) = when (flow) {
            LayoutFlow.Right -> centreX(r)
            LayoutFlow.Left -> -centreX(r)
            LayoutFlow.Up -> -centreY(r)
            LayoutFlow.Down -> centreY(r)
        }

        fun points(r: EdgeRoute): List<Point> =
            when (r) {
                is EdgeRoute.Direct -> listOf(r.source, r.target)
                is EdgeRoute.OrthogonalRounded -> listOf(r.source) + r.waypoints + listOf(r.target)
                is EdgeRoute.TreeRounded -> listOf(r.source) + r.waypoints + listOf(r.target)
                is EdgeRoute.Bezier -> listOf(r.source) + r.controlPoints + listOf(r.target)
            }

        fun onBorder(
            p: Point,
            r: Rect,
        ): Boolean {
            val right = r.origin.x + r.size.width
            val low = r.origin.y + r.size.height
            val within = p.x >= r.origin.x - 0.6f && p.x <= right + 0.6f && p.y >= r.origin.y - 0.6f && p.y <= low + 0.6f
            val edge =
                minOf(
                    kotlin.math.abs(p.x - r.origin.x),
                    kotlin.math.abs(p.x - right),
                    kotlin.math.abs(p.y - r.origin.y),
                    kotlin.math.abs(p.y - low),
                )
            return within && edge <= 0.6f
        }

        fun allFinite(f: UmlActivityFrameGeometry.FitGrouped) {
            val rects =
                f.layout.nodes.values
                    .map { it.bounds } + f.plans.flatMap { p -> listOf(p.frame) + p.lanes.map { it.rect } }
            for (r in rects) {
                listOf(r.origin.x, r.origin.y, r.size.width, r.size.height).all { it.isFinite() && it >= 0f } shouldBe true
            }
            f.layout.edges.values
                .flatMap { points(it) }
                .all { it.x.isFinite() && it.y.isFinite() && it.x >= 0f && it.y >= 0f } shouldBe true
        }

        for (flow in others) {
            test("$flow: the lanes are disjoint, in declaration order, equally wide and hold their nodes") {
                val f = fit(threeLanes.flowing(flow))
                val plan = f.plans.single()
                plan.lanes.map { it.id } shouldBe listOf("A.Customer", "A.Shop", "A.Warehouse")
                val orientation =
                    if (horizontal(flow)) {
                        UmlActivityFrameGeometry.LaneOrientation.ROW
                    } else {
                        UmlActivityFrameGeometry.LaneOrientation.COLUMN
                    }
                plan.lanes.map { it.orientation }.toSet() shouldBe setOf(orientation)
                for ((l, r) in plan.lanes.zipWithNext()) {
                    if (horizontal(flow)) {
                        (l.rect.origin.y + l.rect.size.height <= r.rect.origin.y + 0.01f) shouldBe true
                        r.rect.size.width shouldBe l.rect.size.width
                        r.rect.origin.x shouldBe l.rect.origin.x
                    } else {
                        (l.rect.origin.x + l.rect.size.width <= r.rect.origin.x + 0.01f) shouldBe true
                        r.rect.size.height shouldBe l.rect.size.height
                        r.rect.origin.y shouldBe l.rect.origin.y
                    }
                }
                val laneOf = mapOf("start" to 0, "order" to 0, "check" to 1, "pack" to 2, "reject" to 1, "end" to 2)
                for ((n, i) in laneOf) {
                    val lane = plan.lanes[i]
                    inside(box(f, n), lane.rect) shouldBe true
                    // behind the header: left of the row, on top of the column
                    if (horizontal(flow)) {
                        (box(f, n).origin.x >= lane.rect.origin.x + lane.headerHeight - 0.01f) shouldBe true
                    } else {
                        (box(f, n).origin.y >= lane.rect.origin.y + lane.headerHeight - 0.01f) shouldBe true
                    }
                }
                for (lane in plan.lanes) inside(lane.rect, plan.frame) shouldBe true
                // the node without a partition lies behind all lanes
                val stray = box(f, "stray")
                if (horizontal(flow)) {
                    (stray.origin.y >= plan.lanes.maxOf { it.rect.origin.y + it.rect.size.height } - 0.01f) shouldBe true
                } else {
                    (stray.origin.x >= plan.lanes.maxOf { it.rect.origin.x + it.rect.size.width } - 0.01f) shouldBe true
                }
                inside(stray, plan.frame) shouldBe true
                f.layout.groups.isEmpty() shouldBe true
                f.layout.warnings.shouldBeEmpty()
                allFinite(f)
            }

            test("$flow: the flow is monotone and every route starts and ends on the border of its nodes") {
                val d = threeLanes.flowing(flow)
                val f = fit(d)
                for (e in d.elements.filterIsInstance<UmlActivityEdge>()) {
                    (along(box(f, e.targetId), flow) > along(box(f, e.sourceId), flow)) shouldBe true
                    val route = f.layout.edges.getValue(dev.kuml.layout.EdgeId(e.id))
                    onBorder(route.source, box(f, e.sourceId)) shouldBe true
                    onBorder(route.target, box(f, e.targetId)) shouldBe true
                }
                val again = fit(d)
                again.plans shouldBe f.plans
                again.layout.edges shouldBe f.layout.edges
            }

            test("$flow: group bands are nested outside their lanes and headers stack") {
                val plan = fit(companyDiagram.flowing(flow)).plans.single()
                val byId = plan.lanes.associateBy { it.id }
                val columns = listOf("A.Sales#own", "A.Inside", "A.Field", "A.Ship")

                fun headerStart(id: String) = byId.getValue(id).rect.let { if (horizontal(flow)) it.origin.x else it.origin.y }

                fun headerEnd(id: String) = headerStart(id) + byId.getValue(id).headerHeight
                for (id in listOf("A.Sales#own", "A.Inside", "A.Field")) {
                    inside(byId.getValue(id).rect, byId.getValue("A.Sales").rect) shouldBe true
                    (kotlin.math.abs(headerStart(id) - headerEnd("A.Sales")) < 0.01f) shouldBe true
                }
                inside(byId.getValue("A.Sales").rect, byId.getValue("A.Company").rect) shouldBe true
                (kotlin.math.abs(headerStart("A.Sales") - headerEnd("A.Company")) < 0.01f) shouldBe true
                columns.map { headerEnd(it) }.distinct().size shouldBe 1
                for (lane in plan.lanes) inside(lane.rect, plan.frame) shouldBe true
            }

            test("$flow: a back edge stays inside its lane") {
                val d =
                    diagram(
                        UmlActivity(id = "A", name = "X", partitions = listOf(part("L"), part("M"))),
                        node("n1", "A.L"),
                        node("n2", "A.L"),
                        node("n3", "A.M"),
                        edge("n1", "n2"),
                        edge("n2", "n3"),
                        edge("n2", "n1"),
                        spec = LayoutSpec(direction = flow),
                    )
                val f = fit(d)
                val lane =
                    f.plans
                        .single()
                        .lanes
                        .first()
                        .rect
                for (p in points(f.layout.edges.getValue(dev.kuml.layout.EdgeId("n2-n1")))) {
                    inside(Rect(origin = p, size = Size(width = 0f, height = 0f)), lane) shouldBe true
                }
                allFinite(f)
            }

            test("$flow: a parameter node keeps its size on the frame edge, frames stay inside the activity") {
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
                            regions = listOf(UmlInterruptibleRegion(id = "A.region.r", name = "r")),
                        ),
                        node("A.p", kind = UmlActivityNodeKind.ACTIVITY_PARAMETER, parameterId = "A.p"),
                        UmlActivityNode(
                            id = "n1",
                            name = "n1",
                            kind = UmlActivityNodeKind.ACTION,
                            partitionIds = listOf("A.L"),
                            regionIds = listOf("A.region.r"),
                        ),
                        node("n2", "A.L"),
                        edge("A.p", "n1"),
                        edge("n1", "n2"),
                        spec = LayoutSpec(direction = flow),
                    )
                val f = fit(d)
                val plan = f.plans.single()
                val p = box(f, "A.p")
                p.size shouldBe
                    raw(d)
                        .nodes
                        .getValue(NodeId("A.p"))
                        .bounds.size
                centreX(p) shouldBe plan.frame.origin.x
                inside(plan.regions.single().rect, plan.frame) shouldBe true
            }

            test("$flow: hostile input stays bounded") {
                val parts = (1..40).map { part("P$it") }
                val ids = parts.map { it.id }
                val nodes = (1..60).map { i -> node("n$i", *ids.drop(i % 30).take(12).toTypedArray()) }
                val edges =
                    (1 until 60).map { edge("n$it", "n${it + 1}", guard = "g".repeat(5000)) } + edge("n60", "n1") + edge("n3", "n3")
                val d =
                    diagram(
                        UmlActivity(id = "A", name = "X", partitions = parts + parts.first()),
                        *nodes.toTypedArray(),
                        *edges.toTypedArray(),
                        spec = LayoutSpec(direction = flow),
                    )
                val f = fit(d)
                (
                    f.plans
                        .single()
                        .lanes.size <= UmlActivity.MAX_PARTITIONS
                ) shouldBe true
                f.layout.nodes.keys.size shouldBe 60
                f.layout.edges.values
                    .flatMap { points(it) }
                    .all { it.x.isFinite() && it.y.isFinite() } shouldBe true
            }
        }

        test("Right and Left: pin labels get room along the flow") {
            val pins =
                listOf(
                    UmlPin(id = "n2.i", name = "in", direction = UmlPinDirection.IN),
                    UmlPin(id = "n2.o", name = "out", direction = UmlPinDirection.OUT),
                )
            val d =
                diagram(
                    UmlActivity(id = "A", name = "X", partitions = listOf(part("L"))),
                    node("n1", "A.L"),
                    node("n2", "A.L", pins = pins),
                    node("n3", "A.L"),
                    edge("n1", "n2"),
                    edge("n2", "n3"),
                )
            val r = fit(d.flowing(LayoutFlow.Right))
            val n1 = box(r, "n1")
            val n2 = box(r, "n2")
            val n3 = box(r, "n3")
            (n2.origin.x - (n1.origin.x + n1.size.width) >= ACT_PIN_LABEL_ROOM) shouldBe true
            (n3.origin.x - (n2.origin.x + n2.size.width) >= ACT_PIN_LABEL_ROOM) shouldBe true
            val l = fit(d.flowing(LayoutFlow.Left))
            // IN pins stay on the left side of the node: room there, towards the successor.
            (box(l, "n2").origin.x - (box(l, "n3").origin.x + box(l, "n3").size.width) >= ACT_PIN_LABEL_ROOM) shouldBe true
            (box(l, "n1").origin.x - (box(l, "n2").origin.x + box(l, "n2").size.width) >= ACT_PIN_LABEL_ROOM) shouldBe true
        }

        test("Right and Left: a long guard fits between the two nodes") {
            val d =
                diagram(
                    UmlActivity(id = "A", name = "X", partitions = listOf(part("L"))),
                    node("n1", "A.L"),
                    node("n2", "A.L"),
                    edge("n1", "n2", guard = "approved by all"),
                )
            val needed = "[approved by all]".length * 6.2f
            val r = fit(d.flowing(LayoutFlow.Right))
            (box(r, "n2").origin.x - (box(r, "n1").origin.x + box(r, "n1").size.width) >= needed) shouldBe true
            val l = fit(d.flowing(LayoutFlow.Left))
            (box(l, "n1").origin.x - (box(l, "n2").origin.x + box(l, "n2").size.width) >= needed) shouldBe true
        }

        test("fork and join bars stand across the flow") {
            val d =
                diagram(
                    UmlActivity(id = "A", name = "X", partitions = listOf(part("L"), part("M"))),
                    node("f", "A.L", kind = UmlActivityNodeKind.FORK),
                    node("a", "A.L"),
                    node("b", "A.M"),
                    node("j", "A.M", kind = UmlActivityNodeKind.JOIN),
                    edge("f", "a"),
                    edge("f", "b"),
                    edge("a", "j"),
                    edge("b", "j", guard = "a long guard"),
                )
            for (flow in listOf(LayoutFlow.Right, LayoutFlow.Left)) {
                val f = fit(d.flowing(flow))
                for (bar in listOf("f", "j")) {
                    box(f, bar).size shouldBe Size(width = 12f, height = 120f)
                }
                for (e in d.elements.filterIsInstance<UmlActivityEdge>()) {
                    val route = f.layout.edges.getValue(dev.kuml.layout.EdgeId(e.id))
                    onBorder(route.source, box(f, e.sourceId)) shouldBe true
                    onBorder(route.target, box(f, e.targetId)) shouldBe true
                }
            }
            for (flow in listOf(LayoutFlow.Down, LayoutFlow.Up)) {
                box(fit(d.flowing(flow)), "f").size shouldBe Size(width = 120f, height = 12f)
            }
        }

        test("nested frames with partitions warn with the text of the frame limit, in every direction") {
            val d =
                diagram(
                    UmlActivity(id = "A", name = "A", partitions = listOf(part("L"))),
                    UmlActivity(id = "B", name = "B", ownerActivityId = "A"),
                    node("n1", "A.L", owner = "A"),
                    node("n2", owner = "B"),
                )
            for (flow in listOf(LayoutFlow.Down, LayoutFlow.Right, LayoutFlow.Left, LayoutFlow.Up)) {
                val f = fit(d.copy(layout = LayoutSpec(direction = flow)))
                f.plans.all { it.lanes.isEmpty() } shouldBe true
                f.layout.warnings.map { it.code } shouldBe listOf(LayoutCodes.ACTIVITY_PARTITIONS_NOT_DRAWN)
                f.layout.warnings
                    .single()
                    .message shouldBe
                    "activity partitions are not drawn: swimlanes need activity frames side by side " +
                    "(nested frames, flows between frames or other elements in the diagram are not supported)"
            }
        }

        // ── UML-0092: frames and expansion cells in swimlanes ──────────────────────────

        fun frameNode(
            id: String,
            parent: String? = null,
            expansion: Boolean = false,
            structured: Boolean = expansion,
            regions: List<String> = emptyList(),
        ) = UmlActivityNode(
            id = id,
            name = id,
            kind = UmlActivityNodeKind.ACTION,
            partitionIds = listOf("A.L"),
            isStructured = structured,
            parentNodeId = parent,
            regionIds = regions,
            expansionMode = if (expansion) UmlExpansionKind.PARALLEL else null,
            expansionNodes =
                if (expansion) {
                    listOf(
                        UmlExpansionNode(id = "$id.in", name = "in", direction = UmlPinDirection.IN),
                        UmlExpansionNode(id = "$id.out", name = "out", direction = UmlPinDirection.OUT),
                    )
                } else {
                    emptyList()
                },
        )

        fun framedFit(d: KumlDiagram) =
            UmlActivityFrameGeometry.fitAuto(
                layout = raw(d),
                elements = d.elements,
                padding = 0f,
                frameInsetPx = 0f,
                layoutSpec = d.layout,
                expansionSnapFlow =
                    when (d.layout?.direction) {
                        LayoutFlow.Up -> LayoutDirection.BottomToTop
                        LayoutFlow.Right -> LayoutDirection.LeftToRight
                        LayoutFlow.Left -> LayoutDirection.RightToLeft
                        else -> LayoutDirection.TopToBottom
                    },
            )!!

        fun overlaps(
            a: Rect,
            b: Rect,
        ) = a.origin.x < b.origin.x + b.size.width - 0.01f &&
            b.origin.x < a.origin.x + a.size.width - 0.01f &&
            a.origin.y < b.origin.y + b.size.height - 0.01f &&
            b.origin.y < a.origin.y + a.size.height - 0.01f

        /** Every frame lies in its lane behind the header; frames and cells keep off foreign nodes and each other. */
        fun assertFramesClean(
            f: UmlActivityFrameGeometry.FitGrouped,
            flow: LayoutFlow,
            content: Map<String, Set<String>>,
            nested: Set<Pair<String, String>> = emptySet(),
        ) {
            val plan = f.plans.single()
            val lane = plan.lanes.single()
            val frames =
                plan.structured.associate { it.id to it.rect } + plan.regions.associate { it.id to it.rect }
            frames.keys shouldBe content.keys
            val body =
                if (horizontal(flow)) {
                    Rect(
                        origin = Point(x = lane.rect.origin.x + lane.headerHeight, y = lane.rect.origin.y),
                        size = Size(width = lane.rect.size.width - lane.headerHeight, height = lane.rect.size.height),
                    )
                } else {
                    Rect(
                        origin = Point(x = lane.rect.origin.x, y = lane.rect.origin.y + lane.headerHeight),
                        size = Size(width = lane.rect.size.width, height = lane.rect.size.height - lane.headerHeight),
                    )
                }
            inside(lane.rect, plan.frame) shouldBe true
            for ((id, rect) in frames) {
                (id to inside(rect, body)) shouldBe (id to true)
                for ((nodeId, layout) in f.layout.nodes) {
                    val n = nodeId.value
                    if (n == id || n in content.getValue(id) || n in frames.keys) continue
                    Triple(id, n, overlaps(rect, layout.bounds)) shouldBe Triple(id, n, false)
                }
                for ((other, otherRect) in frames) {
                    if (other <= id || (id to other) in nested || (other to id) in nested) continue
                    Triple(id, other, overlaps(rect, otherRect)) shouldBe Triple(id, other, false)
                }
            }
            for (band in plan.structured) {
                for (glyph in band.expansion) {
                    inside(glyph.rect, body) shouldBe true
                    for ((nodeId, layout) in f.layout.nodes) {
                        val n = nodeId.value
                        if (n == band.id || n in content.getValue(band.id)) continue
                        Triple(glyph.id, n, overlaps(glyph.rect, layout.bounds)) shouldBe Triple(glyph.id, n, false)
                    }
                }
            }
            f.layout.warnings.shouldBeEmpty()
        }

        for (flow in LayoutFlow.entries) {
            test("$flow: an expansion region and an interruptible region keep off their neighbours in a lane") {
                val d =
                    diagram(
                        UmlActivity(
                            id = "A",
                            name = "X",
                            partitions = listOf(part("L")),
                            regions = listOf(UmlInterruptibleRegion(id = "A.region.cancel", name = "Cancel")),
                        ),
                        node("a", "A.L"),
                        frameNode("each", expansion = true),
                        frameNode("check", parent = "each"),
                        frameNode("ship", regions = listOf("A.region.cancel")),
                        UmlActivityEdge(
                            id = "a-each",
                            sourceId = "a",
                            targetId = "each",
                            targetPinId = "each.in",
                            guard = "stock available",
                        ),
                        UmlActivityEdge(id = "each-ship", sourceId = "each", targetId = "ship", sourcePinId = "each.out"),
                        spec = LayoutSpec(direction = flow),
                    )
                val f = framedFit(d)
                f.plans
                    .single()
                    .structured
                    .single()
                    .expansion shouldHaveSize 2
                assertFramesClean(f, flow, content = mapOf("each" to setOf("check"), "A.region.cancel" to setOf("ship")))
                // the flow still reaches the border of the node behind the expansion region
                onBorder(
                    f.layout.edges
                        .getValue(dev.kuml.layout.EdgeId("each-ship"))
                        .target,
                    box(f, "ship"),
                ) shouldBe true
            }

            test("$flow: nested structured nodes fit their lane and keep off their neighbours") {
                val d =
                    diagram(
                        UmlActivity(id = "A", name = "X", partitions = listOf(part("L"))),
                        node("a", "A.L"),
                        frameNode("outer", structured = true),
                        frameNode("inner", parent = "outer", structured = true),
                        frameNode("c1", parent = "inner"),
                        frameNode("c2", parent = "inner"),
                        node("z", "A.L"),
                        edge("a", "outer"),
                        edge("c1", "c2"),
                        edge("outer", "z"),
                        spec = LayoutSpec(direction = flow),
                    )
                assertFramesClean(
                    framedFit(d),
                    flow,
                    content = mapOf("outer" to setOf("inner", "c1", "c2"), "inner" to setOf("c1", "c2")),
                    nested = setOf("outer" to "inner"),
                )
            }
        }

        for (flow in LayoutFlow.entries) {
            for (region in listOf(false, true)) {
                val kind = if (region) "an interruptible region" else "a structured node"
                test("$flow: a branch beside $kind in the same lane is moved out of the frame") {
                    val regions = if (region) listOf("A.region.g") else emptyList()
                    val owner = if (region) null else "grouped"
                    val d =
                        diagram(
                            UmlActivity(
                                id = "A",
                                name = "X",
                                partitions = listOf(part("L")),
                                regions = if (region) listOf(UmlInterruptibleRegion(id = "A.region.g", name = "Grouped")) else emptyList(),
                            ),
                            node("dec", "A.L", kind = UmlActivityNodeKind.DECISION),
                            *listOfNotNull(if (region) null else frameNode("grouped", structured = true)).toTypedArray(),
                            frameNode("c1", parent = owner, regions = regions),
                            frameNode("c2", parent = owner, regions = regions),
                            node("side", "A.L"),
                            node("other", "A.L"),
                            edge("dec", "c1"),
                            edge("c1", "c2"),
                            edge("dec", "side"),
                            edge("dec", "other"),
                            spec = LayoutSpec(direction = flow),
                        )
                    val frame = if (region) "A.region.g" else "grouped"
                    assertFramesClean(framedFit(d), flow, content = mapOf(frame to setOf("c1", "c2")))
                }
            }

            test("$flow: two frames on the two branches of a decision keep off each other") {
                val d =
                    diagram(
                        UmlActivity(id = "A", name = "X", partitions = listOf(part("L"))),
                        node("dec", "A.L", kind = UmlActivityNodeKind.DECISION),
                        frameNode("left", structured = true),
                        frameNode("right", structured = true),
                        frameNode("l1", parent = "left"),
                        frameNode("l2", parent = "left"),
                        frameNode("r1", parent = "right"),
                        frameNode("r2", parent = "right"),
                        edge("dec", "l1"),
                        edge("l1", "l2"),
                        edge("dec", "r1"),
                        edge("r1", "r2"),
                        spec = LayoutSpec(direction = flow),
                    )
                assertFramesClean(framedFit(d), flow, content = mapOf("left" to setOf("l1", "l2"), "right" to setOf("r1", "r2")))
            }
        }

        /** Extent of the single lane across the flow. */
        fun laneBreadth(
            f: UmlActivityFrameGeometry.FitGrouped,
            flow: LayoutFlow,
        ): Float {
            val rect =
                f.plans
                    .single()
                    .lanes
                    .single()
                    .rect
            return if (horizontal(flow)) rect.size.height else rect.size.width
        }

        // Overlap checks alone also pass when everything is lined up side by side, so pin the compactness as well.
        for (flow in LayoutFlow.entries) {
            test("$flow: a linear chain through a frame stays in one straight line") {
                val d =
                    diagram(
                        UmlActivity(id = "A", name = "X", partitions = listOf(part("L"))),
                        node("dec", "A.L", kind = UmlActivityNodeKind.DECISION),
                        frameNode("grouped", structured = true),
                        frameNode("c1", parent = "grouped"),
                        frameNode("c2", parent = "grouped"),
                        node("z", "A.L"),
                        edge("dec", "c1"),
                        edge("c1", "c2"),
                        edge("c2", "z"),
                        spec = LayoutSpec(direction = flow),
                    )
                val f = framedFit(d)
                assertFramesClean(f, flow, content = mapOf("grouped" to setOf("c1", "c2")))
                val centres =
                    listOf("dec", "c1", "c2", "z").map {
                        if (horizontal(flow)) centreY(box(f, it)) else centreX(box(f, it))
                    }
                (centres.max() - centres.min() <= 1f) shouldBe true
                (laneBreadth(f, flow) <= CHAIN_LANE_BREADTH) shouldBe true
            }

            test("$flow: a branch beside a frame keeps the lane narrow") {
                val d =
                    diagram(
                        UmlActivity(id = "A", name = "X", partitions = listOf(part("L"))),
                        node("dec", "A.L", kind = UmlActivityNodeKind.DECISION),
                        frameNode("grouped", structured = true),
                        frameNode("c1", parent = "grouped"),
                        frameNode("c2", parent = "grouped"),
                        node("side", "A.L"),
                        edge("dec", "c1"),
                        edge("c1", "c2"),
                        edge("dec", "side"),
                        spec = LayoutSpec(direction = flow),
                    )
                val f = framedFit(d)
                assertFramesClean(f, flow, content = mapOf("grouped" to setOf("c1", "c2")))
                (laneBreadth(f, flow) <= BRANCH_LANE_BREADTH) shouldBe true
            }
        }

        test("Right and Left: a back edge and a self loop reserve no label room in front of their target") {
            fun gap(
                flow: LayoutFlow,
                vararg extra: UmlActivityEdge,
            ): Float {
                val d =
                    diagram(
                        UmlActivity(id = "A", name = "X", partitions = listOf(part("L"))),
                        node("n1", "A.L"),
                        node("n2", "A.L"),
                        node("n3", "A.L"),
                        edge("n1", "n2"),
                        edge("n2", "n3"),
                        *extra,
                    )
                val f = fit(d.flowing(flow))
                val a = box(f, "n1")
                val b = box(f, "n2")
                return if (flow == LayoutFlow.Right) b.origin.x - (a.origin.x + a.size.width) else a.origin.x - (b.origin.x + b.size.width)
            }
            for (flow in listOf(LayoutFlow.Right, LayoutFlow.Left)) {
                gap(flow, edge("n3", "n2", guard = "rework needed because of errors")) shouldBe gap(flow, edge("n3", "n2"))
                gap(flow, edge("n2", "n2", guard = "rework needed because of errors")) shouldBe gap(flow, edge("n2", "n2"))
            }
        }
    })
