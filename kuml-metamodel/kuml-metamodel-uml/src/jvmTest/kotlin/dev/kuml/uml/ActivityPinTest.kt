package dev.kuml.uml

import dev.kuml.uml.constraint.ActivityPinChecks
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldNotContain
import kotlinx.serialization.json.Json

/** UML-0074: JSON compatibility of activity pins, the label text and the checks `KUML-UML-E030` to `E036`. */
class ActivityPinTest :
    FunSpec(body = {
        fun pin(
            name: String,
            direction: UmlPinDirection = UmlPinDirection.IN,
            id: String = "a.$name",
            effect: ParameterEffectKind? = null,
            isException: Boolean = false,
            isStream: Boolean = false,
        ) = UmlPin(id = id, name = name, direction = direction, effect = effect, isException = isException, isStream = isStream)

        fun action(
            vararg pins: UmlPin,
            kind: UmlActivityNodeKind = UmlActivityNodeKind.ACTION,
        ) = UmlActivityNode(id = "a", name = "a", kind = kind, pins = pins.toList())

        fun codes(node: UmlActivityNode) = ActivityPinChecks.check(listOf(node)).map { it.code }

        test("old JSON loads, a node without pins serializes without the field, pins round-trip") {
            val old = """{"id":"a","name":"a","kind":"ACTION"}"""
            Json.decodeFromString<UmlActivityNode>(old).pins shouldBe emptyList()
            val plain = Json.encodeToString(UmlActivityNode.serializer(), action())
            plain shouldNotContain "pins"
            val node = action(pin("x", UmlPinDirection.OUT, isException = true), pin("y", effect = ParameterEffectKind.READ))
            val back = Json.decodeFromString<UmlActivityNode>(Json.encodeToString(UmlActivityNode.serializer(), node))
            back shouldBe node
            Json.encodeToString(UmlPin.serializer(), pin("p")) shouldNotContain "isException"
        }

        test("label text combines name, type, multiplicity, effect and stream") {
            pin("p").labelText() shouldBe "p"
            UmlPin(
                id = "i",
                name = "order",
                direction = UmlPinDirection.IN,
                type = "Order",
                multiplicity = "0..*",
                effect = ParameterEffectKind.UPDATE,
                isStream = true,
            ).labelText() shouldBe "order : Order [0..*] {update, stream}"
            pin("e", UmlPinDirection.OUT, isException = true).labelText() shouldBe "e"
        }

        test("a valid action has no findings") {
            codes(
                action(pin("in"), pin("in", UmlPinDirection.OUT, id = "a.in.out"), pin("err", UmlPinDirection.OUT, isException = true)),
            ).shouldBeEmpty()
            ActivityPinChecks.check(listOf(action())).shouldBeEmpty()
        }

        test("E030 pin on a node that is no action") {
            codes(action(pin("p"), kind = UmlActivityNodeKind.OBJECT)) shouldBe listOf(ActivityPinChecks.PIN_ON_NON_ACTION)
        }

        test("E031 exception input pin") {
            codes(action(pin("p", isException = true))) shouldBe listOf(ActivityPinChecks.PIN_INPUT_EXCEPTION)
        }

        test("E032 effect against direction") {
            codes(action(pin("p", effect = ParameterEffectKind.CREATE))) shouldBe listOf(ActivityPinChecks.PIN_EFFECT_DIRECTION)
            codes(action(pin("q", UmlPinDirection.OUT, effect = ParameterEffectKind.DELETE))) shouldBe
                listOf(ActivityPinChecks.PIN_EFFECT_DIRECTION)
            codes(action(pin("p", effect = ParameterEffectKind.DELETE), pin("q", UmlPinDirection.OUT, effect = ParameterEffectKind.CREATE)))
                .shouldBeEmpty()
        }

        test("E033 repeated or empty name, same name in the other direction is fine") {
            codes(action(pin("p"), pin("p", id = "a.p2"))) shouldBe listOf(ActivityPinChecks.PIN_NAME_INVALID)
            codes(action(pin(" "))) shouldBe listOf(ActivityPinChecks.PIN_NAME_INVALID)
            codes(action(pin("p"), pin("p", UmlPinDirection.OUT, id = "a.p.out"))).shouldBeEmpty()
        }

        test("E034 repeated pin ID") {
            codes(action(pin("p", id = "same"), pin("q", id = "same"))) shouldBe listOf(ActivityPinChecks.PIN_DUPLICATE_ID)
        }

        test("E035 stream and exception") {
            codes(action(pin("p", UmlPinDirection.OUT, isException = true, isStream = true))) shouldBe
                listOf(ActivityPinChecks.PIN_STREAM_AND_EXCEPTION)
        }

        test("E036 more than 32 pins") {
            val many = List(UmlPin.MAX_PER_ACTION + 1) { pin("p$it") }
            codes(action(*many.toTypedArray())) shouldBe listOf(ActivityPinChecks.PIN_TOO_MANY)
            codes(action(*many.take(UmlPin.MAX_PER_ACTION).toTypedArray())).shouldBeEmpty()
        }
    })
