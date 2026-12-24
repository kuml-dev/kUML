package dev.kuml.renderer.kuiver

import dev.kuml.renderer.kuiver.KuiverActivityNodes.Shape
import dev.kuml.uml.UmlActivityNode
import dev.kuml.uml.UmlActivityNodeKind
import io.kotest.matchers.shouldBe
import kotlin.test.Test

/** Wave D3: Kuiver shape and accessibility text of the six simple actions. */
class KuiverSimpleActionNodeTest {
    @Test
    fun `the six simple actions share one shape and are no fallback`() {
        for (kind in UmlActivityNodeKind.entries.dropLast(15).takeLast(6)) {
            val n = UmlActivityNode(id = "n", name = "X", kind = kind)
            KuiverActivityNodes.shapeOf(kind = kind) shouldBe Shape.SIMPLE_ACTION
            KuiverActivityNodes.isFallback(n) shouldBe false
        }
        KuiverActivityNodes.description(
            node = UmlActivityNode(id = "n", name = "Make", kind = UmlActivityNodeKind.CREATE_OBJECT),
        ) shouldBe "create object action Make"
    }
}
