package dev.kuml.uml.dsl

import dev.kuml.core.dsl.activityDiagram
import dev.kuml.uml.UmlActivityNode
import dev.kuml.uml.UmlActivityNodeKind
import dev.kuml.uml.UmlPinDirection
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe

/** Wave D5: the structural feature builders in both scopes and the pins they create. */
class ActivityStructuralFeatureActionDslTest :
    FunSpec({
        fun nodes(block: ActivityDiagramBuilder.() -> Unit) =
            activityDiagram(name = "S", block = block).elements.filterIsInstance<UmlActivityNode>()

        test("read has object and result; the feature is split into class and attribute") {
            val n = nodes { readStructuralFeature(feature = "Order::total") }.single()
            n.kind shouldBe UmlActivityNodeKind.READ_STRUCTURAL_FEATURE
            n.featuringClassifierName shouldBe "Order"
            n.structuralFeatureName shouldBe "total"
            n.pins.map { it.name to it.direction } shouldBe listOf("object" to UmlPinDirection.IN, "result" to UmlPinDirection.OUT)
            n.pins[0].type shouldBe "Order"
            n.pins[0].id shouldBe "${n.id}.object"
        }

        test("clear has object, and result only on request") {
            val ns =
                nodes {
                    clearStructuralFeature(feature = "Order::items")
                    clearStructuralFeature(feature = "Order::items", result = true)
                }
            ns[0].pins.map { it.name } shouldBe listOf("object")
            ns[1].pins.map { it.name } shouldBe listOf("object", "result")
            ns[1].pins[1].type shouldBe "Order"
        }

        test("add has object, value, optional insertAt and result; replaceAll sets the flag") {
            val ns =
                nodes {
                    addStructuralFeatureValue(feature = "Order::items", insertAt = true, result = true)
                    addStructuralFeatureValue(feature = "Order::items", replaceAll = true)
                }
            ns[0].pins.map { it.name } shouldBe listOf("object", "value", "insertAt", "result")
            ns[0].pins[2].type shouldBe "UnlimitedNatural"
            ns[0].isReplaceAll shouldBe false
            ns[1].isReplaceAll shouldBe true
            ns[1].pins.map { it.name } shouldBe listOf("object", "value")
        }

        test("remove has value or removeAt; removeDuplicates sets the flag") {
            val ns =
                nodes {
                    removeStructuralFeatureValue(feature = "Order::items")
                    removeStructuralFeatureValue(feature = "Order::items", removeAt = true, result = true)
                    removeStructuralFeatureValue(feature = "Order::items", removeDuplicates = true)
                }
            ns[0].pins.map { it.name } shouldBe listOf("object", "value")
            ns[1].pins.map { it.name } shouldBe listOf("object", "removeAt", "result")
            ns[2].isRemoveDuplicates shouldBe true
        }

        test("the activity scope offers the same builders and belongs to the activity") {
            val d =
                activityDiagram(name = "S") {
                    activity(name = "A") {
                        readStructuralFeature(feature = "Order::total", name = "Load")
                        addStructuralFeatureValue(feature = "Order::total")
                    }
                }
            val ns = d.elements.filterIsInstance<UmlActivityNode>()
            ns.map { it.kind } shouldBe
                listOf(UmlActivityNodeKind.READ_STRUCTURAL_FEATURE, UmlActivityNodeKind.ADD_STRUCTURAL_FEATURE_VALUE)
            ns.all { it.ownerActivityId != null } shouldBe true
            ns[0].name shouldBe "Load"
            ns.map { it.id }.toSet().size shouldBe 2
        }

        test("a malformed feature is rejected") {
            for (bad in listOf("A", "::b", "a::", "a::b::c", "", " :: ", "x".repeat(300) + "::b", "a::" + "x".repeat(300))) {
                shouldThrow<IllegalArgumentException> { nodes { readStructuralFeature(feature = bad) } }
            }
        }
    })
