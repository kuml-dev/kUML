package dev.kuml.io.latex.uml

import dev.kuml.core.model.DiagramType
import dev.kuml.core.model.KumlDiagram
import dev.kuml.io.latex.KumlLatexRenderer
import dev.kuml.io.latex.LatexRenderOptions
import dev.kuml.layout.EdgeId
import dev.kuml.layout.EdgeRoute
import dev.kuml.layout.LayoutEngineId
import dev.kuml.layout.LayoutResult
import dev.kuml.layout.NodeId
import dev.kuml.layout.NodeLayout
import dev.kuml.layout.Point
import dev.kuml.layout.Rect
import dev.kuml.layout.Size
import dev.kuml.uml.UmlClass
import io.kotest.core.spec.style.StringSpec
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.string.shouldNotContain

private fun layout() =
    LayoutResult(
        engineId = LayoutEngineId("test"),
        seed = 1L,
        canvas = Size(width = 400f, height = 300f),
        nodes = mapOf(NodeId("A") to NodeLayout(bounds = Rect(origin = Point(x = 20f, y = 30f), size = Size(width = 100f, height = 60f)))),
        edges =
            mapOf(
                EdgeId("e") to
                    EdgeRoute.OrthogonalRounded(
                        source = Point(x = 120f, y = 60f),
                        target = Point(x = 300f, y = 200f),
                        waypoints = listOf(Point(x = 300f, y = 60f)),
                        cornerRadiusPx = 4f,
                    ),
            ),
        groups = emptyMap(),
    )

private fun tex(
    type: DiagramType,
    name: String,
    frame: Boolean,
) = KumlLatexRenderer.toLatex(
    diagram = KumlDiagram(name = name, type = type, elements = listOf(UmlClass(id = "A", name = "A"))),
    layoutResult = layout(),
    options = LatexRenderOptions(frame = frame),
)

/** UML-0070: frame and name tab, opt-in, UML class and object diagrams only. */
class UmlDiagramFrameLatexTest :
    StringSpec({
        "with the option the frame surrounds all nodes and edges with a 16 pt margin and the tab above the content" {
            val out = tex(type = DiagramType.CLASS, name = "Shapes", frame = true)
            // left 20-16 = 4, right 300+16 = 316, bottom 200+16 = 216, top 30-16-18 = -4
            out shouldContain "\\draw[line width=0.6pt] (4.000pt, 4.000pt) rectangle (316.000pt, -216.000pt);"
            out shouldContain "{class: Shapes};"
        }

        "the heading is the SVG heading, also for object diagrams" {
            UmlDiagramFrameLatex.heading(KumlDiagram(name = "X", type = DiagramType.CLASS)) shouldBe "class: X"
            UmlDiagramFrameLatex.heading(KumlDiagram(name = "X", type = DiagramType.OBJECT)) shouldBe "object: X"
            UmlDiagramFrameLatex.heading(KumlDiagram(name = "X", type = DiagramType.USE_CASE)) shouldBe null
        }

        "without the option, or for a blank name or another diagram type, nothing is drawn" {
            tex(type = DiagramType.CLASS, name = "Shapes", frame = false) shouldNotContain "class: Shapes"
            tex(type = DiagramType.CLASS, name = " ", frame = true) shouldNotContain "line width=0.6pt] ("
            tex(type = DiagramType.USE_CASE, name = "U", frame = true) shouldNotContain "line width=0.6pt] ("
        }

        "the frame comes before the nodes so that it lies under them" {
            val out = tex(type = DiagramType.CLASS, name = "Shapes", frame = true)
            (out.indexOf("line width=0.6pt] (") < out.indexOf("(n_A)")) shouldBe true
        }

        "the diagram name is escaped" {
            val out = tex(type = DiagramType.CLASS, name = "a_b & #1 50% \\input{x} \$y\$ ~^", frame = true)
            out shouldNotContain "\\input{x}"
            out shouldContain "class: a\\_b \\& \\#1 50\\% "
        }
    })
