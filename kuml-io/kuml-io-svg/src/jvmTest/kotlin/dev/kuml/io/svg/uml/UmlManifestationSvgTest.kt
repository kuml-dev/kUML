package dev.kuml.io.svg.uml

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
import dev.kuml.uml.UmlArtifact
import dev.kuml.uml.UmlComponent
import dev.kuml.uml.UmlManifestation
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.string.shouldContain

/** Wave 80: a manifestation is a dashed edge with an open arrowhead and the label `«manifest»`. Structure, not bytes. */
class UmlManifestationSvgTest :
    FunSpec(body = {
        fun render(name: String?): String {
            val diagram =
                KumlDiagram(
                    name = "d",
                    elements =
                        listOf(
                            UmlArtifact(id = "a", name = "app.jar"),
                            UmlComponent(id = "c", name = "Service"),
                            UmlManifestation(id = "m", artifactId = "a", utilizedElementId = "c", name = name),
                        ),
                )

            fun node(y: Float) = NodeLayout(bounds = Rect(origin = Point(x = 0f, y = y), size = Size(width = 200f, height = 80f)))
            val layout =
                LayoutResult(
                    engineId = LayoutEngineId("test"),
                    seed = 1L,
                    canvas = Size(width = 300f, height = 380f),
                    nodes = mapOf(NodeId("a") to node(0f), NodeId("c") to node(300f)),
                    edges = mapOf(EdgeId("m") to EdgeRoute.Direct(source = Point(x = 100f, y = 80f), target = Point(x = 100f, y = 300f))),
                    groups = emptyMap(),
                )
            return KumlSvgRenderer.toSvg(diagram = diagram, layoutResult = layout, theme = PlainTheme())
        }

        test("a manifestation draws a dashed edge and the label «manifest»") {
            val svg = render(name = null)
            svg shouldContain "kuml-edge-dashed"
            svg shouldContain "«manifest»"
        }

        test("a name follows the keyword") {
            render(name = "v2 <b>") shouldContain "«manifest» v2 &lt;b&gt;"
        }
    })
