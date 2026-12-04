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
        ) = UmlInstanceSpecification(id = id, name = name, classifierId = "Item", classifierName = "Item", slots = slots)

        fun ref(id: String) = UmlSlot(definingFeatureId = "f", featureName = "content", value = UmlInstanceValue.InstanceRef(id))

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
    })
