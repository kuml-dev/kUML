package dev.kuml.renderer.kuiver

import dev.kuml.renderer.kuiver.KuiverActivityNodes.Shape
import dev.kuml.uml.UmlActivityNode
import dev.kuml.uml.UmlActivityNodeKind
import dev.kuml.uml.isVariableAction
import io.kotest.matchers.shouldBe
import kotlin.test.Test

/** Wave D4: Kuiver shape and accessibility text of the four variable actions. */
class KuiverVariableActionNodeTest {
    @Test
    fun `the four variable actions share one shape and are no fallback`() {
        for (kind in UmlActivityNodeKind.entries.filter { it.isVariableAction }) {
            val n = UmlActivityNode(id = "n", name = "X", kind = kind)
            KuiverActivityNodes.shapeOf(kind = kind) shouldBe Shape.VARIABLE_ACTION
            KuiverActivityNodes.isFallback(n) shouldBe false
        }
        KuiverActivityNodes.description(
            node = UmlActivityNode(id = "n", name = "Fetch", kind = UmlActivityNodeKind.READ_VARIABLE, variableId = "A.var.total"),
        ) shouldBe "read variable action Fetch for variable total"
    }
}
