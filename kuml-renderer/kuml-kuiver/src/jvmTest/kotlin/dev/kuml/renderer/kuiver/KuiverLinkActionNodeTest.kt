package dev.kuml.renderer.kuiver

import dev.kuml.renderer.kuiver.KuiverActivityNodes.Shape
import dev.kuml.uml.UmlActivityNode
import dev.kuml.uml.UmlActivityNodeKind
import dev.kuml.uml.UmlLinkEndData
import dev.kuml.uml.isAssociationAction
import io.kotest.matchers.shouldBe
import kotlin.test.Test

/** Wave D6: Kuiver shape and accessibility text of the four association actions. */
class KuiverLinkActionNodeTest {
    @Test
    fun `the four association actions share one shape and are no fallback`() {
        for (kind in UmlActivityNodeKind.entries.filter { it.isAssociationAction }) {
            val n = UmlActivityNode(id = "n", name = "X", kind = kind)
            KuiverActivityNodes.shapeOf(kind = kind) shouldBe Shape.LINK_ACTION
            KuiverActivityNodes.isFallback(n) shouldBe false
        }
        KuiverActivityNodes.description(
            node =
                UmlActivityNode(
                    id = "n",
                    name = "Look up",
                    kind = UmlActivityNodeKind.READ_LINK,
                    associationName = "Places",
                    linkEnds = listOf(UmlLinkEndData(endName = "customer")),
                ),
        ) shouldBe "read link action Look up for association Places::customer"
    }
}
