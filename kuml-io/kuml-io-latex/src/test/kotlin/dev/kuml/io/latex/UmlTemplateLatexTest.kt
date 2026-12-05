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
import dev.kuml.uml.UmlTemplateBinding
import dev.kuml.uml.UmlTemplateParameter
import dev.kuml.uml.UmlTemplateSubstitution
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.string.shouldNotContain

/** UML-0003: parameter box and binding edge in TikZ. */
class UmlTemplateLatexTest :
    FunSpec(body = {
        fun bounds(y: Float) = NodeLayout(bounds = Rect(origin = Point(x = 10f, y = y), size = Size(width = 160f, height = 80f)))

        test("parameter box, binding edge and escaped texts") {
            val layout =
                LayoutResult(
                    engineId = LayoutEngineId("test"),
                    seed = 1L,
                    canvas = Size(width = 300f, height = 300f),
                    nodes = mapOf(NodeId("Box") to bounds(10f), NodeId("IntBox") to bounds(200f)),
                    edges = mapOf(EdgeId("b") to EdgeRoute.Direct(source = Point(x = 90f, y = 200f), target = Point(x = 90f, y = 90f))),
                    groups = emptyMap(),
                )
            val diagram =
                KumlDiagram(
                    name = "d",
                    elements =
                        listOf(
                            UmlClass(
                                id = "Box",
                                name = "Box",
                                templateParameters =
                                    listOf(
                                        UmlTemplateParameter(name = "E", constrainingType = "A&B"),
                                        UmlTemplateParameter(name = "K", default = "\\x}"),
                                    ),
                            ),
                            UmlClass(id = "IntBox", name = "IntBox"),
                            UmlTemplateBinding(
                                id = "b",
                                boundId = "IntBox",
                                templateId = "Box",
                                substitutions = listOf(UmlTemplateSubstitution(formal = "E", actual = "Int")),
                            ),
                        ),
                )
            val tex = KumlLatexRenderer.toLatex(diagram = diagram, layoutResult = layout)
            tex shouldContain "dashed, fill=white, anchor=north east"
            tex shouldContain "E \\textgreater{} A\\&B\\\\K = \\textbackslash{}x\\}"
            tex shouldContain "\\guillemotleft{}bind\\guillemotright{}"
            tex shouldContain "\\textless{}E -\\textgreater{} Int\\textgreater{}"
            tex shouldNotContain "A&B}"
        }
    })
