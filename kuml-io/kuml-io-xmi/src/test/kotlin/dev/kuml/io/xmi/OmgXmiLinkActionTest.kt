package dev.kuml.io.xmi

import dev.kuml.uml.UmlActivity
import dev.kuml.uml.UmlActivityNode
import dev.kuml.uml.UmlActivityNodeKind
import dev.kuml.uml.UmlAssociation
import dev.kuml.uml.UmlAssociationEnd
import dev.kuml.uml.UmlClass
import dev.kuml.uml.UmlLinkEndData
import dev.kuml.uml.UmlPin
import dev.kuml.uml.UmlPinDirection
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe

/** Wave D6: association actions in the OMG XMI export, as XML structure. */
class OmgXmiLinkActionTest :
    FunSpec({
        fun pin(
            node: String,
            name: String,
            dir: UmlPinDirection,
        ) = UmlPin(id = "$node.$name", name = name, direction = dir)

        val order = UmlClass(id = "Order", name = "Order")
        val customer = UmlClass(id = "Customer", name = "Customer")
        val places =
            UmlAssociation(
                id = "Places",
                name = "Places",
                ends =
                    listOf(
                        UmlAssociationEnd(typeId = "Order", role = "order"),
                        UmlAssociationEnd(typeId = "Customer", role = "customer"),
                    ),
            )

        val create =
            UmlActivityNode(
                id = "c",
                name = "c",
                kind = UmlActivityNodeKind.CREATE_LINK,
                ownerActivityId = "A",
                associationName = "Places",
                pins =
                    listOf(
                        pin("c", "order", UmlPinDirection.IN),
                        pin("c", "order.insertAt", UmlPinDirection.IN),
                        pin("c", "customer", UmlPinDirection.IN),
                    ),
                linkEnds =
                    listOf(
                        UmlLinkEndData(endName = "order", valuePinId = "c.order", positionPinId = "c.order.insertAt"),
                        UmlLinkEndData(endName = "customer", valuePinId = "c.customer", isReplaceAll = true),
                    ),
            )
        val destroy =
            UmlActivityNode(
                id = "d",
                name = "d",
                kind = UmlActivityNodeKind.DESTROY_LINK,
                ownerActivityId = "A",
                associationName = "Places",
                pins = listOf(pin("d", "customer", UmlPinDirection.IN), pin("d", "customer.destroyAt", UmlPinDirection.IN)),
                linkEnds =
                    listOf(
                        UmlLinkEndData(
                            endName = "customer",
                            valuePinId = "d.customer",
                            positionPinId = "d.customer.destroyAt",
                            isDestroyDuplicates = true,
                        ),
                    ),
            )
        val read =
            UmlActivityNode(
                id = "r",
                name = "r",
                kind = UmlActivityNodeKind.READ_LINK,
                ownerActivityId = "A",
                associationName = "Places",
                pins = listOf(pin("r", "order", UmlPinDirection.IN), pin("r", "result", UmlPinDirection.OUT)),
                linkEnds = listOf(UmlLinkEndData(endName = "order", valuePinId = "r.order"), UmlLinkEndData(endName = "customer")),
            )
        val clear =
            UmlActivityNode(
                id = "x",
                name = "x",
                kind = UmlActivityNodeKind.CLEAR_ASSOCIATION,
                ownerActivityId = "A",
                associationName = "Places",
                pins = listOf(pin("x", "object", UmlPinDirection.IN)),
            )

        test("each action refers to the exported association and member ends, and has role-named pins") {
            val result = export(UmlActivity(id = "A", name = "A"), order, customer, places, create, destroy, read, clear)
            val doc = parse(result.xml)
            assertWellFormed(doc)
            val association = doc.byName(xmiType = "uml:Association", name = "Places")
            val ends = doc.allElements().filter { it.xmiType() == "uml:Property" }
            val orderEnd = ends.single { it.getAttribute("name") == "order" }
            val customerEnd = ends.single { it.getAttribute("name") == "customer" }

            val createNode = doc.byName(xmiType = "uml:CreateLinkAction", name = "c")
            val data = createNode.childElements("endData")
            data.map { it.xmiType() } shouldBe listOf("uml:LinkEndCreationData", "uml:LinkEndCreationData")
            data[0].child("end").idref() shouldBe orderEnd.xmiId()
            data[1].child("end").idref() shouldBe customerEnd.xmiId()
            data[1].getAttribute("isReplaceAll") shouldBe "true"
            data[0].child("insertAt").idref() shouldBe createNode.childElements("inputValue")[1].xmiId()
            data[0].child("value").idref() shouldBe createNode.childElements("inputValue")[0].xmiId()
            createNode.childElements("inputValue").size shouldBe 3

            val destroyNode = doc.byName(xmiType = "uml:DestroyLinkAction", name = "d")
            val dd = destroyNode.child("endData")
            dd.xmiType() shouldBe "uml:LinkEndDestructionData"
            dd.getAttribute("isDestroyDuplicates") shouldBe "true"
            dd.child("destroyAt").idref() shouldBe destroyNode.childElements("inputValue")[1].xmiId()

            val readNode = doc.byName(xmiType = "uml:ReadLinkAction", name = "r")
            readNode.childElements("endData").map { it.xmiType() } shouldBe listOf("uml:LinkEndData", "uml:LinkEndData")
            readNode.childElements("endData")[1].childElements("value").size shouldBe 0
            readNode.child("result").xmiType() shouldBe "uml:OutputPin"

            val clearNode = doc.byName(xmiType = "uml:ClearAssociationAction", name = "x")
            clearNode.child("association").idref() shouldBe association.xmiId()
            clearNode.child("object").xmiType() shouldBe "uml:InputPin"
        }

        test("an association that is not in the model gets no reference, a bounded warning and no substitute") {
            val result = export(UmlActivity(id = "A", name = "A"), order, customer, create, clear)
            val doc = parse(result.xml)
            assertWellFormed(doc)
            doc.byName(xmiType = "uml:CreateLinkAction", name = "c").childElements("endData").size shouldBe 0
            doc.byName(xmiType = "uml:ClearAssociationAction", name = "x").childElements("association").size shouldBe 0
            result.warnings.any { it.contains("link end data left out") } shouldBe true
            result.warnings.any { it.contains("association left out") } shouldBe true
        }

        test("a name shared by two associations is not resolved") {
            val twin = places.copy(id = "Places2")
            val result = export(UmlActivity(id = "A", name = "A"), order, customer, places, twin, clear)
            parse(result.xml).byName(xmiType = "uml:ClearAssociationAction", name = "x").childElements("association").size shouldBe 0
        }
    })
