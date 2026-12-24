package dev.kuml.uml

import dev.kuml.uml.constraint.ActivityPinChecks
import dev.kuml.uml.constraint.PinMultiplicityText
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe

/** Wave F2: the multiplicity text of pins and `KUML-UML-E105`. */
class PinMultiplicityTextTest :
    FunSpec(body = {
        test("parse accepts n, *, a..b and a..*") {
            PinMultiplicityText.parse("*") shouldBe PinMultiplicityText.ParsedMultiplicity(lower = 0, upper = null)
            PinMultiplicityText.parse("3") shouldBe PinMultiplicityText.ParsedMultiplicity(lower = 3, upper = 3)
            PinMultiplicityText.parse("2..5") shouldBe PinMultiplicityText.ParsedMultiplicity(lower = 2, upper = 5)
            PinMultiplicityText.parse("1..*") shouldBe PinMultiplicityText.ParsedMultiplicity(lower = 1, upper = null)
            PinMultiplicityText.parse(" 1 .. 1 ") shouldBe PinMultiplicityText.ParsedMultiplicity(lower = 1, upper = 1)
        }

        test("parse rejects malformed text") {
            listOf("", "  ", "abc", "-1", "1..", "..", "..3", "99999999999", "1...2", "1..x", "0".repeat(30)).forEach {
                PinMultiplicityText.parse(it) shouldBe null
            }
        }

        test("isExactlyOne") {
            listOf(null, "", " ", "1", "1..1", " 1 .. 1 ").forEach { PinMultiplicityText.isExactlyOne(it) shouldBe true }
            listOf("0..1", "*", "1..*", "2", "5..2", "abc").forEach { PinMultiplicityText.isExactlyOne(it) shouldBe false }
        }

        test("isInvalid flags syntax errors and inverted ranges only") {
            listOf("5..2", "abc", "-1", "1..", "..", "99999999999").forEach { PinMultiplicityText.isInvalid(it) shouldBe true }
            listOf(null, "", "1", "0..*", "2..2", "3..5").forEach { PinMultiplicityText.isInvalid(it) shouldBe false }
        }

        test("E105 is reported once per invalid pin and not for valid ones") {
            fun node(multiplicity: String?) =
                UmlActivityNode(
                    id = "n",
                    name = "n",
                    kind = UmlActivityNodeKind.ACTION,
                    pins = listOf(UmlPin(id = "n.p", name = "p", direction = UmlPinDirection.IN, multiplicity = multiplicity)),
                )

            fun codes(multiplicity: String?) =
                ActivityPinChecks.check(listOf(node(multiplicity))).filter { it.code == ActivityPinChecks.PIN_MULTIPLICITY_INVALID }

            codes("5..2").size shouldBe 1
            codes("5..2").single().message.contains("5..2") shouldBe true
            codes("abc").size shouldBe 1
            codes("1..").size shouldBe 1
            codes("99999999999").size shouldBe 1
            codes("1") shouldBe emptyList()
            codes("1..1") shouldBe emptyList()
            codes("0..*") shouldBe emptyList()
            codes(null) shouldBe emptyList()
        }
    })
