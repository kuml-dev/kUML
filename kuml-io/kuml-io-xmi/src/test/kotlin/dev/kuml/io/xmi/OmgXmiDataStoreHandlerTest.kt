package dev.kuml.io.xmi

import dev.kuml.uml.UmlActivity
import dev.kuml.uml.UmlActivityNode
import dev.kuml.uml.UmlActivityNodeKind
import dev.kuml.uml.UmlClass
import dev.kuml.uml.UmlExceptionHandler
import dev.kuml.uml.UmlPin
import dev.kuml.uml.UmlPinDirection
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldNotContain

/** Wave D1: data store nodes and exception handlers in the OMG XMI export. */
class OmgXmiDataStoreHandlerTest :
    FunSpec({
        fun nodes() =
            arrayOf(
                UmlActivityNode(id = "p", name = "Pay", kind = UmlActivityNodeKind.ACTION),
                UmlActivityNode(
                    id = "b",
                    name = "Refund",
                    kind = UmlActivityNodeKind.ACTION,
                    pins = listOf(UmlPin(id = "b.err", name = "err", direction = UmlPinDirection.IN)),
                ),
                UmlActivityNode(id = "d", name = "Orders", kind = UmlActivityNodeKind.DATA_STORE),
            )

        fun activity(vararg types: String) =
            UmlActivity(
                id = "A",
                name = "A",
                exceptionHandlers =
                    listOf(
                        UmlExceptionHandler(
                            id = "h 1<&>",
                            protectedNodeId = "p",
                            handlerBodyId = "b",
                            exceptionInputPinId = "b.err",
                            exceptionTypes = types.toList(),
                        ),
                    ),
            )

        test("a data store is a uml:DataStoreNode") {
            val doc = parse(export(activity("X"), *nodes()).xml)
            assertWellFormed(doc)
            doc.byName(xmiType = "uml:DataStoreNode", name = "Orders")
        }

        test("a handler is a child of the protected node with body, input pin and stub exception types") {
            val result = export(activity("PaymentError", "Timeout"), *nodes())
            val doc = parse(result.xml)
            assertWellFormed(doc)
            val protectedNode = doc.byName(xmiType = "uml:OpaqueAction", name = "Pay")
            val handler = protectedNode.child("handler")
            handler.xmiType() shouldBe "uml:ExceptionHandler"
            handler.child("handlerBody").idref() shouldBe doc.byName(xmiType = "uml:OpaqueAction", name = "Refund").xmiId()
            handler.child("exceptionInput").idref() shouldBe
                doc.ofType("uml:InputPin").single { it.getAttribute("name") == "err" }.xmiId()
            val refs = handler.childElements("exceptionType").map { it.idref() }
            refs.size shouldBe 2
            val stubs = refs.map { id -> doc.allElements().single { it.xmiId() == id } }
            stubs.map { it.getAttribute("name") } shouldBe listOf("PaymentError", "Timeout")
            stubs.forEach { it.xmiType() shouldBe "uml:Class" }
            // Hostile characters never reach an id.
            result.xml shouldNotContain "h 1<&>"
        }

        test("an exception type with the name of an exported class refers to that class") {
            val doc = parse(export(UmlClass(id = "c", name = "PaymentError"), activity("PaymentError"), *nodes()).xml)
            assertWellFormed(doc)
            val cls = doc.byName(xmiType = "uml:Class", name = "PaymentError")
            doc.ofType("uml:Class").size shouldBe 1
            doc
                .byName(xmiType = "uml:OpaqueAction", name = "Pay")
                .child("handler")
                .child("exceptionType")
                .idref() shouldBe cls.xmiId()
        }

        test("the export is deterministic") {
            export(activity("A", "B"), *nodes()).xml shouldBe export(activity("A", "B"), *nodes()).xml
        }

        test("a handler that names a missing pin is left out with a warning") {
            val bad =
                UmlActivity(
                    id = "A",
                    name = "A",
                    exceptionHandlers =
                        listOf(
                            UmlExceptionHandler(
                                id = "h",
                                protectedNodeId = "p",
                                handlerBodyId = "b",
                                exceptionInputPinId = "nope",
                                exceptionTypes = listOf("X"),
                            ),
                        ),
                )
            val result = export(bad, *nodes())
            val doc = parse(result.xml)
            doc.ofType("uml:ExceptionHandler").size shouldBe 0
            (result.warnings.any { it.contains("exception handler") }) shouldBe true
        }
    })
