package dev.kuml.io.xmi

import dev.kuml.uml.UmlActivity
import dev.kuml.uml.UmlActivityNode
import dev.kuml.uml.UmlActivityNodeKind
import dev.kuml.uml.UmlClass
import dev.kuml.uml.UmlPin
import dev.kuml.uml.UmlPinDirection
import dev.kuml.uml.UmlProperty
import dev.kuml.uml.UmlTypeRef
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe

/** Wave D5: structural feature actions in the OMG XMI export, as XML structure. */
class OmgXmiStructuralFeatureActionTest :
    FunSpec({
        fun pin(
            node: String,
            name: String,
            dir: UmlPinDirection,
        ) = UmlPin(id = "$node.$name", name = name, direction = dir)

        val order =
            UmlClass(
                id = "Order",
                name = "Order",
                attributes = listOf(UmlProperty(id = "Order.items", name = "items", type = UmlTypeRef(name = "Item"), isOrdered = true)),
            )

        fun action(
            id: String,
            kind: UmlActivityNodeKind,
            feature: String,
            pins: List<UmlPin>,
            replaceAll: Boolean = false,
            removeDuplicates: Boolean = false,
        ) = UmlActivityNode(
            id = id,
            name = id,
            kind = kind,
            ownerActivityId = "A",
            featuringClassifierName = "Order",
            structuralFeatureName = feature,
            isReplaceAll = replaceAll,
            isRemoveDuplicates = removeDuplicates,
            pins = pins,
        )

        test("each action refers to the exported property and has role-named pins") {
            val result =
                export(
                    UmlActivity(id = "A", name = "A"),
                    order,
                    action(
                        "r",
                        UmlActivityNodeKind.READ_STRUCTURAL_FEATURE,
                        "items",
                        listOf(pin("r", "object", UmlPinDirection.IN), pin("r", "result", UmlPinDirection.OUT)),
                    ),
                    action("c", UmlActivityNodeKind.CLEAR_STRUCTURAL_FEATURE, "items", listOf(pin("c", "object", UmlPinDirection.IN))),
                    action(
                        "a",
                        UmlActivityNodeKind.ADD_STRUCTURAL_FEATURE_VALUE,
                        "items",
                        listOf(
                            pin("a", "object", UmlPinDirection.IN),
                            pin("a", "value", UmlPinDirection.IN),
                            pin("a", "insertAt", UmlPinDirection.IN),
                        ),
                        replaceAll = true,
                    ),
                    action(
                        "m",
                        UmlActivityNodeKind.REMOVE_STRUCTURAL_FEATURE_VALUE,
                        "items",
                        listOf(
                            pin("m", "object", UmlPinDirection.IN),
                            pin("m", "removeAt", UmlPinDirection.IN),
                            pin("m", "result", UmlPinDirection.OUT),
                        ),
                        removeDuplicates = true,
                    ),
                )
            val doc = parse(result.xml)
            assertWellFormed(doc)
            val property = doc.byName(xmiType = "uml:Property", name = "items")
            val read = doc.byName(xmiType = "uml:ReadStructuralFeatureAction", name = "r")
            read.child("structuralFeature").idref() shouldBe property.xmiId()
            read.child("object").xmiType() shouldBe "uml:InputPin"
            read.child("result").xmiType() shouldBe "uml:OutputPin"
            doc.byName(xmiType = "uml:ClearStructuralFeatureAction", name = "c").child("structuralFeature").idref() shouldBe
                property.xmiId()
            val add = doc.byName(xmiType = "uml:AddStructuralFeatureValueAction", name = "a")
            add.getAttribute("isReplaceAll") shouldBe "true"
            add.child("value").xmiType() shouldBe "uml:InputPin"
            add.child("insertAt").xmiType() shouldBe "uml:InputPin"
            val remove = doc.byName(xmiType = "uml:RemoveStructuralFeatureValueAction", name = "m")
            remove.getAttribute("isRemoveDuplicates") shouldBe "true"
            remove.child("removeAt").xmiType() shouldBe "uml:InputPin"
            remove.child("result").xmiType() shouldBe "uml:OutputPin"
        }

        test("a feature that is not in the model gets no reference, a warning and no substitute property") {
            val result =
                export(
                    UmlActivity(id = "A", name = "A"),
                    order,
                    action("r", UmlActivityNodeKind.READ_STRUCTURAL_FEATURE, "missing", listOf(pin("r", "object", UmlPinDirection.IN))),
                )
            val doc = parse(result.xml)
            assertWellFormed(doc)
            val read = doc.byName(xmiType = "uml:ReadStructuralFeatureAction", name = "r")
            read.getElementsByTagName("structuralFeature").length shouldBe 0
            result.warnings.any { it.contains("structuralFeature left out") } shouldBe true
        }
    })
