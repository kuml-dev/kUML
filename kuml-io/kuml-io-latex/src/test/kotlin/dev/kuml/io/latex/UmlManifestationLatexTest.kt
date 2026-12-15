package dev.kuml.io.latex

import dev.kuml.core.model.KumlDiagram
import dev.kuml.layout.EdgeId
import dev.kuml.layout.EdgeRoute
import dev.kuml.layout.LayoutEngineId
import dev.kuml.layout.LayoutResult
import dev.kuml.layout.NodeId
import dev.kuml.layout.NodeLayout
import dev.kuml.layout.Point
import dev.kuml.layout.Rect
import dev.kuml.layout.Size
import dev.kuml.uml.UmlArtifact
import dev.kuml.uml.UmlComponent
import dev.kuml.uml.UmlManifestation
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.string.shouldContain

/** Wave 80: a manifestation in TikZ carries the dashed substitution style and the label. */
class UmlManifestationLatexTest :
    FunSpec(body = {
        test("dashed edge labelled manifest") {
            fun bounds(y: Float) = NodeLayout(bounds = Rect(origin = Point(x = 10f, y = y), size = Size(width = 200f, height = 80f)))
            val layout =
                LayoutResult(
                    engineId = LayoutEngineId("test"),
                    seed = 1L,
                    canvas = Size(width = 300f, height = 300f),
                    nodes = mapOf(NodeId("a") to bounds(10f), NodeId("c") to bounds(200f)),
                    edges = mapOf(EdgeId("m") to EdgeRoute.Direct(source = Point(x = 90f, y = 90f), target = Point(x = 90f, y = 200f))),
                    groups = emptyMap(),
                )
            val diagram =
                KumlDiagram(
                    name = "d",
                    elements =
                        listOf(
                            UmlArtifact(id = "a", name = "app.jar"),
                            UmlComponent(id = "c", name = "Service"),
                            UmlManifestation(id = "m", artifactId = "a", utilizedElementId = "c"),
                        ),
                )
            val tex = KumlLatexRenderer.toLatex(diagram = diagram, layoutResult = layout)
            tex shouldContain "\\guillemotleft{}manifest\\guillemotright{}"
            tex.lines().single { it.contains("\\draw[kuml-substitution") }
        }
    })
