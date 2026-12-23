package dev.kuml.layout.bridge

import dev.kuml.core.model.DiagramType
import dev.kuml.core.model.KumlDiagram
import dev.kuml.layout.bridge.uml.UmlStructuralFeatureActionGeometry
import dev.kuml.uml.UmlActivityNode
import dev.kuml.uml.UmlActivityNodeKind
import dev.kuml.uml.UmlPin
import dev.kuml.uml.UmlPinDirection
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.floats.shouldBeGreaterThanOrEqual
import io.kotest.matchers.floats.shouldBeLessThanOrEqual
import io.kotest.matchers.shouldBe

/** Wave D5: keywords, title lines and sizes of the four structural feature actions. */
class UmlStructuralFeatureActionGeometryTest :
    FunSpec({
        fun node(
            id: String,
            kind: UmlActivityNodeKind,
            name: String = "",
            replaceAll: Boolean = false,
        ) = UmlActivityNode(
            id = id,
            name = name,
            kind = kind,
            featuringClassifierName = "Order",
            structuralFeatureName = "items",
            isReplaceAll = replaceAll,
        )

        test("keywords and data attributes per kind") {
            UmlActivityNodeKind.entries
                .filter { it.name.endsWith("STRUCTURAL_FEATURE") || it.name.endsWith("STRUCTURAL_FEATURE_VALUE") }
                .map { UmlStructuralFeatureActionGeometry.keyword(it) } shouldBe
                listOf("«readFeature»", "«clearFeature»", "«addFeatureValue»", "«removeFeatureValue»")
            UmlStructuralFeatureActionGeometry.keyword(UmlActivityNodeKind.ACTION) shouldBe ""
            UmlStructuralFeatureActionGeometry.dataAttribute(UmlActivityNodeKind.ADD_STRUCTURAL_FEATURE_VALUE) shouldBe
                "add-structural-feature-value"
            UmlStructuralFeatureActionGeometry.dataAttribute(UmlActivityNodeKind.ACTION) shouldBe ""
        }

        test("title lines: the feature line stands in for an empty name and follows an own name") {
            val n = node("a", UmlActivityNodeKind.ADD_STRUCTURAL_FEATURE_VALUE, replaceAll = true)
            UmlStructuralFeatureActionGeometry.titleLines(n) shouldBe listOf("Order::items {replaceAll}")
            UmlStructuralFeatureActionGeometry.titleLines(n.copy(name = "Add")) shouldBe listOf("Add", "Order::items {replaceAll}")
            UmlStructuralFeatureActionGeometry.titleLines(n.copy(structuralFeatureName = null)) shouldBe listOf("Order::? {replaceAll}")
        }

        test("the size is the action size plus the keyword band and one line per extra body line; keyword not clipped") {
            val plain = UmlActivityNode(id = "a", name = "x", kind = UmlActivityNodeKind.ACTION)
            val read = node("r", UmlActivityNodeKind.READ_STRUCTURAL_FEATURE)
            val named = node("n", UmlActivityNodeKind.REMOVE_STRUCTURAL_FEATURE_VALUE, name = "Drop")
            val withPins =
                node("p", UmlActivityNodeKind.READ_STRUCTURAL_FEATURE).copy(
                    pins =
                        listOf(
                            UmlPin(id = "p.object", name = "object", direction = UmlPinDirection.IN, type = "Order"),
                            UmlPin(id = "p.result", name = "result", direction = UmlPinDirection.OUT),
                        ),
                )
            val provider =
                UmlContentSizeProvider(
                    diagram = KumlDiagram(name = "d", type = DiagramType.ACTIVITY, elements = listOf(plain, read, named, withPins)),
                )
            val base = provider.sizeOf(elementId = "a", elementKind = "UmlActivityNode")
            val r = provider.sizeOf(elementId = "r", elementKind = "UmlActivityNode")
            val n = provider.sizeOf(elementId = "n", elementKind = "UmlActivityNode")
            val p = provider.sizeOf(elementId = "p", elementKind = "UmlActivityNode")
            r.height shouldBe base.height + UmlStructuralFeatureActionGeometry.KEYWORD_BAND
            n.height shouldBe base.height + UmlStructuralFeatureActionGeometry.KEYWORD_BAND + UmlStructuralFeatureActionGeometry.EXTRA_LINE
            r.width shouldBeGreaterThanOrEqual base.width
            r.width shouldBeLessThanOrEqual 200f
            // The pin columns widen the node beyond the text (same rule as for every action with pins).
            p.width shouldBeGreaterThanOrEqual r.width
            p.height shouldBeGreaterThanOrEqual r.height
        }
    })
