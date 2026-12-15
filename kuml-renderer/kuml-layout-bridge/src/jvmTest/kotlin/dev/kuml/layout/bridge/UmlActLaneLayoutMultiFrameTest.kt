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
import dev.kuml.uml.UmlComment
import dev.kuml.uml.UmlInterruptibleRegion
import dev.kuml.uml.UmlParameter
import dev.kuml.uml.UmlTypeRef
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.collections.shouldHaveSize
import io.kotest.matchers.floats.shouldBeGreaterThanOrEqual
import io.kotest.matchers.shouldBe

/** UML-0092: several activity frames side by side each get their own swimlanes. */
class UmlActLaneLayoutMultiFrameTest :
    FunSpec({
        fun node(
            id: String,
            owner: String,
            partition: String? = null,
            kind: UmlActivityNodeKind = UmlActivityNodeKind.ACTION,
            parameterId: String? = null,
            regions: List<String> = emptyList(),
            structured: Boolean = false,
            parent: String? = null,
        ) = UmlActivityNode(
            id = id,
            name = id,
            kind = kind,
            partitionIds = listOfNotNull(partition),
            ownerActivityId = owner,
            parameterId = parameterId,
            regionIds = regions,
            isStructured = structured,
            parentNodeId = parent,
        )

        fun edge(
            a: String,
            b: String,
        ) = UmlActivityEdge(id = "$a-$b", sourceId = a, targetId = b)

        fun parameter(id: String) = UmlParameter(id = id, name = "in", type = UmlTypeRef(name = "Order"), direction = ParameterDirection.IN)

        fun part(
            id: String,
            name: String,
            parent: String? = null,
        ) = UmlActivityPartition(id = id, name = name, superPartitionId = parent)

        val order =
            UmlActivity(
                id = "A",
                name = "Bestellung",
                parameters = listOf(parameter("A.p")),
                partitions = listOf(part("K", "Kunde"), part("V", "Vertrieb"), part("V1", "Innendienst", "V")),
            )

        fun shipping(partitions: Boolean = true) =
            UmlActivity(
                id = "B",
                name = "Versand",
                parameters = listOf(parameter("B.p")),
                partitions = if (partitions) listOf(part("K2", "Kunde"), part("L", "Lager")) else emptyList(),
            )

        fun orderNodes() =
            listOf<KumlElement>(
                node("ap", "A", kind = UmlActivityNodeKind.ACTIVITY_PARAMETER, parameterId = "A.p"),
                node("a0", "A", "K", kind = UmlActivityNodeKind.INITIAL),
                node("a1", "A", "K"),
                node("a2", "A", "V"),
                node("a3", "A", "V1"),
                node("a4", "A", "V1", kind = UmlActivityNodeKind.ACTIVITY_FINAL),
                edge("ap", "a1"),
                edge("a0", "a1"),
                edge("a1", "a2"),
                edge("a2", "a3"),
                edge("a3", "a4"),
            )

        fun shippingNodes(partitions: Boolean = true) =
            listOf<KumlElement>(
                node("bp", "B", kind = UmlActivityNodeKind.ACTIVITY_PARAMETER, parameterId = "B.p"),
                node("b0", "B", "K2".takeIf { partitions }, kind = UmlActivityNodeKind.INITIAL),
                node("b1", "B", "K2".takeIf { partitions }),
                node("b2", "B", "L".takeIf { partitions }),
                node("b3", "B", "L".takeIf { partitions }, kind = UmlActivityNodeKind.ACTIVITY_FINAL),
                edge("bp", "b1"),
                edge("b0", "b1"),
                edge("b1", "b2"),
                edge("b2", "b3"),
            )

        fun elements() = listOf<KumlElement>(order) + orderNodes() + shipping() + shippingNodes()

        fun diagram(
            elements: List<KumlElement>,
            flow: LayoutFlow,
        ) = KumlDiagram(name = "D", type = DiagramType.ACTIVITY, elements = elements, layout = LayoutSpec(direction = flow))

        fun raw(d: KumlDiagram): LayoutResult =
            LayoutSpecRunner
                .layout(
                    engine = ElkLayoutEngine(),
                    graph = UmlLayoutBridge.toLayoutGraph(diagram = d),
                    hints = LayoutHints.DEFAULT,
                    spec = d.layout,
                    kind = SpecDiagramKind.UML_ACTIVITY,
                ).result

        fun fit(d: KumlDiagram) =
            UmlActivityFrameGeometry.fitAuto(
                layout = raw(d),
                elements = d.elements,
                padding = 0f,
                frameInsetPx = 0f,
                layoutSpec = d.layout,
            )!!

        fun Rect.right() = origin.x + size.width

        fun Rect.bottom() = origin.y + size.height

        fun contains(
            outer: Rect,
            p: Point,
        ) = p.x >= outer.origin.x - 0.5f && p.x <= outer.right() + 0.5f && p.y >= outer.origin.y - 0.5f && p.y <= outer.bottom() + 0.5f

        fun contains(
            outer: Rect,
            r: Rect,
        ) = contains(outer, r.origin) && contains(outer, Point(x = r.right(), y = r.bottom()))

        fun points(route: EdgeRoute): List<Point> =
            listOf(route.source, route.target) +
                when (route) {
                    is EdgeRoute.Direct -> emptyList()
                    is EdgeRoute.OrthogonalRounded -> route.waypoints
                    is EdgeRoute.TreeRounded -> route.waypoints
                    is EdgeRoute.Bezier -> route.controlPoints
                }

        fun horizontal(flow: LayoutFlow) = flow == LayoutFlow.Down || flow == LayoutFlow.Up

        /** Frames, lanes, parameter nodes and routes of [ids] (node IDs of one activity). */
        fun hullOf(
            f: UmlActivityFrameGeometry.FitGrouped,
            plan: UmlActivityFrameGeometry.Plan,
            ids: List<String>,
        ): Rect {
            val rects =
                listOf(plan.frame) + plan.lanes.map { it.rect } +
                    ids.mapNotNull { f.layout.nodes[NodeId(it)]?.bounds }
            val l = rects.minOf { it.origin.x }
            val t = rects.minOf { it.origin.y }
            val size =
                dev.kuml.layout.Size(
                    width = rects.maxOf { it.right() } - l,
                    height = rects.maxOf { it.bottom() } - t,
                )
            return Rect(origin = Point(x = l, y = t), size = size)
        }

        for (flow in listOf(LayoutFlow.Down, LayoutFlow.Up, LayoutFlow.Right, LayoutFlow.Left)) {
            test("$flow: each frame has its own lanes and the frames stand side by side") {
                val els = elements()
                val d = diagram(els, flow)
                val f = fit(d)
                f.layout.warnings
                    .map { it.code }
                    .filter { it == LayoutCodes.ACTIVITY_PARTITIONS_NOT_DRAWN }
                    .shouldBeEmpty()
                f.plans.map { it.activity.id } shouldBe listOf("A", "B")
                f.plans.all { it.lanes.isNotEmpty() } shouldBe true
                val (a, b) = f.plans

                val idsA = orderNodes().filterIsInstance<UmlActivityNode>().map { it.id }
                val idsB = shippingNodes().filterIsInstance<UmlActivityNode>().map { it.id }
                val ha = hullOf(f, a, idsA)
                val hb = hullOf(f, b, idsB)
                val gap = if (horizontal(flow)) hb.origin.x - ha.right() else hb.origin.y - ha.bottom()
                gap shouldBeGreaterThanOrEqual UmlActivityFrameGeometry.FRAME_GAP - 0.5f
                if (horizontal(flow)) a.frame.origin.y shouldBe b.frame.origin.y else a.frame.origin.x shouldBe b.frame.origin.x

                for (plan in f.plans) {
                    val own = els.filterIsInstance<UmlActivityNode>().filter { it.ownerActivityId == plan.activity.id }
                    for (n in own) {
                        val bounds =
                            f.layout.nodes
                                .getValue(NodeId(n.id))
                                .bounds
                        if (n.kind == UmlActivityNodeKind.ACTIVITY_PARAMETER) {
                            val cx = bounds.origin.x + bounds.size.width / 2f
                            val onEdge =
                                kotlin.math.abs(cx - plan.frame.origin.x) < 0.5f || kotlin.math.abs(cx - plan.frame.right()) < 0.5f
                            onEdge shouldBe true
                        } else {
                            contains(plan.frame, bounds) shouldBe true
                            val laneId = "${plan.activity.id}::${n.partitionIds.first()}"
                            val lane =
                                plan.lanes.firstOrNull { it.id == laneId && !it.hasSubPartitions }
                                    ?: plan.lanes.first { it.id == "$laneId#own" }
                            contains(lane.rect, bounds) shouldBe true
                        }
                    }
                    val ownIds = own.map { it.id }.toSet()
                    for (e in els.filterIsInstance<UmlActivityEdge>().filter { it.sourceId in ownIds }) {
                        val route = f.layout.edges.getValue(dev.kuml.layout.EdgeId(e.id))
                        points(route).all { contains(plan.frame, it) } shouldBe true
                    }
                }

                for (r in listOf(ha, hb)) {
                    r.origin.x shouldBeGreaterThanOrEqual 0f
                    r.origin.y shouldBeGreaterThanOrEqual 0f
                    (r.right() <= f.layout.canvas.width) shouldBe true
                    (r.bottom() <= f.layout.canvas.height) shouldBe true
                }
                val laneIds = f.plans.flatMap { p -> p.lanes.map { it.id } }
                laneIds.toSet() shouldHaveSize laneIds.size
                f.layout.groups.keys
                    .filter { it.value in setOf("K", "V", "V1", "K2", "L", "V#own") }
                    .shouldBeEmpty()

                val again = fit(d)
                again.layout shouldBe f.layout
                again.plans shouldBe f.plans
            }

            test("$flow: the first frame keeps the lanes of a diagram with that activity alone") {
                val both = fit(diagram(elements(), flow)).plans.first()
                val alone = fit(diagram(listOf<KumlElement>(order) + orderNodes(), flow)).plans.single()

                fun relative(p: UmlActivityFrameGeometry.Plan) =
                    p.lanes.map {
                        Triple(
                            it.id.substringAfter("::"),
                            kotlin.math.round(it.rect.origin.x - p.frame.origin.x) to
                                kotlin.math.round(it.rect.origin.y - p.frame.origin.y),
                            kotlin.math.round(it.rect.size.width) to kotlin.math.round(it.rect.size.height),
                        )
                    }
                relative(both) shouldBe relative(alone)
                both.frame.size shouldBe alone.frame.size
            }

            test("$flow: a frame without partitions stands beside a frame with lanes") {
                val els = listOf<KumlElement>(order) + orderNodes() + shipping(partitions = false) + shippingNodes(partitions = false)
                val f = fit(diagram(els, flow))
                f.layout.warnings.shouldBeEmpty()
                val (a, b) = f.plans
                a.lanes.isEmpty() shouldBe false
                b.lanes.shouldBeEmpty()
                val gap =
                    if (horizontal(flow)) b.frame.origin.x - a.frame.right() else b.frame.origin.y - a.frame.bottom()
                (gap > 0f) shouldBe true
            }

            test("$flow: a region and a structured node of the second frame move with it") {
                val activity = shipping().copy(regions = listOf(UmlInterruptibleRegion(id = "B.r", name = "Abbruch")))
                val els =
                    listOf<KumlElement>(order) + orderNodes() + activity +
                        listOf(
                            node("s", "B", structured = true),
                            node("s1", "B", "K2", parent = "s"),
                            node("r1", "B", "L", regions = listOf("B.r")),
                            edge("s1", "r1"),
                        )
                val f = fit(diagram(els, flow))
                val (a, b) = f.plans
                (b.regions.isNotEmpty() && b.structured.isNotEmpty()) shouldBe true
                a.regions.shouldBeEmpty()
                a.structured.shouldBeEmpty()
                b.regions.all { contains(b.frame, it.rect) } shouldBe true
                b.structured.all { contains(b.frame, it.rect) } shouldBe true
            }
        }

        val unsupported: Map<String, () -> List<KumlElement>> =
            mapOf(
                "a nested frame" to {
                    listOf<KumlElement>(order) + orderNodes() + shipping().copy(ownerActivityId = "A") + shippingNodes()
                },
                "a flow between two frames" to { elements() + edge("a2", "b2") },
                "a comment" to { elements() + UmlComment(id = "c", body = "note") },
                "a node without a frame" to {
                    elements() + UmlActivityNode(id = "x", name = "x", kind = UmlActivityNodeKind.ACTION)
                },
                "a node in a partition of the other activity" to { elements() + node("x", "A", "L") },
                "a duplicate activity ID" to { elements() + shipping() },
            )
        for ((case, build) in unsupported) {
            for (flow in listOf(LayoutFlow.Down, LayoutFlow.Up, LayoutFlow.Right, LayoutFlow.Left)) {
                test("$flow: $case warns and draws no lane") {
                    val f = fit(diagram(build(), flow))
                    f.plans.all { it.lanes.isEmpty() } shouldBe true
                    val warning = f.layout.warnings.single { it.code == LayoutCodes.ACTIVITY_PARTITIONS_NOT_DRAWN }
                    warning.message shouldBe
                        "activity partitions are not drawn: swimlanes need activity frames side by side " +
                        "(nested frames, flows between frames or other elements in the diagram are not supported)"
                }
            }
        }

        test("a single frame is fitted by the single-frame path unchanged") {
            val els = listOf<KumlElement>(order) + orderNodes()
            for (flow in listOf(LayoutFlow.Down, LayoutFlow.Up, LayoutFlow.Right, LayoutFlow.Left)) {
                val d = diagram(els, flow)
                val auto = fit(d)
                val one =
                    UmlActivityFrameGeometry.fitOne(
                        layout = raw(d),
                        elements = els,
                        padding = 0f,
                        frameInsetPx = 0f,
                        layoutSpec = d.layout,
                    )!!
                auto.layout shouldBe one.layout
                auto.plans shouldBe one.plans
                auto.plans
                    .single()
                    .lanes
                    .none { "::" in it.id } shouldBe true
            }
        }
    })
