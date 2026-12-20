package dev.kuml.io.xmi

import dev.kuml.uml.UmlActivity
import dev.kuml.uml.UmlActivityEdge
import dev.kuml.uml.UmlActivityNode
import dev.kuml.uml.UmlActivityNodeKind
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe

/** UML conformance wave 79: send signal and accept event actions in the OMG XMI export. */
class OmgXmiEventActionTest :
    FunSpec({
        fun event(
            id: String,
            kind: UmlActivityNodeKind,
            signal: String? = null,
            time: String? = null,
            name: String = id,
        ) = UmlActivityNode(id = id, name = name, kind = kind, signalName = signal, timeExpression = time)

        test("send signal action refers to a packaged signal and has the required target pin") {
            val result = export(UmlActivity(id = "A", name = "A"), event("s", UmlActivityNodeKind.SEND_SIGNAL, signal = "Order"))
            val doc = parse(result.xml)
            assertWellFormed(doc)
            val send = doc.byName(xmiType = "uml:SendSignalAction", name = "s")
            send.child("signal").idref() shouldBe doc.byName(xmiType = "uml:Signal", name = "Order").xmiId()
            send.child("target").xmiType() shouldBe "uml:InputPin"
            send.child("target").getAttribute("name") shouldBe "target"
        }

        test("accept event action has a trigger with a signal event; one signal and one event per name") {
            val result =
                export(
                    UmlActivity(id = "A", name = "A"),
                    event("a1", UmlActivityNodeKind.ACCEPT_EVENT, signal = "Cancel"),
                    event("a2", UmlActivityNodeKind.ACCEPT_EVENT, signal = "Cancel"),
                    event("s", UmlActivityNodeKind.SEND_SIGNAL, signal = "Cancel"),
                )
            val doc = parse(result.xml)
            assertWellFormed(doc)
            val signalEvent = doc.byName(xmiType = "uml:SignalEvent", name = "Cancel")
            val signal = doc.byName(xmiType = "uml:Signal", name = "Cancel")
            signalEvent.child("signal").idref() shouldBe signal.xmiId()
            for (id in listOf("a1", "a2")) {
                val trigger = doc.byName(xmiType = "uml:AcceptEventAction", name = id).child("trigger")
                trigger.xmiType() shouldBe "uml:Trigger"
                trigger.child("event").idref() shouldBe signalEvent.xmiId()
            }
            doc.byName(xmiType = "uml:SendSignalAction", name = "s").child("signal").idref() shouldBe signal.xmiId()
            doc.ofType("uml:Signal").size shouldBe 1
        }

        test("a signal name with a parameter list is the same signal for sending and accepting") {
            val result =
                export(
                    UmlActivity(id = "A", name = "A"),
                    event("s", UmlActivityNodeKind.SEND_SIGNAL, signal = "Foo(x)"),
                    event("a", UmlActivityNodeKind.ACCEPT_EVENT, signal = "Foo(y)"),
                )
            val doc = parse(result.xml)
            assertWellFormed(doc)
            doc.ofType("uml:Signal").size shouldBe 1
            doc.byName(xmiType = "uml:SendSignalAction", name = "s").child("signal").idref() shouldBe
                doc.byName(xmiType = "uml:Signal", name = "Foo").xmiId()
        }

        test("accept time event action has a time event with the expression; 'after' makes it relative") {
            val result =
                export(
                    UmlActivity(id = "A", name = "A"),
                    event("w", UmlActivityNodeKind.ACCEPT_TIME_EVENT, time = "after 5 min"),
                    event("t", UmlActivityNodeKind.ACCEPT_TIME_EVENT, time = "at 18:00"),
                )
            val doc = parse(result.xml)
            assertWellFormed(doc)
            val events = doc.ofType("uml:TimeEvent")
            events.size shouldBe 2
            val relative =
                doc
                    .byName(xmiType = "uml:AcceptEventAction", name = "w")
                    .child("trigger")
                    .child("event")
                    .idref()
            val w = events.single { it.xmiId() == relative }
            w.getAttribute("isRelative") shouldBe "true"
            w
                .child("when")
                .child("expr")
                .child("body")
                .textContent shouldBe "after 5 min"
            events.single { it.xmiId() != relative }.hasAttribute("isRelative") shouldBe false
        }

        test("a missing signal or time expression is warned and left out, the node stays") {
            val result =
                export(
                    UmlActivity(id = "A", name = "A"),
                    event("s", UmlActivityNodeKind.SEND_SIGNAL),
                    event("a", UmlActivityNodeKind.ACCEPT_EVENT),
                )
            val doc = parse(result.xml)
            assertWellFormed(doc)
            doc.byName(xmiType = "uml:SendSignalAction", name = "s").childElements("signal").size shouldBe 0
            doc.byName(xmiType = "uml:AcceptEventAction", name = "a").childElements("trigger").size shouldBe 0
            result.warnings.any { it.contains("names no signal") } shouldBe true
            result.warnings.any { it.contains("trigger left out") } shouldBe true
        }

        test("an accept event action may be the source of an interrupting edge") {
            val result =
                export(
                    UmlActivity(id = "A", name = "A"),
                    event("a", UmlActivityNodeKind.ACCEPT_EVENT, signal = "Cancel"),
                    UmlActivityNode(id = "x", name = "x", kind = UmlActivityNodeKind.ACTION),
                    UmlActivityEdge(id = "e", sourceId = "a", targetId = "x"),
                )
            val doc = parse(result.xml)
            assertWellFormed(doc)
            doc
                .byName(xmiType = "uml:Activity", name = "A")
                .child("edge")
                .child("source")
                .idref() shouldBe
                doc.byName(xmiType = "uml:AcceptEventAction", name = "a").xmiId()
        }
    })
