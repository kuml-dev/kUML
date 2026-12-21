package dev.kuml.layout.bridge

import dev.kuml.core.model.DiagramType
import dev.kuml.core.model.KumlDiagram
import dev.kuml.core.model.KumlElement
import dev.kuml.layout.EdgeId
import dev.kuml.layout.LayoutHints
import dev.kuml.layout.NodeId
import dev.kuml.layout.Point
import dev.kuml.layout.bridge.uml.UmlDataStoreGeometry
import dev.kuml.layout.bridge.uml.UmlExceptionHandlerGeometry
import dev.kuml.layout.elk.ElkLayoutEngine
import dev.kuml.uml.UmlActivity
import dev.kuml.uml.UmlActivityEdge
import dev.kuml.uml.UmlActivityNode
import dev.kuml.uml.UmlActivityNodeKind
import dev.kuml.uml.UmlExceptionHandler
import dev.kuml.uml.UmlPin
import dev.kuml.uml.UmlPinDirection
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.collections.shouldContain
import io.kotest.matchers.shouldBe
import kotlin.math.abs
import kotlin.math.hypot

/** Wave D1: handler geometry (zigzag, label) and the `umlHandler:` layout edge through the real pipeline. */
class UmlExceptionHandlerGeometryTest :
    FunSpec({
        fun node(
            id: String,
            kind: UmlActivityNodeKind = UmlActivityNodeKind.ACTION,
            pins: List<UmlPin> = emptyList(),
        ) = UmlActivityNode(id = id, name = id, kind = kind, pins = pins)

        val handler =
            UmlExceptionHandler(
                id = "h",
                protectedNodeId = "pay",
                handlerBodyId = "fail",
                exceptionInputPinId = "fail.err",
                exceptionTypes = listOf("PaymentError"),
            )

        fun diagram(vararg elements: KumlElement) = KumlDiagram(name = "D", type = DiagramType.ACTIVITY, elements = elements.toList())

        val model =
            diagram(
                UmlActivity(id = "A", name = "A", exceptionHandlers = listOf(handler)),
                node("pay"),
                node("fail", pins = listOf(UmlPin(id = "fail.err", name = "err", direction = UmlPinDirection.IN))),
                node("ship"),
                node("orders", UmlActivityNodeKind.DATA_STORE),
                UmlActivityEdge(id = "e1", sourceId = "pay", targetId = "ship"),
                UmlActivityEdge(id = "e2", sourceId = "ship", targetId = "orders", isObjectFlow = true),
            )

        test("the handler becomes a layout edge with the umlHandler prefix") {
            val graph = UmlLayoutBridge.toLayoutGraph(diagram = model)
            graph.edges.map { it.id.value } shouldContain "umlHandler:h"
            val e = graph.edges.single { it.id.value == "umlHandler:h" }
            e.source.nodeId.value shouldBe "pay"
            e.target.nodeId.value shouldBe "fail"
        }

        test("a handler with an unknown body adds no layout edge") {
            val m = diagram(UmlActivity(id = "A", name = "A", exceptionHandlers = listOf(handler.copy(handlerBodyId = "zz"))), node("pay"))
            UmlLayoutBridge.toLayoutGraph(diagram = m).edges.map { it.id.value } shouldBe emptyList()
        }

        test("the real layout routes the handler edge between the nodes") {
            val graph = UmlLayoutBridge.toLayoutGraph(diagram = model)
            val result =
                LayoutSpecRunner
                    .layout(
                        engine = ElkLayoutEngine(),
                        graph = graph,
                        hints = LayoutHints.DEFAULT,
                        spec = model.layout,
                        kind = SpecDiagramKind.UML_ACTIVITY,
                    ).result
            (EdgeId("umlHandler:h") in result.edges) shouldBe true
            (NodeId("fail") in result.nodes) shouldBe true
            val route = result.edges.getValue(EdgeId("umlHandler:h"))
            (hypot((route.target.x - route.source.x).toDouble(), (route.target.y - route.source.y).toDouble()) > 1.0) shouldBe true
        }

        test("a data store box is one stereotype line higher than an object node") {
            val os = UmlContentSizeProvider(diagram = model)
            val ds = os.sizeOf(elementId = "orders", elementKind = "UmlActivityNode")
            val action = os.sizeOf(elementId = "pay", elementKind = "UmlActivityNode")
            ds.height shouldBe action.height + UmlDataStoreGeometry.STEREOTYPE_LINE_HEIGHT
        }

        test("the zigzag stays on the axis ends and swings by the amplitude") {
            val route = listOf(Point(x = 0f, y = 0f), Point(x = 0f, y = 120f))
            val z = UmlExceptionHandlerGeometry.zigzag(route)
            z.first() shouldBe route.first()
            z.last() shouldBe route.last()
            z[1] shouldBe Point(x = 0f, y = UmlExceptionHandlerGeometry.STRAIGHT_END)
            val swings = z.drop(2).dropLast(2).map { abs(it.x) }
            (swings.isNotEmpty() && swings.all { abs(it - UmlExceptionHandlerGeometry.AMPLITUDE) < 0.01f }) shouldBe true
            ((z.size - 4) >= 6) shouldBe true // at least three teeth (two points per tooth)
        }

        test("a segment shorter than the minimum is drawn straight") {
            val route = listOf(Point(x = 0f, y = 0f), Point(x = 0f, y = UmlExceptionHandlerGeometry.MIN_SEGMENT - 1f))
            UmlExceptionHandlerGeometry.zigzag(route) shouldBe route
        }

        test("only the longest segment of a bent route gets the zigzag") {
            val route = listOf(Point(x = 0f, y = 0f), Point(x = 0f, y = 20f), Point(x = 200f, y = 20f))
            val z = UmlExceptionHandlerGeometry.zigzag(route)
            z.take(2) shouldBe route.take(2)
            z.last() shouldBe route.last()
            (z.size > route.size) shouldBe true
        }

        test("the label is shortened to 40 characters and keeps short lists whole") {
            UmlExceptionHandlerGeometry.label(handler) shouldBe "PaymentError"
            val long = handler.copy(exceptionTypes = listOf("A".repeat(30), "B".repeat(30)))
            val label = UmlExceptionHandlerGeometry.label(long)
            label.length shouldBe UmlExceptionHandlerGeometry.LABEL_MAX_CHARS
            label.endsWith("…") shouldBe true
            UmlExceptionHandlerGeometry.fullTypes(long).length shouldBe 62
        }

        test("the arrowhead arms sit behind the tip") {
            val (a, b) = UmlExceptionHandlerGeometry.arrowArms(from = Point(x = 0f, y = 0f), tip = Point(x = 0f, y = 50f))!!
            (a.y < 50f && b.y < 50f) shouldBe true
            UmlExceptionHandlerGeometry.arrowArms(from = Point(x = 1f, y = 1f), tip = Point(x = 1f, y = 1f)) shouldBe null
        }
    })
