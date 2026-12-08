package dev.kuml.io.latex

import dev.kuml.core.model.KumlDiagram
import dev.kuml.layout.LayoutEngineId
import dev.kuml.layout.LayoutResult
import dev.kuml.layout.NodeId
import dev.kuml.layout.NodeLayout
import dev.kuml.layout.Point
import dev.kuml.layout.Rect
import dev.kuml.layout.Size
import dev.kuml.uml.UmlDataType
import dev.kuml.uml.UmlProperty
import dev.kuml.uml.UmlTemplateParameter
import dev.kuml.uml.UmlTypeRef
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.string.shouldContain

/** UML-0047: a data type in TikZ carries the dataType keyword, its name and its template box. */
class UmlDataTypeLatexTest :
    FunSpec(body = {
        test("keyword, name, attribute and template box are written") {
            val layout =
                LayoutResult(
                    engineId = LayoutEngineId("test"),
                    seed = 1L,
                    canvas = Size(width = 300f, height = 200f),
                    nodes =
                        mapOf(
                            NodeId("Money") to
                                NodeLayout(bounds = Rect(origin = Point(x = 10f, y = 10f), size = Size(width = 160f, height = 90f))),
                        ),
                    edges = emptyMap(),
                    groups = emptyMap(),
                )
            val diagram =
                KumlDiagram(
                    name = "d",
                    elements =
                        listOf(
                            UmlDataType(
                                id = "Money",
                                name = "Money",
                                attributes = listOf(UmlProperty(id = "Money.amount", name = "amount", type = UmlTypeRef(name = "Int"))),
                                templateParameters = listOf(UmlTemplateParameter(name = "T")),
                            ),
                        ),
                )
            val tex = KumlLatexRenderer.toLatex(diagram = diagram, layoutResult = layout)
            tex shouldContain "dataType"
            tex shouldContain "Money"
            tex shouldContain "amount"
            tex shouldContain "dashed, fill=white, anchor=north east"
        }
    })
