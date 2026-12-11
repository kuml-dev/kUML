package dev.kuml.io.svg.uml

import dev.kuml.core.model.DiagramType
import dev.kuml.core.model.KumlDiagram
import dev.kuml.core.model.KumlElement
import dev.kuml.io.svg.KumlSvgRenderer
import dev.kuml.io.svg.SampleOutput
import dev.kuml.layout.LayoutHints
import dev.kuml.layout.bridge.LayoutSpecRunner
import dev.kuml.layout.bridge.SpecDiagramKind
import dev.kuml.layout.bridge.UmlLayoutBridge
import dev.kuml.layout.elk.ElkLayoutEngine
import dev.kuml.renderer.theme.core.PlainTheme
import dev.kuml.uml.ParameterDirection
import dev.kuml.uml.UmlActivity
import dev.kuml.uml.UmlActivityEdge
import dev.kuml.uml.UmlActivityNode
import dev.kuml.uml.UmlActivityNodeKind
import dev.kuml.uml.UmlParameter
import dev.kuml.uml.UmlTypeRef
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain

/** UML-0077: several and nested frames in the SVG output; a single frame stays as before. */
class UmlActivityMultiFrameTest :
    FunSpec({
        fun p(
            owner: String,
            name: String,
            dir: ParameterDirection = ParameterDirection.IN,
        ) = UmlParameter(id = "$owner.$name", name = name, type = UmlTypeRef(name = "T"), direction = dir)

        fun node(
            id: String,
            owner: String?,
            kind: UmlActivityNodeKind = UmlActivityNodeKind.ACTION,
            parameterId: String? = null,
        ) = UmlActivityNode(id = id, name = id, kind = kind, ownerActivityId = owner, parameterId = parameterId)

        fun svgOf(vararg elements: KumlElement): String {
            val d = KumlDiagram(name = "D", type = DiagramType.ACTIVITY, elements = elements.toList())
            val raw =
                LayoutSpecRunner
                    .layout(
                        engine = ElkLayoutEngine(),
                        graph = UmlLayoutBridge.toLayoutGraph(diagram = d),
                        hints = LayoutHints.DEFAULT,
                        spec = null,
                        kind = SpecDiagramKind.UML_ACTIVITY,
                    ).result
            return KumlSvgRenderer.toSvg(diagram = d, layoutResult = raw, theme = PlainTheme())
        }

        test("one frame per activity, outer before inner; titles are escaped") {
            val svg =
                svgOf(
                    UmlActivity(id = "o", name = "Outer <&>", parameters = listOf(p("o", "in"))),
                    UmlActivity(id = "i", name = "Inner", ownerActivityId = "o"),
                    UmlActivity(id = "s", name = "Side"),
                    node("o.in", null, UmlActivityNodeKind.ACTIVITY_PARAMETER, "o.in"),
                    node("a", "o"),
                    node("b", "i"),
                    node("c", "s"),
                    UmlActivityEdge(id = "e1", sourceId = "o.in", targetId = "a", isObjectFlow = true),
                )
            SampleOutput.write(filename = "uml/activity-frames-nested.svg", content = svg)
            Regex("kuml-activity-frame-box").findAll(svg).count() shouldBe 3
            svg shouldContain "Outer &lt;&amp;&gt;"
            (svg.indexOf("Outer &lt;") < svg.indexOf("Inner")) shouldBe true
        }

        test("a single activity without owners draws exactly one frame as before") {
            val svg = svgOf(UmlActivity(id = "o", name = "Only"), node("a", null))
            Regex("kuml-activity-frame-box").findAll(svg).count() shouldBe 1
        }
    })
