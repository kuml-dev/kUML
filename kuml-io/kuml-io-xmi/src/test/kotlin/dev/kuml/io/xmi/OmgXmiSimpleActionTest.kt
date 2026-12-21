package dev.kuml.io.xmi

import dev.kuml.uml.UmlActivity
import dev.kuml.uml.UmlActivityNode
import dev.kuml.uml.UmlActivityNodeKind
import dev.kuml.uml.UmlPin
import dev.kuml.uml.UmlPinDirection
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe

/** Wave D3: the six simple actions in the OMG XMI export, as XML structure. */
class OmgXmiSimpleActionTest :
    FunSpec({
        fun pin(
            node: String,
            name: String,
            dir: UmlPinDirection,
        ) = UmlPin(id = "$node.$name", name = name, direction = dir)

        test("each simple action has its UML metaclass, role-named pins and metaclass specifics") {
            val result =
                export(
                    UmlActivity(id = "A", name = "A"),
                    UmlActivityNode(
                        id = "c",
                        name = "c",
                        kind = UmlActivityNodeKind.CREATE_OBJECT,
                        classifierName = "Order",
                        pins = listOf(pin("c", "result", UmlPinDirection.OUT)),
                    ),
                    UmlActivityNode(
                        id = "d",
                        name = "d",
                        kind = UmlActivityNodeKind.DESTROY_OBJECT,
                        isDestroyLinks = true,
                        isDestroyOwnedObjects = true,
                        pins = listOf(pin("d", "target", UmlPinDirection.IN)),
                    ),
                    UmlActivityNode(
                        id = "r",
                        name = "r",
                        kind = UmlActivityNodeKind.READ_SELF,
                        pins = listOf(pin("r", "result", UmlPinDirection.OUT)),
                    ),
                    UmlActivityNode(
                        id = "v",
                        name = "v",
                        kind = UmlActivityNodeKind.VALUE_SPECIFICATION,
                        valueText = "42",
                        pins = listOf(pin("v", "result", UmlPinDirection.OUT)),
                    ),
                    UmlActivityNode(
                        id = "x",
                        name = "x",
                        kind = UmlActivityNodeKind.RAISE_EXCEPTION,
                        pins = listOf(pin("x", "exception", UmlPinDirection.IN)),
                    ),
                    UmlActivityNode(
                        id = "b",
                        name = "b",
                        kind = UmlActivityNodeKind.BROADCAST_SIGNAL,
                        signalName = "Stop",
                        pins = listOf(pin("b", "reason", UmlPinDirection.IN)),
                    ),
                )
            val doc = parse(result.xml)
            assertWellFormed(doc)
            val create = doc.byName(xmiType = "uml:CreateObjectAction", name = "c")
            create.child("result").xmiType() shouldBe "uml:OutputPin"
            create.child("classifier").getAttribute("xmi:idref").isNotEmpty() shouldBe true
            val destroy = doc.byName(xmiType = "uml:DestroyObjectAction", name = "d")
            destroy.getAttribute("isDestroyLinks") shouldBe "true"
            destroy.getAttribute("isDestroyOwnedObjects") shouldBe "true"
            destroy.child("target").xmiType() shouldBe "uml:InputPin"
            doc.byName(xmiType = "uml:ReadSelfAction", name = "r").child("result").xmiType() shouldBe "uml:OutputPin"
            val value = doc.byName(xmiType = "uml:ValueSpecificationAction", name = "v")
            value.child("value").xmiType() shouldBe "uml:LiteralString"
            value.child("value").getAttribute("value") shouldBe "42"
            doc.byName(xmiType = "uml:RaiseExceptionAction", name = "x").child("exception").xmiType() shouldBe "uml:InputPin"
            val broadcast = doc.byName(xmiType = "uml:BroadcastSignalAction", name = "b")
            broadcast.child("signal").idref() shouldBe doc.byName(xmiType = "uml:Signal", name = "Stop").xmiId()
            broadcast.child("argument").xmiType() shouldBe "uml:InputPin"
        }
    })
