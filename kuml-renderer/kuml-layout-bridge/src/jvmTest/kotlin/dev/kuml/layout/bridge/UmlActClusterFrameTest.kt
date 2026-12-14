package dev.kuml.layout.bridge

import dev.kuml.core.model.DiagramType
import dev.kuml.core.model.KumlDiagram
import dev.kuml.core.model.KumlElement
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
import dev.kuml.uml.UmlExpansionKind
import dev.kuml.uml.UmlExpansionNode
import dev.kuml.uml.UmlInterruptibleRegion
import dev.kuml.uml.UmlParameter
import dev.kuml.uml.UmlPinDirection
import dev.kuml.uml.UmlTypeRef
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.floats.shouldBeGreaterThanOrEqual
import io.kotest.matchers.shouldBe
import io.kotest.matchers.shouldNotBe
import kotlin.math.abs

private val Rect.right get() = origin.x + size.width
private val Rect.bottom get() = origin.y + size.height

private fun centreX(r: Rect): Float = r.origin.x + r.size.width / 2f

/** UML-0090 (wave 62): the activity frame of a diagram with owner references encloses the cluster frames. */
class UmlActClusterFrameTest :
    FunSpec({
        fun node(
            id: String,
            owner: String? = "A",
            parent: String? = null,
            structured: Boolean = false,
            regions: List<String> = emptyList(),
            kind: UmlActivityNodeKind = UmlActivityNodeKind.ACTION,
            expansion: Boolean = false,
            name: String = id,
            parameterId: String? = null,
        ) = UmlActivityNode(
            id = id,
            name = name,
            kind = kind,
            isStructured = structured || expansion,
            parentNodeId = parent,
            regionIds = regions,
            ownerActivityId = owner,
            parameterId = parameterId,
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

        fun edge(
            a: String,
            b: String,
            sourcePin: String? = null,
            targetPin: String? = null,
        ) = UmlActivityEdge(id = "$a-$b", sourceId = a, targetId = b, sourcePinId = sourcePin, targetPinId = targetPin)

        fun diagram(
            vararg elements: KumlElement,
            layout: LayoutSpec? = null,
        ) = KumlDiagram(name = "D", type = DiagramType.ACTIVITY, elements = elements.toList(), layout = layout)

        fun raw(d: KumlDiagram): LayoutResult =
            LayoutSpecRunner
                .layout(
                    engine = ElkLayoutEngine(),
                    graph = UmlLayoutBridge.toLayoutGraph(diagram = d),
                    hints = LayoutHints.DEFAULT,
                    spec = d.layout,
                    kind = SpecDiagramKind.UML_ACTIVITY,
                ).result

        fun fit(
            d: KumlDiagram,
            flow: LayoutDirection = LayoutDirection.TopToBottom,
        ) = UmlActivityFrameGeometry.fitAuto(
            layout = raw(d),
            elements = d.elements,
            padding = 0f,
            frameInsetPx = 0f,
            layoutSpec = d.layout,
            expansionSnapFlow = flow,
        )!!

        /** [inner] keeps at least [side] to the left and right and bottom of [outer] and [top] below its upper edge. */
        fun assertEnclosed(
            inner: Rect,
            outer: Rect,
            side: Float = 14f,
            top: Float = 38f,
        ) {
            (inner.origin.x - outer.origin.x) shouldBeGreaterThanOrEqual side - 0.01f
            (outer.right - inner.right) shouldBeGreaterThanOrEqual side - 0.01f
            (outer.bottom - inner.bottom) shouldBeGreaterThanOrEqual side - 0.01f
            (inner.origin.y - outer.origin.y) shouldBeGreaterThanOrEqual top - 0.01f
        }

        fun expansionDiagram(
            structuredOnly: Boolean = false,
            name: String = "Check order lines",
            layout: LayoutSpec? = null,
        ): KumlDiagram {
            val region = node("ex", structured = true, expansion = !structuredOnly, name = name)
            val pinIn = if (structuredOnly) null else "ex.in"
            val pinOut = if (structuredOnly) null else "ex.out"
            return diagram(
                UmlActivity(id = "A", name = "Order check"),
                node("start", kind = UmlActivityNodeKind.INITIAL),
                region,
                node("c1", parent = "ex"),
                node("c2", parent = "ex"),
                node("end", kind = UmlActivityNodeKind.ACTIVITY_FINAL),
                edge("start", "ex", targetPin = pinIn),
                edge("c1", "c2"),
                edge("ex", "end", sourcePin = pinOut),
                layout = layout,
            )
        }

        test("an expansion region lies inside the activity frame, top to bottom and left to right") {
            val variants =
                listOf(
                    LayoutDirection.TopToBottom to null,
                    LayoutDirection.LeftToRight to LayoutSpec(direction = LayoutFlow.Right),
                )
            for ((flow, spec) in variants) {
                val f = fit(expansionDiagram(layout = spec), flow)
                val plan = f.plans.single()
                assertEnclosed(plan.structured.single().rect, plan.frame)
            }
        }

        test("a structured node with a long name that gets side room lies inside the activity frame") {
            val f = fit(expansionDiagram(structuredOnly = true, name = "Check every single order line very carefully"))
            val plan = f.plans.single()
            assertEnclosed(plan.structured.single().rect, plan.frame)
        }

        test("nested clusters in an inner activity are enclosed by the inner and the outer frame") {
            val d =
                diagram(
                    UmlActivity(id = "A", name = "Outer"),
                    UmlActivity(id = "B", name = "Inner", ownerActivityId = "A"),
                    node("start", owner = "B", kind = UmlActivityNodeKind.INITIAL),
                    node("ex", owner = "B", expansion = true, name = "Every line of the whole order"),
                    node("s", owner = "B", parent = "ex", structured = true, name = "Verify one order line in detail"),
                    node("a", owner = "B", parent = "s"),
                    node("b", owner = "B", parent = "s"),
                    node("end", owner = "B", kind = UmlActivityNodeKind.ACTIVITY_FINAL),
                    edge("start", "ex", targetPin = "ex.in"),
                    edge("a", "b"),
                    edge("ex", "end", sourcePin = "ex.out"),
                )
            val f = fit(d)
            val inner = f.plans.single { it.activity.id == "B" }
            val outer = f.plans.single { it.activity.id == "A" }
            inner.structured.size shouldBe 2
            for (band in inner.structured) {
                assertEnclosed(band.rect, inner.frame)
                assertEnclosed(band.rect, outer.frame)
            }
            // An inner activity frame counts like a node: one header line above it.
            assertEnclosed(inner.frame, outer.frame, top = UmlActivityFrameGeometry.HEADER_ONE_LINE)
        }

        test("an expansion region on a parameter side keeps 48 px and the parameter node sits on the new edge") {
            val d =
                diagram(
                    UmlActivity(
                        id = "A",
                        name = "Params",
                        parameters =
                            listOf(
                                UmlParameter(id = "A.in", name = "lines", type = UmlTypeRef(name = "List")),
                                UmlParameter(
                                    id = "A.out",
                                    name = "checked",
                                    type = UmlTypeRef(name = "List"),
                                    direction = ParameterDirection.OUT,
                                ),
                            ),
                    ),
                    node("pIn", kind = UmlActivityNodeKind.ACTIVITY_PARAMETER, parameterId = "A.in"),
                    node("ex", expansion = true, name = "Check every single order line very carefully"),
                    node("c", parent = "ex"),
                    node("pOut", kind = UmlActivityNodeKind.ACTIVITY_PARAMETER, parameterId = "A.out"),
                    edge("pIn", "ex", targetPin = "ex.in"),
                    edge("ex", "pOut", sourcePin = "ex.out"),
                )
            val f = fit(d)
            val plan = f.plans.single()
            val band = plan.structured.single().rect
            assertEnclosed(band, plan.frame, side = 14f)
            val gapLeft = band.origin.x - plan.frame.origin.x
            val gapRight = plan.frame.right - band.right
            gapLeft shouldBeGreaterThanOrEqual 48f - 0.01f
            gapRight shouldBeGreaterThanOrEqual 48f - 0.01f
            val nodes = f.layout.nodes
            val pIn = nodes.getValue(NodeId("pIn")).bounds
            val pOut = nodes.getValue(NodeId("pOut")).bounds
            val frame = plan.frame
            val frameLeft = frame.origin.x
            val frameRight = frame.right
            (abs(centreX(pIn) - frameLeft) < 0.01f) shouldBe true
            (abs(centreX(pOut) - frameRight) < 0.01f) shouldBe true
        }

        test("a two line header keeps the clusters below both lines") {
            val d =
                diagram(
                    UmlActivity(
                        id = "A",
                        name = "A",
                        parameters = listOf(UmlParameter(id = "A.p", name = "hidden", type = UmlTypeRef(name = "Int"))),
                    ),
                    node("ex", structured = true),
                    node("c1", parent = "ex"),
                )
            val plan = fit(d).plans.single()
            plan.extraLine shouldNotBe null
            assertEnclosed(plan.structured.single().rect, plan.frame, top = 52f)
        }

        test("an interruptible region with a long name lies inside the activity frame") {
            val d =
                diagram(
                    UmlActivity(
                        id = "A",
                        name = "A",
                        regions = listOf(UmlInterruptibleRegion(id = "r", name = "Cancellable payment handling ".repeat(3).trim())),
                    ),
                    node("before"),
                    node("x", regions = listOf("r")),
                    edge("before", "x"),
                )
            val plan = fit(d).plans.single()
            assertEnclosed(plan.regions.single().rect, plan.frame)
        }

        test("two top level activities hold their own clusters and do not overlap") {
            val d =
                diagram(
                    UmlActivity(id = "A", name = "A"),
                    UmlActivity(id = "B", name = "B"),
                    node("s1", structured = true, name = "A rather long structured node name"),
                    node("c1", parent = "s1"),
                    node("in1"),
                    node("s2", owner = "B", structured = true, name = "Another long structured node name"),
                    node("c2", owner = "B", parent = "s2"),
                    node("in2", owner = "B"),
                    edge("in1", "s1"),
                    edge("in2", "s2"),
                )
            val f = fit(d)
            val a = f.plans.single { it.activity.id == "A" }
            val b = f.plans.single { it.activity.id == "B" }
            assertEnclosed(a.structured.single { it.id == "s1" }.rect, a.frame)
            assertEnclosed(b.structured.single { it.id == "s2" }.rect, b.frame)
            val apart =
                a.frame.right <= b.frame.origin.x ||
                    b.frame.right <= a.frame.origin.x ||
                    a.frame.bottom <= b.frame.origin.y ||
                    b.frame.bottom <= a.frame.origin.y
            apart shouldBe true
        }

        test("a grouped diagram without clusters keeps its frame") {
            val d =
                diagram(
                    UmlActivity(id = "A", name = "A"),
                    node("start", kind = UmlActivityNodeKind.INITIAL),
                    node("x"),
                    node("end", kind = UmlActivityNodeKind.ACTIVITY_FINAL),
                    edge("start", "x"),
                    edge("x", "end"),
                )
            val frame = fit(d).plans.single().frame
            frame shouldBe Rect(origin = Point(x = 16f, y = 22f), size = Size(width = 256f, height = 446f))
        }

        // decideRegionLabel

        val band =
            UmlActivityFrameGeometry.RegionBand(
                id = "r",
                name = "Guarded",
                rect = Rect(origin = Point(x = 100f, y = 100f), size = Size(width = 300f, height = 200f)),
                labelLines = listOf("Guarded"),
            )

        fun vertical(x: Float) = EdgeRoute.Direct(source = Point(x = x, y = 0f), target = Point(x = x, y = 400f))

        test("the region name stays on the left while nothing crosses it") {
            UmlActClusterLayout.decideRegionLabel(band = band, routes = emptyList()) shouldBe band
            UmlActClusterLayout.decideRegionLabel(band = band, routes = listOf(vertical(250f))) shouldBe band
        }

        test("the region name moves to the right when an edge crosses it on the left") {
            val d = UmlActClusterLayout.decideRegionLabel(band = band, routes = listOf(vertical(130f)))
            d.labelAlign shouldBe UmlActivityFrameGeometry.HeaderAlign.END
            d.labelKnockout shouldBe false
            UmlActivityFrameGeometry.regionLabelX(d) shouldBe 400f - UmlActivityFrameGeometry.REGION_PAD
        }

        test("the region name gets a filled box when both ends are crossed") {
            val d = UmlActClusterLayout.decideRegionLabel(band = band, routes = listOf(vertical(130f), vertical(370f)))
            d.labelAlign shouldBe UmlActivityFrameGeometry.HeaderAlign.START
            d.labelKnockout shouldBe true
            UmlActivityFrameGeometry.regionLabelLineRects(d).size shouldBe 1
        }

        test("empty labels and non finite routes leave the band unchanged") {
            val unnamed = band.copy(name = "", labelLines = emptyList())
            UmlActClusterLayout.decideRegionLabel(band = unnamed, routes = listOf(vertical(130f))) shouldBe unnamed
            UmlActClusterLayout.decideRegionLabel(band = band, routes = listOf(vertical(Float.NaN))) shouldBe band
        }
    })
