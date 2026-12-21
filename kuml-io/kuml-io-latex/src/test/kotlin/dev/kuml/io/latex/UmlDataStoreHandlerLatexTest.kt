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
import dev.kuml.uml.UmlActivityNode
import dev.kuml.uml.UmlActivityNodeKind
import dev.kuml.uml.UmlExceptionHandler
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain

/** Wave D1: data store node and exception handler in LaTeX. */
class UmlDataStoreHandlerLatexTest :
    FunSpec(body = {
        val handler =
            UmlExceptionHandler(
                id = "h",
                protectedNodeId = "p",
                handlerBodyId = "b",
                exceptionInputPinId = "b.e",
                exceptionTypes = listOf("Pay & Fail_1"),
            )
        val elements =
            listOf(
                UmlActivity(id = "A", name = "A", exceptionHandlers = listOf(handler)),
                UmlActivityNode(id = "p", name = "p", kind = UmlActivityNodeKind.ACTION),
                UmlActivityNode(id = "b", name = "b", kind = UmlActivityNodeKind.ACTION),
                UmlActivityNode(id = "d", name = "Orders #1", kind = UmlActivityNodeKind.DATA_STORE),
            )

        fun box(
            x: Float,
            y: Float,
        ) = NodeLayout(bounds = Rect(origin = Point(x = x, y = y), size = Size(width = 100f, height = 40f)))

        val tex =
            KumlLatexRenderer.toLatex(
                diagram = KumlDiagram(name = "d", type = DiagramType.ACTIVITY, elements = elements),
                layoutResult =
                    LayoutResult(
                        engineId = LayoutEngineId("test"),
                        seed = 1L,
                        canvas = Size(width = 500f, height = 400f),
                        nodes = mapOf(NodeId("p") to box(20f, 20f), NodeId("b") to box(20f, 260f), NodeId("d") to box(300f, 20f)),
                        edges =
                            mapOf(
                                EdgeId("umlHandler:h") to
                                    EdgeRoute.Direct(source = Point(x = 70f, y = 60f), target = Point(x = 70f, y = 260f)),
                            ),
                        groups = emptyMap(),
                    ),
                options = LatexRenderOptions.DEFAULT,
            )

        test("the data store has a stereotype line and an escaped name") {
            tex shouldContain "«datastore»"
            tex shouldContain "Orders \\#1"
            tex shouldContain "(n_d) at"
        }

        test("the handler is a zigzag with arrowhead and escaped label, not one plain line") {
            val line = tex.lines().first { it.contains("\\draw[draw=black, line width=0.6pt]") && it.split(" -- ").size > 4 }
            (line.split(" -- ").size > 8) shouldBe true
            tex shouldContain "Pay \\& Fail\\_1"
        }
    })
