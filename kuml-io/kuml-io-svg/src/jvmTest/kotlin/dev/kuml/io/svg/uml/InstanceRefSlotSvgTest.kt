package dev.kuml.io.svg.uml

import dev.kuml.core.model.DiagramType
import dev.kuml.core.model.KumlDiagram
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
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.string.shouldNotContain

/** UML-0007: a slot that refers to an instance shows its name, never an arrow and the internal ID. */
class InstanceRefSlotSvgTest :
    FunSpec({

        fun diagram(targetName: String): KumlDiagram {
            val target = UmlInstanceSpecification(id = "t@Item", name = targetName, classifierId = "Item", classifierName = "Item")
            val holder =
                UmlInstanceSpecification(
                    id = "h@Holder",
                    name = "h",
                    classifierId = "Holder",
                    classifierName = "Holder",
                    slots =
                        listOf(
                            UmlSlot(definingFeatureId = "f", featureName = "content", value = UmlInstanceValue.InstanceRef(target.id)),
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

        test("the box is measured with the shown name") {
            fun width(name: String): Float =
                UmlContentSizeProvider(diagram = diagram(name)).sizeOf(elementId = "h@Holder", elementKind = "").width
            width("a".repeat(60)) shouldBeGreaterThan width("first")
        }
    })
