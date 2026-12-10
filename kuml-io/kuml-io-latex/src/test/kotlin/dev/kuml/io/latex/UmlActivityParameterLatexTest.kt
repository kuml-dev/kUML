package dev.kuml.io.latex

import dev.kuml.core.model.DiagramType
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
import dev.kuml.uml.UmlActivity
import dev.kuml.uml.UmlActivityEdge
import dev.kuml.uml.UmlActivityNode
import dev.kuml.uml.UmlActivityNodeKind
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.string.shouldContain

/** UML-0076: LaTeX does not draw the activity frame (documented limit); an activity diagram with parameters still renders. */
class UmlActivityParameterLatexTest :
    FunSpec(body = {
        test("a diagram with an activity and a parameter node renders without failing") {
            fun box(x: Float) = NodeLayout(bounds = Rect(origin = Point(x = x, y = 10f), size = Size(width = 100f, height = 40f)))
            val layout =
                LayoutResult(
                    engineId = LayoutEngineId("test"),
                    seed = 1L,
                    canvas = Size(width = 400f, height = 100f),
                    nodes = mapOf(NodeId("in") to box(0f), NodeId("a") to box(200f)),
                    edges = mapOf(EdgeId("e") to EdgeRoute.Direct(source = Point(x = 100f, y = 30f), target = Point(x = 200f, y = 30f))),
                    groups = emptyMap(),
                )
            val diagram =
                KumlDiagram(
                    name = "d",
                    type = DiagramType.ACTIVITY,
                    elements =
                        listOf(
                            UmlActivity(id = "act", name = "Process"),
                            UmlActivityNode(id = "in", name = "in", kind = UmlActivityNodeKind.ACTIVITY_PARAMETER, parameterId = "act.in"),
                            UmlActivityNode(id = "a", name = "Act", kind = UmlActivityNodeKind.ACTION),
                            UmlActivityEdge(id = "e", sourceId = "in", targetId = "a", isObjectFlow = true),
                        ),
                )
            KumlLatexRenderer.toLatex(diagram = diagram, layoutResult = layout) shouldContain "Act"
        }
    })
