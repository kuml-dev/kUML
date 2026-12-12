package dev.kuml.uml

import dev.kuml.core.model.KumlElement
import dev.kuml.uml.constraint.ActivityCallChecks
import dev.kuml.uml.constraint.ActivityParameterChecks
import dev.kuml.uml.constraint.ActivityPinChecks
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

        // ── UML-0089: pins on the call behavior action, W023 ──
        fun pin(
            name: String,
            dir: UmlPinDirection,
            type: String? = null,
        ) = UmlPin(id = "c.$name", name = name, direction = dir, type = type)

        fun callWith(vararg pins: UmlPin) =
            UmlActivityNode(
                id = "c",
                name = "c",
                kind = UmlActivityNodeKind.CALL_BEHAVIOR,
                calledActivityId = "act",
                pins = pins.toList(),
            )

        fun param(
            name: String,
            dir: ParameterDirection,
            type: String = "",
        ) = UmlParameter(id = "p.$name", name = name, type = UmlTypeRef(name = type), direction = dir)

        fun target(vararg params: UmlParameter) = UmlActivity(id = "act", name = "act", parameters = params.toList())

        fun warnings(
            node: UmlActivityNode,
            activity: UmlActivity,
        ) = ActivityCallChecks.check(listOf(activity, node)).filter { it.code == ActivityCallChecks.CALL_BEHAVIOR_PIN_MISMATCH }

        test("W023: a call without pins is never reported") {
            warnings(call("c", "act"), target(param("a", ParameterDirection.IN))) shouldBe emptyList()
        }

        test("W023: matching pins give no finding; INOUT counts both ways, RETURN is an output") {
            val a =
                target(
                    param("a", ParameterDirection.IN, "Int"),
                    param("b", ParameterDirection.INOUT, "String"),
                    param("r", ParameterDirection.RETURN, "Bool"),
                )
            val n =
                callWith(
                    pin("x", UmlPinDirection.IN, "Int"),
                    pin("y", UmlPinDirection.IN, "String"),
                    pin("z", UmlPinDirection.OUT, "String"),
                    pin("w", UmlPinDirection.OUT),
                )
            warnings(n, a) shouldBe emptyList()
        }

        test("W023: wrong number of inputs, outputs and a type mismatch; one finding per node") {
            val a = target(param("a", ParameterDirection.IN, "Int"), param("o", ParameterDirection.OUT, "Int"))
            val inputs = warnings(callWith(pin("x", UmlPinDirection.IN), pin("y", UmlPinDirection.IN)), a).single()
            inputs.isError shouldBe false
            inputs.subjectId shouldBe "c"
            (inputs.message.contains("2 input pin")) shouldBe true
            (inputs.message.contains("(and 1 more)")) shouldBe true
            val outputs = warnings(callWith(pin("x", UmlPinDirection.IN, "Int")), a).single()
            (outputs.message.contains("0 output pin")) shouldBe true
            val type = warnings(callWith(pin("x", UmlPinDirection.IN, " Str "), pin("o", UmlPinDirection.OUT, "Int")), a).single()
            (type.message.contains("does not match parameter 'a'")) shouldBe true
        }

        test("W023: an unknown called activity gives only E050") {
            val found = ActivityCallChecks.check(listOf(callWith(pin("x", UmlPinDirection.IN))))
            found.map { it.code } shouldBe listOf(ActivityCallChecks.CALL_BEHAVIOR_INVALID)
        }

        test("W023: hostile sizes and long names stay bounded") {
            val params = (0 until 100).map { param("p$it", ParameterDirection.IN, "T") }
            val pins = (0 until 100).map { pin("n".repeat(5000) + it, UmlPinDirection.IN, "U") }
            val n = callWith(*pins.toTypedArray())
            val found = warnings(n, target(*params.toTypedArray()))
            found.size shouldBe 1
            (found.single().message.length < 1500) shouldBe true
            val many = (0 until 1000).map { i -> callWith(pin("x", UmlPinDirection.IN)).copy(id = "n$i") }
            (ActivityCallChecks.check(listOf(target()) + many).size < 1000) shouldBe true
        }

        test("E030 lets a call behavior action carry pins, but not a decision") {
            val ok = callWith(pin("x", UmlPinDirection.IN))
            ActivityPinChecks.check(listOf(ok)).filter { it.code == ActivityPinChecks.PIN_ON_NON_ACTION } shouldBe emptyList()
            ActivityPinChecks.check(listOf(ok.copy(kind = UmlActivityNodeKind.DECISION))).map { it.code } shouldBe
                listOf(ActivityPinChecks.PIN_ON_NON_ACTION)
        }
    })
