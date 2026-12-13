package dev.kuml.layout.bridge

import dev.kuml.core.model.DiagramType
import dev.kuml.core.model.KumlDiagram
import dev.kuml.core.model.KumlElement
import dev.kuml.core.model.layout.LayoutCodes
import dev.kuml.layout.EdgeId
import dev.kuml.layout.EdgeRoute
import dev.kuml.layout.LayoutHints
import dev.kuml.layout.LayoutResult
import dev.kuml.layout.NodeId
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

        // UML-0094: the header text of a structured node steps aside where an edge would cross it.
        fun headerHit(
            route: EdgeRoute,
            band: UmlActivityFrameGeometry.StructuredBand,
        ): Boolean {
            val box = UmlActivityFrameGeometry.structLabelRect(band)
            val pts =
                when (route) {
                    is EdgeRoute.Direct -> listOf(route.source, route.target)
                    is EdgeRoute.OrthogonalRounded -> listOf(route.source) + route.waypoints + route.target
                    is EdgeRoute.TreeRounded -> listOf(route.source) + route.waypoints + route.target
                    is EdgeRoute.Bezier -> listOf(route.source) + route.controlPoints + route.target
                }
            return (1 until pts.size).any { i ->
                val x =
                    UmlActClusterLayout.clipSegmentToBand(
                        a = pts[i - 1],
                        b = pts[i],
                        y0 = box.origin.y,
                        y1 = box.origin.y + box.size.height,
                    )
                x != null && x.start <= box.origin.x + box.size.width && x.endInclusive >= box.origin.x
            }
        }

        val frameBand =
            UmlActivityFrameGeometry.StructuredBand(
                id = "s",
                name = "Order",
                rect = Rect(origin = Point(x = 100f, y = 100f), size = Size(width = 200f, height = 120f)),
                headerHeight = UmlActivityFrameGeometry.STRUCT_HEAD,
            )

        fun vertical(x: Float) = EdgeRoute.Direct(source = Point(x = x, y = 60f), target = Point(x = x, y = 160f))

        test("UML-0094: an edge into the first child makes the frame wider and the text steps aside, unboxed") {
            val d =
                diagram(
                    UmlActivity(id = "A", name = "A"),
                    node("init", kind = UmlActivityNodeKind.INITIAL),
                    node("recv"),
                    node("s", structured = true).copy(name = "Process order"),
                    node("pick", parent = "s"),
                    node("pack", parent = "s"),
                    node("fin", kind = UmlActivityNodeKind.ACTIVITY_FINAL),
                    edge("init", "recv"),
                    edge("recv", "pick"),
                    edge("pick", "pack"),
                    edge("s", "fin"),
                )
            val f = fit(d)
            val band =
                f.plans
                    .single()
                    .structured
                    .single()
            (band.rect.size.width >= UmlActivityFrameGeometry.structHeaderSideMinWidth("Process order")) shouldBe true
            band.labelAlign shouldBe UmlActivityFrameGeometry.HeaderAlign.START
            band.labelKnockout shouldBe false
            // No route point meets the text rectangle widened by the clearance (brute-force probe).
            val box = UmlActivityFrameGeometry.structLabelRect(band)
            val c = UmlActivityFrameGeometry.STRUCT_LABEL_CLEAR
            for (route in f.layout.edges.values) {
                val pts =
                    when (route) {
                        is EdgeRoute.Direct -> listOf(route.source, route.target)
                        is EdgeRoute.OrthogonalRounded -> listOf(route.source) + route.waypoints + route.target
                        is EdgeRoute.TreeRounded -> listOf(route.source) + route.waypoints + route.target
                        is EdgeRoute.Bezier -> listOf(route.source) + route.controlPoints + route.target
                    }
                for (i in 1 until pts.size) {
                    for (k in 0..200) {
                        val t = k / 200f
                        val x = pts[i - 1].x + (pts[i].x - pts[i - 1].x) * t
                        val y = pts[i - 1].y + (pts[i].y - pts[i - 1].y) * t
                        val inside =
                            x >= box.origin.x - c &&
                                x <= box.origin.x + box.size.width + c &&
                                y >= box.origin.y &&
                                y <= box.origin.y + box.size.height
                        inside shouldBe false
                    }
                }
            }
        }

        test("UML-0094: an arrow head into the first child ends below the header band") {
            val d =
                diagram(
                    UmlActivity(id = "A", name = "A"),
                    node("recv"),
                    node("s", structured = true).copy(name = "Process order"),
                    node("pick", parent = "s"),
                    node("pack", parent = "s"),
                    edge("recv", "pick"),
                    edge("pick", "pack"),
                )
            val f = fit(d)
            val band =
                f.plans
                    .single()
                    .structured
                    .single()
            val into =
                f.layout.edges.values
                    .first { it.source.y < band.rect.origin.y }
            val bandBottom = band.rect.origin.y + band.headerHeight
            // The head is about 10 px long; its tip is the route end, the base must still be below the band.
            (into.target.y - 10f >= bandBottom) shouldBe true
        }

        test("UML-0094: structHeaderSideMinWidth is 232 for Process order and capped at 480") {
            UmlActivityFrameGeometry.structHeaderSideMinWidth("Process order") shouldBe 232f
            UmlActivityFrameGeometry.structHeaderSideMinWidth("x".repeat(500)) shouldBe 480f
        }

        test("UML-0094: the line rectangles lie in the frame and are narrow") {
            val narrow = frameBand.copy(rect = Rect(origin = Point(x = 100f, y = 100f), size = Size(width = 160f, height = 120f)))
            for (align in UmlActivityFrameGeometry.HeaderAlign.entries) {
                val rects = UmlActivityFrameGeometry.structLabelLineRects(narrow.copy(labelAlign = align))
                rects.size shouldBe 2
                val fr = narrow.rect
                for (r in rects) {
                    val inX = r.origin.x >= fr.origin.x && r.origin.x + r.size.width <= fr.origin.x + fr.size.width
                    val inY = r.origin.y >= fr.origin.y && r.origin.y + r.size.height <= fr.origin.y + narrow.headerHeight
                    (r.size.height <= 17f && inX && inY) shouldBe true
                }
            }
        }

        test("UML-0094: a structured node whose edges stay inside keeps a centred header") {
            val band =
                fit(structuredDiagram)
                    .plans
                    .single()
                    .structured
                    .single()
            band.labelAlign shouldBe UmlActivityFrameGeometry.HeaderAlign.CENTER
            band.labelKnockout shouldBe false
        }

        test("UML-0094: a diagram without clusters has no band to decide") {
            UmlActClusterLayout.decideHeader(band = frameBand, routes = emptyList()) shouldBe frameBand
        }

        test("UML-0094: an edge at the centre moves the text to a free end, START on a tie") {
            val decided = UmlActClusterLayout.decideHeader(band = frameBand, routes = listOf(vertical(200f)))
            decided.labelAlign shouldBe UmlActivityFrameGeometry.HeaderAlign.START
            decided.labelKnockout shouldBe false
        }

        test("UML-0094: an edge on the left sends the text to the right and the reverse") {
            UmlActClusterLayout.decideHeader(band = frameBand, routes = listOf(vertical(130f), vertical(200f))).labelAlign shouldBe
                UmlActivityFrameGeometry.HeaderAlign.END
            UmlActClusterLayout.decideHeader(band = frameBand, routes = listOf(vertical(270f), vertical(200f))).labelAlign shouldBe
                UmlActivityFrameGeometry.HeaderAlign.START
        }

        test("UML-0094: when no side is free the text is boxed at the position with the fewest hits") {
            val narrow = frameBand.copy(rect = Rect(origin = Point(x = 100f, y = 100f), size = Size(width = 160f, height = 120f)))
            val decided = UmlActClusterLayout.decideHeader(band = narrow, routes = listOf(vertical(112f), vertical(180f), vertical(248f)))
            decided.labelKnockout shouldBe true
        }

        test("UML-0094: an edge leaving upwards through the header counts") {
            val up = EdgeRoute.Direct(source = Point(x = 200f, y = 180f), target = Point(x = 200f, y = 20f))
            UmlActClusterLayout.decideHeader(band = frameBand, routes = listOf(up)).labelAlign shouldNotBe
                UmlActivityFrameGeometry.HeaderAlign.CENTER
        }

        test("UML-0094: an edge that only ends on the frame border does not count") {
            val ends = EdgeRoute.Direct(source = Point(x = 200f, y = 40f), target = Point(x = 200f, y = 100f))
            UmlActClusterLayout.decideHeader(band = frameBand, routes = listOf(ends)) shouldBe frameBand
        }

        test("UML-0094: a Bezier edge counts by its control polygon") {
            val bez =
                EdgeRoute.Bezier(
                    source = Point(x = 20f, y = 60f),
                    target = Point(x = 20f, y = 160f),
                    controlPoints = listOf(Point(x = 200f, y = 110f)),
                )
            UmlActClusterLayout.decideHeader(band = frameBand, routes = listOf(bez)).labelAlign shouldNotBe
                UmlActivityFrameGeometry.HeaderAlign.CENTER
        }

        test("UML-0094: horizontal and non-finite segments are handled") {
            UmlActClusterLayout.clipSegmentToBand(a = Point(x = 0f, y = 110f), b = Point(x = 50f, y = 110f), y0 = 100f, y1 = 130f) shouldBe
                (0f..50f)
            UmlActClusterLayout.clipSegmentToBand(a = Point(x = 0f, y = 90f), b = Point(x = 50f, y = 90f), y0 = 100f, y1 = 130f) shouldBe
                null
            UmlActClusterLayout.clipSegmentToBand(
                a = Point(x = Float.NaN, y = 90f),
                b = Point(x = 50f, y = 190f),
                y0 = 100f,
                y1 = 130f,
            ) shouldBe
                null
            UmlActClusterLayout.clipSegmentToBand(
                a = Point(x = 0f, y = 0f),
                b = Point(x = Float.POSITIVE_INFINITY, y = 190f),
                y0 = 100f,
                y1 = 130f,
            ) shouldBe
                null
        }

        test("UML-0094: nested bands decide independently") {
            val inner = frameBand.copy(id = "i", rect = Rect(origin = Point(x = 120f, y = 140f), size = Size(width = 160f, height = 60f)))
            UmlActClusterLayout.decideHeader(band = frameBand, routes = listOf(vertical(200f))).labelAlign shouldNotBe
                UmlActivityFrameGeometry.HeaderAlign.CENTER
            UmlActClusterLayout.decideHeader(band = inner, routes = listOf(vertical(170f))).labelAlign shouldBe
                UmlActivityFrameGeometry.HeaderAlign.END
            UmlActClusterLayout.decideHeader(band = inner, routes = listOf(vertical(10f))) shouldBe inner
        }

        test("UML-0094: the label geometry stays inside a narrow frame") {
            val narrow =
                frameBand.copy(
                    name = "x".repeat(200),
                    rect = Rect(origin = Point(x = 0f, y = 0f), size = Size(width = 160f, height = 80f)),
                )
            for (a in UmlActivityFrameGeometry.HeaderAlign.entries) {
                val r = UmlActivityFrameGeometry.structLabelRect(narrow.copy(labelAlign = a))
                (r.size.width >= 0f && r.origin.x >= 0f && r.origin.x + r.size.width <= 160f) shouldBe true
            }
        }
    })
