package dev.kuml.uml

import dev.kuml.uml.constraint.UmlFindingCodes
import dev.kuml.uml.constraint.UmlReferenceChecks
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.collections.shouldHaveSize
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain

class UmlInstanceValueFormatTest :
    FunSpec({

        fun instance(
            id: String,
            name: String,
            slots: List<UmlSlot> = emptyList(),
        ) = UmlInstanceSpecification(id = id, name = name, classifierIds = listOf("Item"), classifierNames = listOf("Item"), slots = slots)

        fun ref(id: String) = UmlSlot(definingFeatureId = "f", featureName = "content", values = listOf(UmlInstanceValue.InstanceRef(id)))

        val named = instance(id = "first@Item", name = "first")
        val anonymous = instance(id = "anon@Item", name = "")
        val nested = instance(id = "deep@Item", name = "deep")
        val index =
            UmlInstanceValueFormat.instancesById(
                listOf(named, anonymous, UmlPackage(id = "p", name = "p", members = listOf(nested))),
            )

        test("a reference shows the instance name") {
            UmlInstanceValueFormat.slotText(slot = ref("first@Item"), instancesById = index) shouldBe "content = first"
        }

        test("an anonymous instance shows its classifier") {
            UmlInstanceValueFormat.slotText(slot = ref("anon@Item"), instancesById = index) shouldBe "content = :Item"
        }

        test("an instance inside a package is found") {
            UmlInstanceValueFormat.slotText(slot = ref("deep@Item"), instancesById = index) shouldBe "content = deep"
        }

        test("an unresolved reference keeps the raw ID without an arrow") {
            UmlInstanceValueFormat.slotText(slot = ref("missing"), instancesById = index) shouldBe "content = missing"
        }

        fun typed(
            value: UmlInstanceValue,
            type: String?,
        ) = UmlSlot(definingFeatureId = "f", featureName = "n", values = listOf(value), featureType = type)

        test("UML-0033: a typed slot shows name : Type = value") {
            UmlInstanceValueFormat.slotText(
                slot = typed(UmlInstanceValue.Literal("1"), "Integer"),
                instancesById = index,
            ) shouldBe "n : Integer = 1"
        }

        test("UML-0033: a typed null slot") {
            UmlInstanceValueFormat.slotText(
                slot = typed(UmlInstanceValue.Null, "Integer"),
                instancesById = index,
            ) shouldBe "n : Integer = null"
        }

        test("UML-0033: a typed reference slot") {
            val slot =
                UmlSlot(
                    definingFeatureId = "f",
                    featureName = "content",
                    values = listOf(UmlInstanceValue.InstanceRef("first@Item")),
                    featureType = "Item",
                )
            UmlInstanceValueFormat.slotText(slot = slot, instancesById = index) shouldBe "content : Item = first"
        }

        test("UML-0033: showType = false omits the type") {
            UmlInstanceValueFormat.slotText(
                slot = typed(UmlInstanceValue.Literal("1"), "Integer"),
                instancesById = index,
                showType = false,
            ) shouldBe "n = 1"
        }

        test("UML-0033: a blank or missing type is not drawn") {
            UmlInstanceValueFormat.slotText(slot = typed(UmlInstanceValue.Literal("1"), "  "), instancesById = index) shouldBe "n = 1"
            UmlInstanceValueFormat.slotText(slot = typed(UmlInstanceValue.Literal("1"), null), instancesById = index) shouldBe "n = 1"
        }

        test("literal and null values are unchanged") {
            UmlInstanceValueFormat.valueText(value = UmlInstanceValue.Literal("42"), instancesById = index) shouldBe "42"
            UmlInstanceValueFormat.valueText(value = UmlInstanceValue.Null, instancesById = index) shouldBe "null"
        }

        test("an unresolved reference is reported once as KUML-UML-W001") {
            val holder = instance(id = "h@Holder", name = "h", slots = listOf(ref("missing"), ref("first@Item")))
            val findings = UmlReferenceChecks.unresolvedInstanceRefs(listOf(named, holder))
            findings shouldHaveSize 1
            findings.single().code shouldBe UmlFindingCodes.UNRESOLVED_INSTANCE_REF
            findings.single().message shouldContain "missing"
        }

        test("findings are capped") {
            val holder = instance(id = "h", name = "h", slots = List(UmlReferenceChecks.MAX_FINDINGS + 5) { ref("missing$it") })
            UmlReferenceChecks.unresolvedInstanceRefs(listOf(holder)) shouldHaveSize UmlReferenceChecks.MAX_FINDINGS + 1
        }

        test("a dangling instance value is reported, a valid one (also in a package) is not") {
            val dangling = instance(id = "h", name = "h").copy(specification = UmlInstanceValue.InstanceRef("missing"))
            val finding = UmlReferenceChecks.unresolvedInstanceRefs(listOf(dangling)).single()
            finding.code shouldBe UmlFindingCodes.UNRESOLVED_INSTANCE_REF
            finding.subjectId shouldBe "h"
            finding.message shouldBe "specification of instance 'h' refers to 'missing', which is not an instance of this diagram."

            val valid = instance(id = "h", name = "h").copy(specification = UmlInstanceValue.InstanceRef("deep@Item"))
            val pkg = UmlPackage(id = "p", name = "p", members = listOf(nested))
            UmlReferenceChecks.unresolvedInstanceRefs(listOf(valid, pkg)) shouldHaveSize 0
        }

        test("a dangling value and a dangling slot are two findings") {
            val both =
                instance(id = "h", name = "h", slots = listOf(ref("gone")))
                    .copy(specification = UmlInstanceValue.InstanceRef("missing"))
            UmlReferenceChecks.unresolvedInstanceRefs(listOf(both)) shouldHaveSize 2
        }
    })
