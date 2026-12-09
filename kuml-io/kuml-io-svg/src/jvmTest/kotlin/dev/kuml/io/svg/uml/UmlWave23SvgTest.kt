package dev.kuml.io.svg.uml

import dev.kuml.core.model.DiagramType
import dev.kuml.core.model.KumlDiagram
import dev.kuml.io.svg.KumlSvgRenderer
import dev.kuml.layout.EdgeId
import dev.kuml.layout.EdgeRoute
import dev.kuml.layout.LayoutEngineId
import dev.kuml.layout.LayoutResult
import dev.kuml.layout.NodeId
import dev.kuml.layout.NodeLayout
import dev.kuml.layout.Point
import dev.kuml.layout.Rect
import dev.kuml.layout.Size
import dev.kuml.renderer.theme.core.PlainTheme
import dev.kuml.uml.UmlClass
import dev.kuml.uml.UmlInstanceSpecification
import dev.kuml.uml.UmlInstanceValue
import dev.kuml.uml.UmlRealization
import dev.kuml.uml.UmlSlot
import dev.kuml.uml.dsl.association
import dev.kuml.uml.dsl.associationEnd
import dev.kuml.uml.dsl.classOf
import dev.kuml.uml.dsl.layout
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.string.shouldNotContain

/** UML conformance wave 23: notation of multi-classifier instances and multi-valued slots (UML-0054). */
class UmlWave23SvgTest :
    FunSpec({

        fun render(instance: UmlInstanceSpecification): String {
            val diagram = KumlDiagram(name = "m", type = DiagramType.OBJECT, elements = listOf(instance))
            val layout =
                LayoutResult(
                    engineId = LayoutEngineId("test"),
                    seed = 1L,
                    canvas = Size(width = 300f, height = 200f),
                    nodes =
                        mapOf(
                            NodeId(instance.id) to
                                NodeLayout(bounds = Rect(origin = Point(x = 0f, y = 0f), size = Size(width = 240f, height = 90f))),
                        ),
                    edges = emptyMap(),
                    groups = emptyMap(),
                )
            return KumlSvgRenderer.toSvg(diagram = diagram, layoutResult = layout, theme = PlainTheme())
        }

        test("UML-0054 two classifiers are listed after the colon, a multi-valued slot shows all values") {
            val svg =
                render(
                    UmlInstanceSpecification(
                        id = "bob",
                        name = "bob",
                        classifierIds = listOf("Person", "Employee"),
                        classifierNames = listOf("Person", "Employee"),
                        slots =
                            listOf(
                                UmlSlot(
                                    definingFeatureId = "",
                                    featureName = "phone",
                                    values = listOf(UmlInstanceValue.Literal("1"), UmlInstanceValue.Literal("2")),
                                ),
                            ),
                    ),
                )
            svg shouldContain "bob : Person, Employee"
            svg shouldContain "phone = 1, 2"
        }

        test("UML-0054 an instance without classifier draws the bare name without a colon") {
            val svg = render(UmlInstanceSpecification(id = "bob", name = "bob"))
            Regex(">\\s*bob\\s*<").containsMatchIn(svg) shouldBe true
            svg shouldNotContain "bob :"
        }

        test("UML-0054 a single classifier keeps the header of earlier releases") {
            val svg =
                render(
                    UmlInstanceSpecification(
                        id = "bob",
                        name = "bob",
                        classifierIds = listOf("Person"),
                        classifierNames = listOf("Person"),
                    ),
                )
            svg shouldContain "bob : Person"
        }

        test("UML-0046 a general realization is drawn dashed with a hollow triangle and no label") {
            val diagram =
                KumlDiagram(
                    name = "d",
                    elements =
                        listOf(
                            UmlClass(id = "A", name = "A"),
                            UmlClass(id = "B", name = "B"),
                            UmlRealization(id = "r", clientId = "A", supplierId = "B"),
                        ),
                )

            fun node(y: Float) = NodeLayout(bounds = Rect(origin = Point(x = 0f, y = y), size = Size(width = 160f, height = 60f)))
            val layout =
                LayoutResult(
                    engineId = LayoutEngineId("test"),
                    seed = 1L,
                    canvas = Size(width = 300f, height = 300f),
                    nodes = mapOf(NodeId("A") to node(0f), NodeId("B") to node(200f)),
                    edges = mapOf(EdgeId("r") to EdgeRoute.Direct(source = Point(x = 80f, y = 60f), target = Point(x = 80f, y = 200f))),
                    groups = emptyMap(),
                )
            val svg = KumlSvgRenderer.toSvg(diagram = diagram, layoutResult = layout, theme = PlainTheme())
            svg shouldContain "kuml-edge-dashed"
            svg shouldContain "<polygon"
            svg shouldNotContain "«realize»"
        }

        test("UML-0053 a ternary association (list form) is drawn as a diamond with three end edges, no binary edge") {
            val diagram =
                dev.kuml.core.dsl.classDiagram(name = "N") {
                    val a = classOf(name = "A")
                    val b = classOf(name = "B")
                    val c = classOf(name = "C")
                    association(ends = listOf(associationEnd(type = a), associationEnd(type = b), associationEnd(type = c)), name = "T")
                }
            val setup =
                dev.kuml.layout.bridge.DiagramLayoutSetup
                    .derive(diagram = diagram)
            val layout =
                setup
                    .layout(
                        diagram = diagram,
                        engine =
                            dev.kuml.layout.elk
                                .ElkLayoutEngine(),
                    ).result
            layout.edges.size shouldBe 3
            layout.edges.keys.all { it.value.contains("#end") } shouldBe true
            val svg = KumlSvgRenderer.toSvg(diagram = diagram, layoutResult = layout, theme = PlainTheme())
            svg shouldNotContain "<polyline"
            svg shouldContain "uml-nary-association"
        }
    })
