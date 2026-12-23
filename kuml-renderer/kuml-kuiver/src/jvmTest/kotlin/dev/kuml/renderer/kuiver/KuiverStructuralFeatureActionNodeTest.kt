package dev.kuml.renderer.kuiver

import dev.kuml.renderer.kuiver.KuiverActivityNodes.Shape
import dev.kuml.uml.UmlActivityNode
import dev.kuml.uml.UmlActivityNodeKind
import dev.kuml.uml.isStructuralFeatureAction
import io.kotest.matchers.shouldBe
import kotlin.test.Test

/** Wave D5: Kuiver shape and accessibility text of the four structural feature actions. */
class KuiverStructuralFeatureActionNodeTest {
    @Test
    fun `the four structural feature actions share one shape and are no fallback`() {
        for (kind in UmlActivityNodeKind.entries.filter { it.isStructuralFeatureAction }) {
            val n = UmlActivityNode(id = "n", name = "X", kind = kind)
            KuiverActivityNodes.shapeOf(kind = kind) shouldBe Shape.STRUCTURAL_FEATURE_ACTION
            KuiverActivityNodes.isFallback(n) shouldBe false
        }
        KuiverActivityNodes.description(
            node =
                UmlActivityNode(
                    id = "n",
                    name = "Fetch",
                    kind = UmlActivityNodeKind.READ_STRUCTURAL_FEATURE,
                    featuringClassifierName = "Order",
                    structuralFeatureName = "total",
                ),
        ) shouldBe "read structural feature action Fetch for feature Order::total"
    }
}
