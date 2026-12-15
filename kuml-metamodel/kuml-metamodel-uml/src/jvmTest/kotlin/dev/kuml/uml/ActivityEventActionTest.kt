package dev.kuml.uml

import dev.kuml.core.model.KumlElement
import dev.kuml.uml.constraint.ActivityEventActionChecks
import dev.kuml.uml.constraint.ActivityParameterChecks
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import kotlinx.serialization.json.Json

/** UML conformance wave 79: send signal, accept event and accept time event actions; JSON, display name and `KUML-UML-E061`. */
class ActivityEventActionTest :
    FunSpec(body = {
        val json =
            Json {
                serializersModule = UmlSerializersModule
                classDiscriminator = "@type"
            }

        fun node(
            id: String,
            kind: UmlActivityNodeKind,
            name: String = id,
            signal: String? = null,
            time: String? = null,
        ) = UmlActivityNode(id = id, name = name, kind = kind, signalName = signal, timeExpression = time)

        fun errors(vararg elements: KumlElement) =
            ActivityParameterChecks.check(elements.toList()).filter { it.code == ActivityEventActionChecks.EVENT_ACTION_INVALID }

        test("JSON of an action without the new fields stays byte-identical") {
            val n = UmlActivityNode(id = "a", name = "a", kind = UmlActivityNodeKind.ACTION)
            Json.encodeToString(UmlActivityNode.serializer(), n) shouldBe """{"id":"a","name":"a","kind":"ACTION"}"""
        }

        test("signalName and timeExpression round-trip through JSON and the polymorphic module") {
            val send = node("s", UmlActivityNodeKind.SEND_SIGNAL, signal = "Order")
            Json.encodeToString(UmlActivityNode.serializer(), send) shouldBe
                """{"id":"s","name":"s","kind":"SEND_SIGNAL","signalName":"Order"}"""
            val wait = node("w", UmlActivityNodeKind.ACCEPT_TIME_EVENT, time = "after 5 min")
            Json.encodeToString(UmlActivityNode.serializer(), wait) shouldBe
                """{"id":"w","name":"w","kind":"ACCEPT_TIME_EVENT","timeExpression":"after 5 min"}"""
            for (n in listOf(send, wait, node("a", UmlActivityNodeKind.ACCEPT_EVENT, signal = "Cancel"))) {
                json.decodeFromString(UmlElement.serializer(), json.encodeToString(UmlElement.serializer(), n)) shouldBe n
            }
        }

        test("the display name falls back to the signal or the time expression only for a blank name") {
            node("s", UmlActivityNodeKind.SEND_SIGNAL, name = "", signal = "Order").displayName(emptyMap()) shouldBe "Order"
            node("a", UmlActivityNodeKind.ACCEPT_EVENT, name = " ", signal = "Cancel").displayName(emptyMap()) shouldBe "Cancel"
            node("w", UmlActivityNodeKind.ACCEPT_TIME_EVENT, name = "", time = "at 18:00").displayName(emptyMap()) shouldBe "at 18:00"
            node("s", UmlActivityNodeKind.SEND_SIGNAL, name = "Notify", signal = "Order").displayName(emptyMap()) shouldBe "Notify"
            node("x", UmlActivityNodeKind.ACTION, name = "", signal = "Order").displayName(emptyMap()) shouldBe ""
        }

        test("isEventAction covers exactly the three new kinds") {
            UmlActivityNodeKind.entries.filter { it.isEventAction } shouldBe
                listOf(UmlActivityNodeKind.SEND_SIGNAL, UmlActivityNodeKind.ACCEPT_EVENT, UmlActivityNodeKind.ACCEPT_TIME_EVENT)
        }

        test("valid event actions give no E061") {
            errors(
                node("s", UmlActivityNodeKind.SEND_SIGNAL, signal = "Order"),
                node("a", UmlActivityNodeKind.ACCEPT_EVENT, signal = "Cancel"),
                node("w", UmlActivityNodeKind.ACCEPT_TIME_EVENT, time = "after 5 min"),
            ) shouldBe emptyList()
        }

        test("E061: a send signal or accept event action without a signal") {
            errors(node("s", UmlActivityNodeKind.SEND_SIGNAL)).map { it.subjectId } shouldBe listOf("s")
            errors(node("a", UmlActivityNodeKind.ACCEPT_EVENT, signal = "  ")).map { it.subjectId } shouldBe listOf("a")
        }

        test("E061: an accept time event action without a time expression") {
            errors(node("w", UmlActivityNodeKind.ACCEPT_TIME_EVENT)).map { it.subjectId } shouldBe listOf("w")
            errors(node("w", UmlActivityNodeKind.ACCEPT_TIME_EVENT, signal = "X", time = "after 1 s")).size shouldBe 1
        }

        test("E061: a signal or time expression on a node of another kind") {
            errors(node("n", UmlActivityNodeKind.ACTION, signal = "Order")).size shouldBe 1
            errors(node("n", UmlActivityNodeKind.ACCEPT_EVENT, signal = "Order", time = "after 1 s")).size shouldBe 1
            errors(node("n", UmlActivityNodeKind.CALL_BEHAVIOR, time = "")).size shouldBe 1
        }

        test("E061: an over-long text is reported and the message stays short") {
            val long = "x".repeat(UmlActivityNode.MAX_EVENT_TEXT_CHARS + 1)
            val found = errors(node("y".repeat(5000), UmlActivityNodeKind.SEND_SIGNAL, signal = long))
            found.size shouldBe 1
            (found.single().message.length < 300) shouldBe true
        }

        test("a diagram without event actions yields no E061") {
            ActivityEventActionChecks.check(listOf(node("a", UmlActivityNodeKind.ACTION))) shouldBe emptyList()
        }
    })
