package dev.kuml.layout.bridge

import dev.kuml.core.model.DiagramType
import dev.kuml.core.model.KumlDiagram
import dev.kuml.layout.Point
import dev.kuml.layout.bridge.uml.UmlEventActionGeometry
import dev.kuml.uml.UmlActivityNode
import dev.kuml.uml.UmlActivityNodeKind
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.floats.shouldBeGreaterThan
import io.kotest.matchers.shouldBe

/** UML conformance wave 79: outlines and sizes of the send signal, accept event and accept time event actions. */
class UmlEventActionGeometryTest :
    FunSpec({
        test("send signal is a pentagon with its tip on the right, accept event has the notch on the left") {
            UmlEventActionGeometry.signalOutline(w = 120f, h = 48f, send = true) shouldBe
                listOf(
                    Point(x = 0f, y = 0f),
                    Point(x = 106f, y = 0f),
                    Point(x = 120f, y = 24f),
                    Point(x = 106f, y = 48f),
                    Point(x = 0f, y = 48f),
                )
            UmlEventActionGeometry.signalOutline(w = 120f, h = 48f, send = false) shouldBe
                listOf(
                    Point(x = 0f, y = 0f),
                    Point(x = 120f, y = 0f),
                    Point(x = 120f, y = 48f),
                    Point(x = 0f, y = 48f),
                    Point(x = 14f, y = 24f),
                )
            // A narrow shape: the tip is at most a third of the width deep.
            UmlEventActionGeometry.signalOutline(w = 30f, h = 48f, send = true)[1] shouldBe Point(x = 20f, y = 0f)
        }

        test("the hourglass is centred at the top") {
            val (upper, lower) = UmlEventActionGeometry.hourglass(w = 60f)
            upper shouldBe listOf(Point(x = 20f, y = 0f), Point(x = 40f, y = 0f), Point(x = 30f, y = 14f))
            lower shouldBe listOf(Point(x = 30f, y = 14f), Point(x = 40f, y = 28f), Point(x = 20f, y = 28f))
        }

        test("label lines: the signal follows an own name, a blank name shows the signal once") {
            val named = UmlActivityNode(id = "s", name = "Notify", kind = UmlActivityNodeKind.SEND_SIGNAL, signalName = "Order")
            UmlEventActionGeometry.signalLines(node = named, displayName = "Notify") shouldBe listOf("Notify", "Order")
            val blank = named.copy(name = "")
            UmlEventActionGeometry.signalLines(node = blank, displayName = "Order") shouldBe listOf("Order")
            val wait =
                UmlActivityNode(id = "w", name = "Wait", kind = UmlActivityNodeKind.ACCEPT_TIME_EVENT, timeExpression = "after 5 min")
            UmlEventActionGeometry.timeLines(wait) shouldBe listOf("Wait", "after 5 min")
        }

        test("the size provider sizes the event actions from their labels") {
            val long = "A rather long signal name that wraps"
            val nodes =
                listOf(
                    UmlActivityNode(id = "s", name = "", kind = UmlActivityNodeKind.SEND_SIGNAL, signalName = "Go"),
                    UmlActivityNode(id = "l", name = "", kind = UmlActivityNodeKind.ACCEPT_EVENT, signalName = long),
                    UmlActivityNode(id = "w", name = "", kind = UmlActivityNodeKind.ACCEPT_TIME_EVENT, timeExpression = "after 5 min"),
                )
            val provider = UmlContentSizeProvider(diagram = KumlDiagram(name = "d", type = DiagramType.ACTIVITY, elements = nodes))
            val short = provider.sizeOf(elementId = "s", elementKind = "UmlActivityNode")
            short.width shouldBe UmlEventActionGeometry.SIGNAL_MIN_WIDTH
            short.height shouldBe UmlEventActionGeometry.SIGNAL_MIN_HEIGHT
            provider.sizeOf(elementId = "l", elementKind = "UmlActivityNode").width shouldBeGreaterThan
                UmlEventActionGeometry.SIGNAL_MIN_WIDTH
            val time = provider.sizeOf(elementId = "w", elementKind = "UmlActivityNode")
            time.height shouldBeGreaterThan UmlEventActionGeometry.HOURGLASS_H
        }
    })
