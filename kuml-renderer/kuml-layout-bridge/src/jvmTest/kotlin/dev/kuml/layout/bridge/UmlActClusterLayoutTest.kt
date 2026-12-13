package dev.kuml.layout.bridge

import dev.kuml.core.model.DiagramType
import dev.kuml.core.model.KumlDiagram
import dev.kuml.core.model.KumlElement
import dev.kuml.core.model.layout.LayoutCodes
import dev.kuml.layout.EdgeId
import dev.kuml.layout.LayoutHints
import dev.kuml.layout.LayoutResult
import dev.kuml.layout.NodeId
import dev.kuml.layout.Rect
import dev.kuml.layout.bridge.uml.UmlActivityFrameGeometry
import dev.kuml.layout.elk.ElkLayoutEngine
import dev.kuml.uml.UmlActivity
import dev.kuml.uml.UmlActivityEdge
import dev.kuml.uml.UmlActivityNode
import dev.kuml.uml.UmlActivityNodeKind
import dev.kuml.uml.UmlActivityPartition
import dev.kuml.uml.UmlInterruptibleRegion
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.collections.shouldHaveSize
import io.kotest.matchers.shouldBe
import io.kotest.matchers.shouldNotBe
import kotlin.math.abs

/** UML-0093: the cluster pass through the real pipeline (layout bridge, ELK, frame fit). */
class UmlActClusterLayoutTest :
    FunSpec({
        fun node(
            id: String,
            parent: String? = null,
            structured: Boolean = false,
            regions: List<String> = emptyList(),
            partitions: List<String> = emptyList(),
            kind: UmlActivityNodeKind = UmlActivityNodeKind.ACTION,
        ) = UmlActivityNode(
            id = id,
            name = id,
            kind = kind,
            isStructured = structured,
            parentNodeId = parent,
            regionIds = regions,
            partitionIds = partitions,
        )

        fun edge(
            a: String,
            b: String,
        ) = UmlActivityEdge(id = "$a-$b", sourceId = a, targetId = b)

        fun diagram(vararg elements: KumlElement) = KumlDiagram(name = "D", type = DiagramType.ACTIVITY, elements = elements.toList())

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

        fun LayoutResult.rect(id: String): Rect = nodes.getValue(NodeId(id)).bounds

        fun onBorder(
            p: dev.kuml.layout.Point,
            r: Rect,
        ): Boolean {
            val l = r.origin.x
            val t = r.origin.y
            val rr = l + r.size.width
            val b = t + r.size.height
            val onV = (abs(p.x - l) < 1f || abs(p.x - rr) < 1f) && p.y >= t - 1f && p.y <= b + 1f
            val onH = (abs(p.y - t) < 1f || abs(p.y - b) < 1f) && p.x >= l - 1f && p.x <= rr + 1f
            return onV || onH
        }

        val structuredDiagram =
            diagram(
                UmlActivity(id = "A", name = "A"),
                node("in"),
                node("s", structured = true),
                node("c1", parent = "s"),
                node("c2", parent = "s"),
                node("out"),
                edge("in", "s"),
                edge("c1", "c2"),
                edge("s", "out"),
            )

        test("a structured node becomes a frame of at least 160 x 80 that holds its children") {
            val f = fit(structuredDiagram)
            val plan = f.plans.single()
            val band = plan.structured.single()
            band.id shouldBe "s"
            (band.rect.size.width >= UmlActivityFrameGeometry.STRUCT_MIN_W - 0.01f) shouldBe true
            (band.rect.size.height >= UmlActivityFrameGeometry.STRUCT_MIN_H - 0.01f) shouldBe true
            inside(f.layout.rect("c1"), band.rect) shouldBe true
            inside(f.layout.rect("c2"), band.rect) shouldBe true
            // the header is free of children
            (
                f.layout
                    .rect("c1")
                    .origin.y >= band.rect.origin.y + band.headerHeight - 0.01f
            ) shouldBe true
            f.layout.rect("s") shouldBe band.rect
            inside(band.rect, plan.frame) shouldBe true
            f.layout.groups.keys
                .map { it.value }
                .contains("s") shouldBe false
            // outside nodes stay outside
            (inside(f.layout.rect("in"), band.rect)) shouldBe false
            (inside(f.layout.rect("out"), band.rect)) shouldBe false
        }

        test("edges over the container border are cut at the frame") {
            val f = fit(structuredDiagram)
            val band =
                f.plans
                    .single()
                    .structured
                    .single()
            val inRoute = f.layout.edges.getValue(EdgeId("in-s"))
            onBorder(inRoute.target, band.rect) shouldBe true
            val outRoute = f.layout.edges.getValue(EdgeId("s-out"))
            onBorder(outRoute.source, band.rect) shouldBe true
        }

        test("a structural edge from the container to its own child is not drawn") {
            val d =
                diagram(
                    UmlActivity(id = "A", name = "A"),
                    node("s", structured = true),
                    node("c1", parent = "s"),
                    edge("s", "c1"),
                )
            val f = fit(d)
            f.layout.edges.containsKey(EdgeId("s-c1")) shouldBe false
            f.plans.single().structured shouldHaveSize 1
        }

        test("nested structured nodes nest their frames") {
            val d =
                diagram(
                    UmlActivity(id = "A", name = "A"),
                    node("o", structured = true),
                    node("i", parent = "o", structured = true),
                    node("x", parent = "i"),
                    node("y", parent = "o"),
                    edge("x", "y"),
                )
            val plan = fit(d).plans.single()
            plan.structured.map { it.id } shouldBe listOf("o", "i")
            inside(plan.structured[1].rect, plan.structured[0].rect) shouldBe true
        }

        test("a structure deeper than four levels is drawn flat with W018") {
            val d =
                diagram(
                    UmlActivity(id = "A", name = "A"),
                    node("s1", structured = true),
                    node("s2", parent = "s1", structured = true),
                    node("s3", parent = "s2", structured = true),
                    node("s4", parent = "s3", structured = true),
                    node("s5", parent = "s4", structured = true),
                    node("x", parent = "s5"),
                )
            val f = fit(d)
            f.plans
                .single()
                .structured
                .map { it.id } shouldBe listOf("s1", "s2", "s3", "s4")
            f.layout.warnings.map { it.code } shouldBe listOf(LayoutCodes.ACTIVITY_STRUCTURED_NOT_NESTED)
            f.layout.nodes.keys
                .map { it.value }
                .containsAll(listOf("s5", "x")) shouldBe true
        }

        test("a cycle in parentNodeId is drawn flat with W018 and does not hang") {
            val d =
                diagram(
                    UmlActivity(id = "A", name = "A"),
                    node("a", parent = "b", structured = true),
                    node("b", parent = "a", structured = true),
                )
            val f = fit(d)
            f.plans
                .single()
                .structured
                .shouldBeEmpty()
            f.layout.warnings.map { it.code } shouldBe listOf(LayoutCodes.ACTIVITY_STRUCTURED_NOT_NESTED)
            f.layout.nodes.keys
                .map { it.value }
                .toSet() shouldBe setOf("a", "b")
        }

        val region = UmlInterruptibleRegion(id = "A.region.R", name = "Region R", interruptingEdgeIds = listOf("b-out"))

        test("a region whose members are side by side is a frame around exactly its members, with a bolt on its border") {
            val d =
                diagram(
                    UmlActivity(id = "A", name = "A", regions = listOf(region)),
                    node("a", regions = listOf("A.region.R")),
                    node("b", regions = listOf("A.region.R")),
                    node("other"),
                    node("out"),
                    edge("a", "b"),
                    edge("other", "a"),
                    edge("b", "out"),
                )
            val f = fit(d)
            val band =
                f.plans
                    .single()
                    .regions
                    .single()
            inside(f.layout.rect("a"), band.rect) shouldBe true
            inside(f.layout.rect("b"), band.rect) shouldBe true
            inside(f.layout.rect("other"), band.rect) shouldBe false
            inside(f.layout.rect("out"), band.rect) shouldBe false
            f.layout.warnings.shouldBeEmpty()
            val bolt =
                f.plans
                    .single()
                    .interrupts
                    .single()
            bolt.edgeId shouldBe "b-out"
            onBorder(bolt.center, band.rect) shouldBe true
        }

        test("a node in two regions gives a bounding box, and W017 if the box encloses a foreign node") {
            val r2 = UmlInterruptibleRegion(id = "A.region.S", name = "S")
            val d =
                diagram(
                    UmlActivity(id = "A", name = "A", regions = listOf(region.copy(interruptingEdgeIds = emptyList()), r2)),
                    node("a", regions = listOf("A.region.R")),
                    node("mid"),
                    node("c", regions = listOf("A.region.R", "A.region.S")),
                    edge("a", "mid"),
                    edge("mid", "c"),
                )
            val f = fit(d)
            val plan = f.plans.single()
            plan.regions.map { it.id } shouldBe listOf("A.region.R", "A.region.S")
            val r = plan.regions.first { it.id == "A.region.R" }
            inside(f.layout.rect("a"), r.rect) shouldBe true
            inside(f.layout.rect("c"), r.rect) shouldBe true
            f.layout.warnings.map { it.code } shouldBe listOf(LayoutCodes.ACTIVITY_REGION_NOT_ENCLOSED)
        }

        test("a region together with partitions is drawn as a bounding box next to the lanes") {
            val d =
                diagram(
                    UmlActivity(
                        id = "A",
                        name = "A",
                        regions = listOf(region.copy(interruptingEdgeIds = emptyList())),
                        partitions = listOf(UmlActivityPartition(id = "A.P", name = "P")),
                    ),
                    node("a", regions = listOf("A.region.R"), partitions = listOf("A.P")),
                    node("b", regions = listOf("A.region.R"), partitions = listOf("A.P")),
                    edge("a", "b"),
                )
            val plan = fit(d).plans.single()
            plan.lanes shouldHaveSize 1
            plan.regions shouldHaveSize 1
        }

        test("a structured node in swimlanes spans the lanes of its children") {
            val d =
                diagram(
                    UmlActivity(
                        id = "A",
                        name = "A",
                        partitions = listOf(UmlActivityPartition(id = "A.P", name = "P"), UmlActivityPartition(id = "A.Q", name = "Q")),
                    ),
                    node("s", structured = true, partitions = listOf("A.P")),
                    node("c1", parent = "s", partitions = listOf("A.P")),
                    node("c2", parent = "s", partitions = listOf("A.Q")),
                    edge("c1", "c2"),
                )
            val f = fit(d)
            val plan = f.plans.single()
            plan.lanes shouldHaveSize 2
            val band = plan.structured.single()
            inside(f.layout.rect("c1"), band.rect) shouldBe true
            inside(f.layout.rect("c2"), band.rect) shouldBe true
            inside(band.rect, plan.frame) shouldBe true
        }

        test("a diagram without regions and structured nodes is not touched") {
            val d =
                diagram(
                    UmlActivity(id = "A", name = "A"),
                    node("a"),
                    node("b"),
                    edge("a", "b"),
                )
            UmlActClusterLayout.analyze(d.elements).isEmpty shouldBe true
            val f = fit(d)
            f.plans
                .single()
                .regions
                .shouldBeEmpty()
            f.plans
                .single()
                .structured
                .shouldBeEmpty()
            f.plans
                .single()
                .interrupts
                .shouldBeEmpty()
            f.layout.warnings.shouldBeEmpty()
        }

        test("hostile input: 1000 children, 40 regions, a long name with markup characters") {
            val kids = (0 until 1000).map { node("k$it", parent = "s") }
            val regions =
                (0 until 40).map { UmlInterruptibleRegion(id = "A.region.r$it", name = "<&\"'>".repeat(40)) }
            val d =
                diagram(
                    UmlActivity(id = "A", name = "A", regions = regions),
                    node("s", structured = true),
                    *kids.toTypedArray(),
                    node("tail", regions = listOf("A.region.r0")),
                )
            val f = fit(d)
            f.plans.single().structured shouldHaveSize 1
            (
                f.plans
                    .single()
                    .regions.size <= UmlActivity.MAX_REGIONS
            ) shouldBe true
            f.layout.nodes[NodeId("s")] shouldNotBe null
        }
    })
