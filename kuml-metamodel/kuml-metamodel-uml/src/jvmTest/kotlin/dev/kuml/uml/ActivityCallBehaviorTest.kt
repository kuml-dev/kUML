package dev.kuml.uml

import dev.kuml.core.model.KumlElement
import dev.kuml.uml.constraint.ActivityCallChecks
import dev.kuml.uml.constraint.ActivityParameterChecks
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import kotlinx.serialization.json.Json

/** UML-0083: call behavior action, JSON compatibility, display name and the check `KUML-UML-E050`. */
class ActivityCallBehaviorTest :
    FunSpec(body = {
        val json =
            Json {
                serializersModule = UmlSerializersModule
                classDiscriminator = "@type"
            }

        fun call(
            id: String,
            calls: String?,
            name: String = id,
        ) = UmlActivityNode(id = id, name = name, kind = UmlActivityNodeKind.CALL_BEHAVIOR, calledActivityId = calls)

        fun act(id: String) = UmlActivity(id = id, name = "Name of $id")

        fun errors(vararg elements: KumlElement) =
            ActivityParameterChecks.check(elements.toList()).filter {
                it.code ==
                    ActivityCallChecks.CALL_BEHAVIOR_INVALID
            }

        test("JSON of a node without calledActivityId is byte-identical to the frozen form") {
            val node = UmlActivityNode(id = "a", name = "a", kind = UmlActivityNodeKind.ACTION)
            Json.encodeToString(UmlActivityNode.serializer(), node) shouldBe """{"id":"a","name":"a","kind":"ACTION"}"""
            Json.decodeFromString<UmlActivityNode>("""{"id":"a","name":"a","kind":"ACTION"}""").calledActivityId shouldBe null
        }

        test("calledActivityId appears only on a call behavior node and round-trips") {
            val n = call("c", "act")
            val text = Json.encodeToString(UmlActivityNode.serializer(), n)
            text shouldBe """{"id":"c","name":"c","kind":"CALL_BEHAVIOR","calledActivityId":"act"}"""
            Json.decodeFromString<UmlActivityNode>(text) shouldBe n
            json.decodeFromString(UmlElement.serializer(), json.encodeToString(UmlElement.serializer(), n)) shouldBe n
        }

        test("the display name falls back to the called activity only for a blank name") {
            val byId = mapOf("act" to act("act"))
            call("c", "act", name = "").displayName(byId) shouldBe "Name of act"
            call("c", "act", name = "  ").displayName(byId) shouldBe "Name of act"
            call("c", "act", name = "Own").displayName(byId) shouldBe "Own"
            call("c", "missing", name = "").displayName(byId) shouldBe ""
            UmlActivityNode(id = "a", name = "", kind = UmlActivityNodeKind.ACTION, calledActivityId = "act").displayName(byId) shouldBe ""
        }

        test("activitiesById keeps the first activity on a duplicate ID") {
            val first = UmlActivity(id = "x", name = "first")
            val map = ActivityFrames.activitiesById(listOf(first, UmlActivity(id = "x", name = "second")))
            map["x"] shouldBe first
        }

        test("E050 (a): a call without a called activity ID") {
            errors(call("c", null)).map { it.subjectId } shouldBe listOf("c")
            errors(call("c", "  ")).size shouldBe 1
        }

        test("E050 (b): the ID names no activity; a valid call and recursion are fine") {
            errors(act("act"), call("c", "gone")).size shouldBe 1
            errors(act("act"), call("c", "act")).size shouldBe 0
            errors(act("act"), call("c", "act").copy(ownerActivityId = "act")).size shouldBe 0
        }

        test("E050 (b): a call to an activity in a nested frame is accepted") {
            val inner = UmlActivity(id = "in", name = "in", ownerActivityId = "out")
            errors(UmlActivity(id = "out", name = "out"), inner, call("c", "in").copy(ownerActivityId = "out")).size shouldBe 0
        }

        test("E050 (c): calledActivityId on a node that is not a call behavior action") {
            val stray = UmlActivityNode(id = "n", name = "n", kind = UmlActivityNodeKind.ACTION, calledActivityId = "act")
            errors(act("act"), stray).map { it.subjectId } shouldBe listOf("n")
        }

        test("E050 message shortens a hostile long ID") {
            val longId = "x".repeat(5000)
            val message = errors(call("c", longId)).single().message
            (message.length < 300) shouldBe true
            errors(call(longId, "y".repeat(5000))).single().message.length shouldBe
                errors(call(longId, "y".repeat(5000))).single().message.length
        }

        test("a diagram without call nodes yields no E050 and no call work") {
            ActivityCallChecks.check(listOf(act("a"), UmlActivityNode(id = "n", name = "n", kind = UmlActivityNodeKind.ACTION))) shouldBe
                emptyList()
        }
    })
