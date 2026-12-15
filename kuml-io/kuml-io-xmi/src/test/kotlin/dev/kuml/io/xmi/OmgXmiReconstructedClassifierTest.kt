package dev.kuml.io.xmi

import dev.kuml.uml.UmlAssociation
import dev.kuml.uml.UmlAssociationEnd
import dev.kuml.uml.UmlClass
import dev.kuml.uml.UmlInstanceSpecification
import dev.kuml.uml.UmlInstanceValue
import dev.kuml.uml.UmlLink
import dev.kuml.uml.UmlProperty
import dev.kuml.uml.UmlSlot
import dev.kuml.uml.UmlTypeRef
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.collections.shouldContain
import io.kotest.matchers.collections.shouldContainExactly
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import org.w3c.dom.Document
import org.w3c.dom.Element

private fun slot(
    feature: String,
    value: String,
    type: String? = "String",
    owner: String = "Customer",
) = UmlSlot(
    definingFeatureId = "$owner::$feature",
    featureName = feature,
    values = listOf(UmlInstanceValue.Literal(value)),
    featureType = type,
)

private fun obj(
    id: String,
    classifier: String?,
    slots: List<UmlSlot> = emptyList(),
    classifierId: String? = classifier,
) = UmlInstanceSpecification(
    id = id,
    name = id,
    classifierIds = listOfNotNull(classifierId),
    classifierNames = listOfNotNull(classifier),
    slots = slots,
)

private fun Document.classes(name: String): List<Element> = ofType("uml:Class").filter { it.getAttribute("name") == name }

private fun Element.attributeNames(): List<String> = childElements("ownedAttribute").map { it.getAttribute("name") }

class OmgXmiReconstructedClassifierTest :
    FunSpec({

        fun snapshot() =
            arrayOf(
                obj(
                    id = "c1",
                    classifier = "Customer",
                    slots = listOf(slot(feature = "id", value = "7", type = "UUID"), slot(feature = "name", value = "Ann")),
                ),
                obj(
                    id = "o1",
                    classifier = "Order",
                    slots =
                        listOf(
                            slot(feature = "total", value = "9", type = "BigDecimal", owner = "Order"),
                            slot(feature = "count", value = "2", type = "Int", owner = "Order"),
                        ),
                ),
                obj(id = "i1", classifier = "OrderItem", slots = listOf(slot(feature = "sku", value = "a", owner = "OrderItem"))),
                obj(id = "i2", classifier = "OrderItem", slots = listOf(slot(feature = "sku", value = "b", owner = "OrderItem"))),
                UmlLink(
                    id = "l1",
                    associationId = "placed",
                    sourceInstanceId = "c1",
                    targetInstanceId = "o1",
                    sourceRoleName = "customer",
                    targetRoleName = "orders",
                    navigable = true,
                ),
                UmlLink(
                    id = "l2",
                    associationId = "has",
                    sourceInstanceId = "o1",
                    targetInstanceId = "i1",
                    targetRoleName = "items",
                    navigable = true,
                ),
                UmlLink(
                    id = "l3",
                    associationId = "has",
                    sourceInstanceId = "o1",
                    targetInstanceId = "i2",
                    targetRoleName = "items",
                    navigable = true,
                ),
            )

        test("a pure object diagram gets one class per classifier, attributes from slots and associations for links") {
            val result = export(*snapshot())
            val doc = parse(result.xml)
            assertWellFormed(doc)
            listOf("Customer", "Order", "OrderItem").forEach { doc.classes(it).size shouldBe 1 }
            doc.classes("Customer").single().attributeNames() shouldContainExactly listOf("id", "name")
            doc.classes("OrderItem").single().attributeNames() shouldContainExactly listOf("sku")
            val instances = doc.ofType("uml:InstanceSpecification")
            instances.size shouldBe 7
            instances.take(4).forEach { it.childElements("classifier").size shouldBe 1 }
            // Slots: 2 + 2 + 1 + 1 for objects, 2 each for three links.
            doc.ofType("uml:Slot").size shouldBe 6 + 6
            doc.ofType("uml:Slot").forEach { it.childElements("definingFeature").size shouldBe 1 }
            val associations = doc.ofType("uml:Association")
            associations.size shouldBe 2
            associations.forEach { it.childElements("memberEnd").size shouldBe 2 }
            doc.ofType("uml:Property").map { it.getAttribute("name") } shouldContain "orders"
            doc.ofType("uml:Property").map { it.getAttribute("name") } shouldContain "customer"
        }

        test("reconstructed classes carry a note and a warning once each") {
            val result = export(*snapshot())
            val doc = parse(result.xml)
            doc
                .classes("Customer")
                .single()
                .child("ownedComment")
                .child("body")
                .textContent shouldContain "Reconstructed by kUML"
            result.warnings.count { it.contains("classifier 'OrderItem' is not declared") } shouldBe 1
            result.warnings.none { it.contains("role names and navigability") } shouldBe true
        }

        test("a declared classifier wins and is not duplicated") {
            val customer =
                UmlClass(
                    id = "Customer",
                    name = "Customer",
                    attributes = listOf(UmlProperty(id = "Customer::name", name = "name", type = UmlTypeRef(name = "String"))),
                )
            val result = export(customer, *snapshot().filterNot { it is UmlLink }.toTypedArray())
            val doc = parse(result.xml)
            assertWellFormed(doc)
            doc.classes("Customer").size shouldBe 1
            doc
                .classes("Customer")
                .single()
                .childElements("ownedComment")
                .size shouldBe 0
            doc.classes("Customer").single().attributeNames() shouldContainExactly listOf("name")
            doc.classes("Order").size shouldBe 1
            result.warnings.none { it.contains("classifier 'Customer' is not declared") } shouldBe true
        }

        test("a fully declared model gets no reconstruction") {
            val person = UmlClass(id = "Person", name = "Person")
            val assoc =
                UmlAssociation(
                    id = "knows",
                    name = "knows",
                    ends = listOf(UmlAssociationEnd(typeId = "Person", role = "a"), UmlAssociationEnd(typeId = "Person", role = "b")),
                )
            val result =
                export(
                    person,
                    assoc,
                    obj(id = "x", classifier = "Person"),
                    obj(id = "y", classifier = "Person"),
                    UmlLink(id = "l", associationId = "knows", sourceInstanceId = "x", targetInstanceId = "y"),
                )
            assertWellFormed(parse(result.xml))
            result.xml.contains("Reconstructed by kUML") shouldBe false
            result.warnings.none { it.contains("reconstructed") } shouldBe true
        }

        test("references resolve when ids collide and when two classifiers share a name") {
            val result =
                export(
                    obj(id = "Thing", classifier = "Thing", classifierId = "Thing"),
                    obj(id = "a", classifier = "Same", classifierId = "id-1"),
                    obj(id = "b", classifier = "Same", classifierId = "id-2"),
                )
            val doc = parse(result.xml)
            assertWellFormed(doc)
            doc.classes("Same").size shouldBe 2
            doc.ofType("uml:InstanceSpecification").forEach { it.childElements("classifier").size shouldBe 1 }
        }

        test("hostile names are escaped and warnings are bounded and free of control characters") {
            val hostile = "A<&>\"\u0000\u001B" + "x".repeat(200)
            val result =
                export(
                    obj(id = "h", classifier = hostile, slots = listOf(slot(feature = "f<&>\u0000", value = "v", owner = hostile))),
                )
            val doc = parse(result.xml)
            assertWellFormed(doc)
            result.xml.contains("\u0000") shouldBe false
            result.xml.contains("\u001B") shouldBe false
            result.warnings.forEach { w -> w.any { it.isISOControl() } shouldBe false }
            result.warnings.filter { it.contains("is not declared in the diagram") }.forEach { (it.length < 400) shouldBe true }
        }

        test("a second classifier of an instance: attributes land on the first reconstructed class") {
            val declared = UmlClass(id = "Known", name = "Known")
            val instance =
                UmlInstanceSpecification(
                    id = "m",
                    name = "m",
                    classifierIds = listOf("Known", "Unknown"),
                    classifierNames = listOf("Known", "Unknown"),
                    slots = listOf(slot(feature = "f", value = "1", owner = "Unknown")),
                )
            val doc = parse(export(declared, instance).xml)
            assertWellFormed(doc)
            doc.byName(xmiType = "uml:InstanceSpecification", name = "m").childElements("classifier").size shouldBe 2
            doc.classes("Unknown").single().attributeNames() shouldContainExactly listOf("f")
            doc.classes("Known").single().attributeNames() shouldContainExactly emptyList()
        }

        test("export is deterministic") {
            export(*snapshot()).xml shouldBe export(*snapshot()).xml
        }

        test("slots without values or feature names create no attribute; blank id and name are skipped") {
            val empty = UmlSlot(definingFeatureId = "K::e", featureName = "e", values = emptyList())
            val unnamed = UmlSlot(definingFeatureId = "K::u", featureName = "", values = listOf(UmlInstanceValue.Literal("1")))
            val doc =
                parse(
                    export(
                        obj(id = "a", classifier = "K", slots = listOf(empty, unnamed)),
                        UmlInstanceSpecification(id = "b", name = "b", classifierIds = listOf(""), classifierNames = listOf("")),
                    ).xml,
                )
            assertWellFormed(doc)
            doc.classes("K").single().attributeNames() shouldBe emptyList()
            doc.ofType("uml:Class").size shouldBe 1
        }
    })
