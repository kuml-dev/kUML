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
import dev.kuml.uml.UmlExpansionKind
import dev.kuml.uml.UmlExpansionNode
import dev.kuml.uml.UmlPinDirection
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.string.shouldNotContain

/** UML 2.5.1 16.12: LaTeX draws an expansion region like a structured node with the mode as keyword. */
class UmlExpansionRegionLatexTest :
    FunSpec(body = {
        test("a region without children gets a frame with the mode in the header") {
            val region =
                UmlActivityNode(
                    id = "R",
                    name = "Lines",
                    kind = UmlActivityNodeKind.ACTION,
                    isStructured = true,
                    expansionMode = UmlExpansionKind.STREAM,
                    expansionNodes = listOf(UmlExpansionNode(id = "R.in", name = "in", direction = UmlPinDirection.IN)),
                )
            val layout =
                LayoutResult(
                    engineId = LayoutEngineId("test"),
                    seed = 1L,
                    canvas = Size(width = 300f, height = 200f),
                    nodes =
                        mapOf(
                            NodeId("R") to
                                NodeLayout(bounds = Rect(origin = Point(x = 40f, y = 40f), size = Size(width = 180f, height = 90f))),
                        ),
                    edges = emptyMap(),
                    groups = emptyMap(),
                )
            val tex =
                KumlLatexRenderer.toLatex(
                    diagram =
                        KumlDiagram(
                            name = "d",
                            type = DiagramType.ACTIVITY,
                            elements = listOf(UmlActivity(id = "A", name = "A"), region),
                        ),
                    layoutResult = layout,
                    options = LatexRenderOptions.DEFAULT,
                )
            tex shouldContain "\\draw[kuml-structured-node]"
            tex shouldContain "stream"
            tex shouldContain "Lines"
            tex shouldNotContain "ll$ structured"
        }
    })
