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
import dev.kuml.uml.UmlClass
import dev.kuml.uml.UmlProperty
import dev.kuml.uml.UmlSubstitution
import dev.kuml.uml.UmlTypeRef
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.string.shouldNotContain

/** UML-0016, UML-0017 in TikZ. */
class UmlSubstitutionLatexTest :
    FunSpec(body = {
        test("dashed labelled edge and an escaped redefinition") {
            fun bounds(y: Float) = NodeLayout(bounds = Rect(origin = Point(x = 10f, y = y), size = Size(width = 200f, height = 80f)))
            val layout =
                LayoutResult(
                    engineId = LayoutEngineId("test"),
                    seed = 1L,
                    canvas = Size(width = 300f, height = 300f),
                    nodes = mapOf(NodeId("A") to bounds(10f), NodeId("B") to bounds(200f)),
                    edges = mapOf(EdgeId("s") to EdgeRoute.Direct(source = Point(x = 90f, y = 90f), target = Point(x = 90f, y = 200f))),
                    groups = emptyMap(),
                )
            val property = UmlProperty(id = "p", name = "x", type = UmlTypeRef(name = "Long"), redefinedProperty = "a&}")
            val diagram =
                KumlDiagram(
                    name = "d",
                    elements =
                        listOf(
                            UmlClass(id = "A", name = "A", attributes = listOf(property)),
                            UmlClass(id = "B", name = "B"),
                            UmlSubstitution(id = "s", clientId = "A", supplierId = "B"),
                        ),
                )
            val tex = KumlLatexRenderer.toLatex(diagram = diagram, layoutResult = layout)
            tex shouldContain "\\guillemotleft{}substitute\\guillemotright{}"
            tex shouldContain "dashed"
            val edge = tex.lines().single { it.contains("\\draw[kuml-substitution") }
            edge shouldNotContain "Stealth"
            tex shouldContain "kuml-substitution/.style={draw=black, line width=0.5pt, dashed, -{Straight Barb"
            tex shouldContain "kuml-dependency/.style={draw=black, line width=0.5pt, dashed, -{Stealth"
            tex shouldContain "redefines a\\&\\}"
            tex shouldNotContain "redefines a&"
        }
    })
