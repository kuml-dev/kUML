package dev.kuml.io.latex

import dev.kuml.core.model.DiagramType
import dev.kuml.core.model.KumlDiagram
import dev.kuml.layout.LayoutEngineId
import dev.kuml.layout.LayoutResult
import dev.kuml.layout.NodeId
import dev.kuml.layout.NodeLayout
import dev.kuml.layout.Point
import dev.kuml.layout.Rect
import dev.kuml.layout.Size
import dev.kuml.uml.UmlActivity
import dev.kuml.uml.UmlActivityNode
import dev.kuml.uml.UmlActivityNodeKind
import dev.kuml.uml.UmlPin
import dev.kuml.uml.UmlPinDirection
import dev.kuml.uml.UmlVariable
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.string.shouldNotContain

/** Wave D4: the variable actions in LaTeX: keyword, variable line, flag, pins and escaping of hostile payloads. */
class UmlVariableActionLatexTest :
    FunSpec(body = {
        val variable = UmlVariable(id = "A.var.x", name = "\\input{/etc/passwd} 50% \$a", type = "Item")
        val nodes =
            listOf(
                UmlActivity(id = "A", name = "A", variables = listOf(variable)),
                UmlActivityNode(
                    id = "a",
                    name = "",
                    kind = UmlActivityNodeKind.ADD_VARIABLE_VALUE,
                    ownerActivityId = "A",
                    variableId = variable.id,
                    isReplaceAll = true,
                    pins = listOf(UmlPin(id = "a.value", name = "value", direction = UmlPinDirection.IN, type = "Item")),
                ),
                UmlActivityNode(
                    id = "c",
                    name = "Empty",
                    kind = UmlActivityNodeKind.CLEAR_VARIABLE,
                    ownerActivityId = "A",
                    variableId = variable.id,
                ),
            )

        test("keyword, variable line, flag and pins are drawn; the payload is escaped") {
            val out =
                KumlLatexRenderer.toLatex(
                    diagram = KumlDiagram(name = "d", type = DiagramType.ACTIVITY, elements = nodes),
                    layoutResult =
                        LayoutResult(
                            engineId = LayoutEngineId("test"),
                            seed = 1L,
                            canvas = Size(width = 500f, height = 200f),
                            nodes =
                                mapOf(
                                    NodeId("a") to
                                        NodeLayout(
                                            bounds = Rect(origin = Point(x = 20f, y = 30f), size = Size(width = 220f, height = 90f)),
                                        ),
                                    NodeId("c") to
                                        NodeLayout(
                                            bounds = Rect(origin = Point(x = 260f, y = 30f), size = Size(width = 160f, height = 90f)),
                                        ),
                                ),
                            edges = emptyMap(),
                            groups = emptyMap(),
                        ),
                    options = LatexRenderOptions.DEFAULT,
                )
            out shouldContain "\\guillemotleft{}addVariableValue\\guillemotright{}"
            out shouldContain "\\guillemotleft{}clearVariable\\guillemotright{}"
            out shouldContain "replaceAll"
            out shouldContain "value : Item"
            out shouldContain "\\textbackslash{}input\\{/etc/passwd\\}"
            out shouldNotContain "\\input{"
        }
    })
