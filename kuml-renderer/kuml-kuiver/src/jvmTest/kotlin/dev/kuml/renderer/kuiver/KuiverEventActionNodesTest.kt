package dev.kuml.renderer.kuiver

import dev.kuml.renderer.kuiver.KuiverActivityNodes.Shape
import dev.kuml.uml.UmlActivityNode
import dev.kuml.uml.UmlActivityNodeKind
import io.kotest.matchers.shouldBe
import kotlin.test.Test

/** UML conformance wave 79: Kuiver shapes and accessibility texts of the event actions. */
class KuiverEventActionNodesTest {
    @Test
    fun `the event actions get their own shapes`() {
        KuiverActivityNodes.shapeOf(kind = UmlActivityNodeKind.SEND_SIGNAL) shouldBe Shape.SEND_SIGNAL
        KuiverActivityNodes.shapeOf(kind = UmlActivityNodeKind.ACCEPT_EVENT) shouldBe Shape.ACCEPT_EVENT
        KuiverActivityNodes.shapeOf(kind = UmlActivityNodeKind.ACCEPT_TIME_EVENT) shouldBe Shape.ACCEPT_TIME_EVENT
        KuiverActivityNodes.isFallback(UmlActivityNode(id = "s", name = "", kind = UmlActivityNodeKind.SEND_SIGNAL)) shouldBe false
    }

    @Test
    fun `descriptions name the kind and the signal or time`() {
        val send = UmlActivityNode(id = "s", name = "Notify", kind = UmlActivityNodeKind.SEND_SIGNAL, signalName = "Order")
        KuiverActivityNodes.description(node = send) shouldBe "send signal action Notify for signal Order"
        val accept = UmlActivityNode(id = "a", name = "", kind = UmlActivityNodeKind.ACCEPT_EVENT, signalName = "Cancel")
        KuiverActivityNodes.description(node = accept) shouldBe "accept event action Cancel"
        val wait = UmlActivityNode(id = "w", name = "Wait", kind = UmlActivityNodeKind.ACCEPT_TIME_EVENT, timeExpression = "after 5 min")
        KuiverActivityNodes.description(node = wait) shouldBe "accept time event action Wait at after 5 min"
        val long = send.copy(signalName = "x".repeat(5000))
        (KuiverActivityNodes.description(node = long).length < 200) shouldBe true
    }
}
