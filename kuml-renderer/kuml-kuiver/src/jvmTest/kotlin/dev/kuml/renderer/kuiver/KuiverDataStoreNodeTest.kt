package dev.kuml.renderer.kuiver

import dev.kuml.renderer.kuiver.KuiverActivityNodes.Shape
import dev.kuml.uml.UmlActivityNode
import dev.kuml.uml.UmlActivityNodeKind
import io.kotest.matchers.shouldBe
import kotlin.test.Test

/** Wave D1: Kuiver shape and accessibility text of the data store node. */
class KuiverDataStoreNodeTest {
    @Test
    fun `a data store gets its own shape and is no fallback`() {
        val n = UmlActivityNode(id = "d", name = "Orders", kind = UmlActivityNodeKind.DATA_STORE)
        KuiverActivityNodes.shapeOf(kind = UmlActivityNodeKind.DATA_STORE) shouldBe Shape.DATA_STORE
        KuiverActivityNodes.isFallback(n) shouldBe false
        KuiverActivityNodes.description(node = n) shouldBe "data store node Orders"
    }
}
