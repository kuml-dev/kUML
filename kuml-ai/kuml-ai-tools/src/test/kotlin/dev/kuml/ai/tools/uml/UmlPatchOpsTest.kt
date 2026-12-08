package dev.kuml.ai.tools.uml

import dev.kuml.ai.tools.context.AnyKumlModel
import dev.kuml.uml.UmlClass
import dev.kuml.uml.UmlDataType
import dev.kuml.uml.multiplicityLabel
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.collections.shouldHaveSize
import io.kotest.matchers.nulls.shouldNotBeNull
import io.kotest.matchers.shouldBe

class UmlPatchOpsTest :
    FunSpec({

        test("pure addClass on cloned UmlModel returns model with one more class") {
            val model = AnyKumlModel.emptyUml()
            val result =
                UmlPatchOps.addClass(
                    model = model,
                    id = "order_service",
                    name = "OrderService",
                    stereotype = null,
                    isAbstract = false,
                )
            result.elements shouldHaveSize 1
            result.elements[0].name shouldBe "OrderService"
        }

        test("a data type can be added, receives attributes and operations, and can be renamed") {
            val withType = UmlPatchOps.addDataType(model = AnyKumlModel.emptyUml(), id = "money", name = "Money")
            withType.elements[0] shouldBe UmlDataType(id = "money", name = "Money")
            val withAttr =
                UmlPatchOps.addAttribute(
                    model = withType,
                    classifierId = "money",
                    attrId = "money_amount",
                    attrName = "amount",
                    typeName = "Int",
                    visibility = dev.kuml.uml.Visibility.PRIVATE,
                    defaultValue = null,
                )
            withAttr.shouldNotBeNull()
            (withAttr.elements[0] as UmlDataType).attributes shouldHaveSize 1
            val withOp =
                UmlPatchOps.addOperation(
                    model = withAttr,
                    classifierId = "money",
                    opId = "money_plus",
                    opName = "plus",
                    parameters = emptyList(),
                    returnType = null,
                    visibility = dev.kuml.uml.Visibility.PUBLIC,
                )
            withOp.shouldNotBeNull()
            (withOp.elements[0] as UmlDataType).operations shouldHaveSize 1
            val renamed = UmlPatchOps.renameElement(model = withOp, elementId = "money", newName = "Amount")
            renamed.shouldNotBeNull()
            (renamed.first.elements[0] as UmlDataType).name shouldBe "Amount"
        }

        test("pure addAttribute updates the classifier in place") {
            val model = AnyKumlModel.emptyUml()
            val withClass = UmlPatchOps.addClass(model = model, id = "order", name = "Order", stereotype = null, isAbstract = false)
            val withAttr =
                UmlPatchOps.addAttribute(
                    model = withClass,
                    classifierId = "order",
                    attrId = "order_id",
                    attrName = "id",
                    typeName = "String",
                    visibility = dev.kuml.uml.Visibility.PRIVATE,
                    defaultValue = null,
                )
            withAttr.shouldNotBeNull()
            val cls = withAttr.elements[0] as UmlClass
            cls.attributes shouldHaveSize 1
            cls.attributes[0].name shouldBe "id"
        }

        test("pure remove cascades to dangling relationships") {
            val model = AnyKumlModel.emptyUml()
            val withClasses =
                UmlPatchOps.addClass(
                    model = UmlPatchOps.addClass(model = model, id = "cls_a", name = "A", stereotype = null, isAbstract = false),
                    id = "cls_b",
                    name = "B",
                    stereotype = null,
                    isAbstract = false,
                )
            val withAssoc =
                UmlPatchOps.addAssociation(
                    model = withClasses,
                    assocId = "assoc_ab",
                    sourceId = "cls_a",
                    targetId = "cls_b",
                    name = null,
                    sourceMultiplicity = dev.kuml.uml.Multiplicity(),
                    targetMultiplicity = dev.kuml.uml.Multiplicity(),
                )
            withAssoc.relationships shouldHaveSize 1
            // Remove class A — should cascade-remove the association
            val afterRemove = UmlPatchOps.removeElement(model = withAssoc, elementId = "cls_a")
            afterRemove.shouldNotBeNull()
            afterRemove.elements shouldHaveSize 1 // only B remains
            afterRemove.relationships shouldHaveSize 0 // association removed
        }

        test("pure rename leaves id unchanged") {
            val model = AnyKumlModel.emptyUml()
            val withClass = UmlPatchOps.addClass(model = model, id = "old_name", name = "OldName", stereotype = null, isAbstract = false)
            val (renamed, oldName) = UmlPatchOps.renameElement(model = withClass, elementId = "old_name", newName = "NewName")!!
            oldName shouldBe "OldName"
            renamed.elements[0].id shouldBe "old_name" // id unchanged
            renamed.elements[0].name shouldBe "NewName"
        }

        test("pure addAssociation injects multiplicity defaults") {
            val model = AnyKumlModel.emptyUml()
            val withClasses =
                UmlPatchOps.addClass(
                    model = UmlPatchOps.addClass(model = model, id = "src", name = "Source", stereotype = null, isAbstract = false),
                    id = "tgt",
                    name = "Target",
                    stereotype = null,
                    isAbstract = false,
                )
            val withAssoc =
                UmlPatchOps.addAssociation(
                    model = withClasses,
                    assocId = "a1",
                    sourceId = "src",
                    targetId = "tgt",
                    name = null,
                    sourceMultiplicity = dev.kuml.uml.Multiplicity(),
                    targetMultiplicity = dev.kuml.uml.Multiplicity(),
                )
            withAssoc.relationships shouldHaveSize 1
            val assoc = withAssoc.relationships[0] as dev.kuml.uml.UmlAssociation
            assoc.ends shouldHaveSize 2
        }

        test("addAssociation marks only the flagged end as explicit") {
            val base =
                UmlPatchOps.addClass(
                    model =
                        UmlPatchOps.addClass(
                            model = AnyKumlModel.emptyUml(),
                            id = "a",
                            name = "A",
                            stereotype = null,
                            isAbstract = false,
                        ),
                    id = "b",
                    name = "B",
                    stereotype = null,
                    isAbstract = false,
                )
            val one = dev.kuml.uml.Multiplicity(lower = 1, upper = 1)
            val flagged =
                UmlPatchOps
                    .addAssociation(
                        model = base,
                        assocId = "x",
                        sourceId = "a",
                        targetId = "b",
                        name = null,
                        sourceMultiplicity = one,
                        targetMultiplicity = dev.kuml.uml.Multiplicity(),
                        sourceMultiplicityExplicit = true,
                    ).relationships[0] as dev.kuml.uml.UmlAssociation
            flagged.ends[0].multiplicityExplicit shouldBe true
            flagged.ends[0].multiplicityLabel() shouldBe "1"
            flagged.ends[1].multiplicityExplicit shouldBe false
            flagged.ends[1].multiplicityLabel() shouldBe null

            val defaults =
                UmlPatchOps
                    .addAssociation(
                        model = base,
                        assocId = "y",
                        sourceId = "a",
                        targetId = "b",
                        name = null,
                        sourceMultiplicity = one,
                        targetMultiplicity = one,
                    ).relationships[0] as dev.kuml.uml.UmlAssociation
            defaults.ends.map { it.multiplicityExplicit } shouldBe listOf(false, false)
        }
    })
