package dev.kuml.uml

import dev.kuml.core.model.KumlElement
import dev.kuml.uml.constraint.ActivityEventActionChecks
import dev.kuml.uml.constraint.ActivityParameterChecks
import dev.kuml.uml.constraint.ActivitySimpleActionChecks
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import kotlinx.serialization.json.Json

/** Wave D3: the six simple actions, their JSON, display names and `KUML-UML-E071` / `KUML-UML-W035`. */
class ActivitySimpleActionTest :
    FunSpec(body = {
        val json =
            Json {
                serializersModule = UmlSerializersModule
                classDiscriminator = "@type"
            }

        fun pin(
            node: String,
            name: String,
            dir: UmlPinDirection,
        ) = UmlPin(id = "$node.$name", name = name, direction = dir)

        fun node(
            id: String,
            kind: UmlActivityNodeKind,
            name: String = id,
            classifier: String? = null,
            value: String? = null,
            signal: String? = null,
            pins: List<UmlPin> = emptyList(),
            links: Boolean = false,
            owned: Boolean = false,
        ) = UmlActivityNode(
            id = id,
            name = name,
            kind = kind,
            signalName = signal,
            pins = pins,
            classifierName = classifier,
            valueText = value,
            isDestroyLinks = links,
            isDestroyOwnedObjects = owned,
        )

        fun findings(vararg elements: KumlElement) = ActivityParameterChecks.check(elements.toList())

        fun e071(vararg elements: KumlElement) = findings(*elements).filter { it.code == ActivitySimpleActionChecks.SIMPLE_ACTION_INVALID }

        val outPin = { n: String -> listOf(pin(n, "result", UmlPinDirection.OUT)) }
        val inPin = { n: String, p: String -> listOf(pin(n, p, UmlPinDirection.IN)) }

        val valid =
            listOf(
                node("c", UmlActivityNodeKind.CREATE_OBJECT, classifier = "Order", pins = outPin("c")),
                node("d", UmlActivityNodeKind.DESTROY_OBJECT, pins = inPin("d", "target"), links = true, owned = true),
                node("r", UmlActivityNodeKind.READ_SELF, pins = outPin("r")),
                node("v", UmlActivityNodeKind.VALUE_SPECIFICATION, value = "42", pins = outPin("v")),
                node("x", UmlActivityNodeKind.RAISE_EXCEPTION, pins = inPin("x", "exception")),
                node("b", UmlActivityNodeKind.BROADCAST_SIGNAL, signal = "Shutdown", pins = inPin("b", "arg")),
            )

        test("isSimpleAction covers exactly the six new kinds") {
            UmlActivityNodeKind.entries.filter { it.isSimpleAction } shouldBe UmlActivityNodeKind.entries.dropLast(12).takeLast(6)
        }

        test("defaults are not serialized and the fields round-trip") {
            Json.encodeToString(UmlActivityNode.serializer(), node("a", UmlActivityNodeKind.ACTION)) shouldBe
                """{"id":"a","name":"a","kind":"ACTION"}"""
            for (n in valid) {
                json.decodeFromString(UmlElement.serializer(), json.encodeToString(UmlElement.serializer(), n)) shouldBe n
            }
            Json.encodeToString(UmlActivityNode.serializer(), valid[1]).contains("\"isDestroyLinks\":true") shouldBe true
        }

        test("display name falls back to the payload only for a blank name") {
            node("c", UmlActivityNodeKind.CREATE_OBJECT, name = "", classifier = "Order").displayName(emptyMap()) shouldBe "Order"
            node("v", UmlActivityNodeKind.VALUE_SPECIFICATION, name = "", value = "42").displayName(emptyMap()) shouldBe "42"
            node("b", UmlActivityNodeKind.BROADCAST_SIGNAL, name = "", signal = "Stop").displayName(emptyMap()) shouldBe "Stop"
            node("c", UmlActivityNodeKind.CREATE_OBJECT, name = "Make", classifier = "Order").displayName(emptyMap()) shouldBe "Make"
            node("x", UmlActivityNodeKind.RAISE_EXCEPTION, name = "", pins = emptyList()).displayName(emptyMap()) shouldBe ""
        }

        test("valid simple actions give no finding at all") {
            findings(*valid.toTypedArray()) shouldBe emptyList()
        }

        test("E071: missing payload") {
            e071(node("c", UmlActivityNodeKind.CREATE_OBJECT, pins = outPin("c"))).map { it.subjectId } shouldBe listOf("c")
            e071(node("v", UmlActivityNodeKind.VALUE_SPECIFICATION, value = " ", pins = outPin("v"))).map { it.subjectId } shouldBe
                listOf("v")
            e071(node("b", UmlActivityNodeKind.BROADCAST_SIGNAL)).map { it.subjectId } shouldBe listOf("b")
        }

        test("E071: payload or flags on the wrong kind") {
            e071(node("a", UmlActivityNodeKind.ACTION, classifier = "X")).size shouldBe 1
            e071(node("a", UmlActivityNodeKind.ACTION, value = "1")).size shouldBe 1
            e071(node("a", UmlActivityNodeKind.ACTION, links = true)).size shouldBe 1
            e071(node("a", UmlActivityNodeKind.ACTION, owned = true)).size shouldBe 1
        }

        test("E071: text longer than the cap") {
            val long = "x".repeat(UmlActivityNode.MAX_EVENT_TEXT_CHARS + 1)
            e071(node("c", UmlActivityNodeKind.CREATE_OBJECT, classifier = long, pins = outPin("c"))).size shouldBe 1
            e071(node("v", UmlActivityNodeKind.VALUE_SPECIFICATION, value = long, pins = outPin("v"))).size shouldBe 1
        }

        test("E071: wrong pin set") {
            e071(node("c", UmlActivityNodeKind.CREATE_OBJECT, classifier = "O")).size shouldBe 1
            e071(node("r", UmlActivityNodeKind.READ_SELF, pins = inPin("r", "in"))).size shouldBe 1
            e071(node("d", UmlActivityNodeKind.DESTROY_OBJECT)).size shouldBe 1
            e071(node("x", UmlActivityNodeKind.RAISE_EXCEPTION, pins = outPin("x"))).size shouldBe 1
            e071(node("b", UmlActivityNodeKind.BROADCAST_SIGNAL, signal = "S", pins = outPin("b"))).size shouldBe 1
            val many = (0..ActivitySimpleActionChecks.MAX_BROADCAST_ARGUMENTS).map { pin("b", "a$it", UmlPinDirection.IN) }
            e071(node("b", UmlActivityNodeKind.BROADCAST_SIGNAL, signal = "S", pins = many)).size shouldBe 1
        }

        test("W035: raise exception with an outgoing edge") {
            val edge = UmlActivityEdge(id = "e", sourceId = "x", targetId = "y")
            val w =
                findings(valid[4], node("y", UmlActivityNodeKind.ACTION), edge).filter {
                    it.code ==
                        ActivitySimpleActionChecks.RAISE_WITH_OUTGOING_EDGE
                }
            w.map { it.subjectId } shouldBe listOf("x")
            w.single().isError shouldBe false
        }

        test("E061 regression: broadcast may name a signal, other kinds still may not") {
            val e061 = { n: UmlActivityNode -> findings(n).filter { it.code == ActivityEventActionChecks.EVENT_ACTION_INVALID } }
            e061(valid[5]) shouldBe emptyList()
            e061(node("a", UmlActivityNodeKind.ACTION, signal = "S")).size shouldBe 1
            e061(node("s", UmlActivityNodeKind.SEND_SIGNAL)).size shouldBe 1
        }
    })
