package dev.kuml.io.svg.uml

import dev.kuml.core.model.DiagramType
import dev.kuml.core.model.KumlDiagram
import dev.kuml.core.model.ObjectDiagramConfig
import dev.kuml.io.svg.KumlSvgRenderer
import dev.kuml.layout.LayoutEngineId
import dev.kuml.layout.LayoutResult
import dev.kuml.layout.NodeId
import dev.kuml.layout.NodeLayout
import dev.kuml.layout.Point
import dev.kuml.layout.Rect
import dev.kuml.layout.Size
import dev.kuml.layout.bridge.UmlContentSizeProvider
import dev.kuml.renderer.theme.core.PlainTheme
import dev.kuml.uml.UmlInstanceSpecification
import dev.kuml.uml.UmlInstanceValue
import dev.kuml.uml.UmlSlot
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.floats.shouldBeGreaterThan
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.string.shouldNotContain

/** UML-0007: a slot that refers to an instance shows its name, never an arrow and the internal ID. */
class InstanceRefSlotSvgTest :
    FunSpec({

        fun diagram(targetName: String): KumlDiagram {
            val target =
                UmlInstanceSpecification(id = "t@Item", name = targetName, classifierIds = listOf("Item"), classifierNames = listOf("Item"))
            val holder =
                UmlInstanceSpecification(
                    id = "h@Holder",
                    name = "h",
                    classifierIds = listOf("Holder"),
                    classifierNames = listOf("Holder"),
                    slots =
                        listOf(
                            UmlSlot(
                                definingFeatureId = "f",
                                featureName = "content",
                                values = listOf(UmlInstanceValue.InstanceRef(target.id)),
                            ),
                        ),
                )
            return KumlDiagram(name = "m", type = DiagramType.OBJECT, elements = listOf(target, holder))
        }

        fun render(diagram: KumlDiagram): String {
            val size = Size(width = 200f, height = 80f)
            val nodes =
                diagram.elements.withIndex().associate { (index, element) ->
                    NodeId(element.id) to NodeLayout(bounds = Rect(origin = Point(x = 0f, y = index * 100f), size = size))
                }
            val layout =
                LayoutResult(
                    engineId = LayoutEngineId("test"),
                    seed = 1L,
                    canvas = Size(width = 200f, height = 200f),
                    nodes = nodes,
                    edges = emptyMap(),
                    groups = emptyMap(),
                )
            return KumlSvgRenderer.toSvg(diagram = diagram, layoutResult = layout, theme = PlainTheme())
        }

        test("named instance is shown by name") {
            val svg = render(diagram("first"))
            svg shouldContain "content = first"
            svg shouldNotContain "→"
            svg shouldNotContain "content = t@Item"
        }

        test("anonymous instance is shown by classifier") {
            render(diagram("")) shouldContain "content = :Item"
        }

        test("markup characters in an instance name are escaped once") {
            val svg = render(diagram("a<&>b"))
            svg shouldContain "content = a&lt;&amp;&gt;b"
        }

        fun typedDiagram(
            type: String,
            showSlotTypes: Boolean = true,
        ): KumlDiagram {
            val holder =
                UmlInstanceSpecification(
                    id = "h@Holder",
                    name = "h",
                    classifierIds = listOf("Holder"),
                    classifierNames = listOf("Holder"),
                    slots =
                        listOf(
                            UmlSlot(
                                definingFeatureId = "f",
                                featureName = "n",
                                values = listOf(UmlInstanceValue.Literal("1")),
                                featureType = type,
                            ),
                        ),
                )
            return KumlDiagram(
                name = "m",
                type = DiagramType.OBJECT,
                elements = listOf(holder),
                config = ObjectDiagramConfig(showSlotTypes = showSlotTypes),
            )
        }

        test("UML-0033: the slot type is drawn") {
            render(typedDiagram("Integer")) shouldContain "n : Integer = 1"
        }

        test("UML-0033: showSlotTypes = false restores name = value") {
            val svg = render(typedDiagram("Integer", showSlotTypes = false))
            svg shouldContain "n = 1"
            svg shouldNotContain ": Integer"
        }

        test("UML-0033: markup characters in the type are escaped once") {
            val svg = render(typedDiagram("List<A&B>"))
            svg shouldContain "n : List&lt;A&amp;B&gt; = 1"
            svg shouldNotContain "&amp;lt;"
            svg shouldNotContain "&amp;amp;"
        }

        test("UML-0033: the box with a type is wider, and equal without it") {
            fun width(d: KumlDiagram): Float = UmlContentSizeProvider(diagram = d).sizeOf(elementId = "h@Holder", elementKind = "").width
            val longType = "A".repeat(40)
            width(typedDiagram(longType)) shouldBeGreaterThan width(typedDiagram(longType, showSlotTypes = false))
            width(typedDiagram(longType, showSlotTypes = false)) shouldBe width(typedDiagram(""))
        }

        test("the box is measured with the shown name") {
            fun width(name: String): Float =
                UmlContentSizeProvider(diagram = diagram(name)).sizeOf(elementId = "h@Holder", elementKind = "").width
            width("a".repeat(60)) shouldBeGreaterThan width("first")
        }
    })
