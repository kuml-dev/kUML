@file:Suppress("RequireNamedArguments")

package dev.kuml.core.model.note

import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.kotest.matchers.shouldNotBe
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.string.shouldNotContain
import kotlinx.serialization.json.Json
import java.math.BigDecimal

class NotePinTest :
    FunSpec({
        test("limit values are accepted") {
            pin(side = NotePlacement.BELOW, gap = 0, shift = -2000)
            pin(side = NotePlacement.ABOVE, gap = 1000, shift = 2000)
            pin(side = NotePlacement.LEFT, gap = -0.0, shift = -0.0)
        }

        test("out of range, non finite and NEAR are rejected, also from huge numbers") {
            val bad =
                listOf<() -> Unit>(
                    { pin(NotePlacement.BELOW, gap = Double.NaN) },
                    { pin(NotePlacement.BELOW, gap = Double.POSITIVE_INFINITY) },
                    { pin(NotePlacement.BELOW, gap = Double.NEGATIVE_INFINITY) },
                    { pin(NotePlacement.BELOW, gap = -1) },
                    { pin(NotePlacement.BELOW, gap = 1000.0001) },
                    { pin(NotePlacement.BELOW, gap = Double.MAX_VALUE) },
                    { pin(NotePlacement.BELOW, shift = 2000.0001) },
                    { pin(NotePlacement.BELOW, shift = -2000.0001) },
                    { pin(NotePlacement.BELOW, shift = Double.NaN) },
                    { pin(NotePlacement.BELOW, gap = BigDecimal("1e400")) },
                    { pin(NotePlacement.NEAR) },
                )
            bad.forEach { shouldThrow<IllegalArgumentException> { it() } }
        }

        test("placement must match the pin side; the message names the id but not the body") {
            val ex =
                shouldThrow<IllegalArgumentException> {
                    KumlNote(id = "n7", body = "secret", placement = NotePlacement.ABOVE, pin = pin(NotePlacement.BELOW))
                }
            ex.message!! shouldContain "n7"
            ex.message!! shouldNotContain "secret"
            KumlNote(id = "n7", body = "x", placement = NotePlacement.BELOW, pin = pin(NotePlacement.BELOW))
        }

        test("json: round trip with pin writes all values; without pin the text is unchanged") {
            val plain = KumlNote(id = "n1", body = "x")
            Json.encodeToString(KumlNote.serializer(), plain) shouldBe """{"id":"n1","body":"x"}"""
            val pinned = KumlNote(id = "n1", body = "x", pin = pin(NotePlacement.BELOW))
            val text = Json.encodeToString(KumlNote.serializer(), pinned)
            text shouldContain """"pin":{"side":"BELOW","gap":24.0,"shift":0.0}"""
            Json.decodeFromString(KumlNote.serializer(), text) shouldBe pinned
        }

        test("json: invalid pins are rejected on decode") {
            listOf(
                """{"side":"BELOW","gap":-1}""",
                """{"side":"NEAR"}""",
                """{"side":"BELOW","gap":1e309}""",
                """{"side":"BELOW","shift":9999}""",
            ).forEach { p ->
                shouldThrow<Exception> { Json.decodeFromString(KumlNote.serializer(), """{"id":"n1","body":"x","pin":$p}""") }
            }
        }

        test("equals and hashCode see the pin") {
            val a = KumlNote(id = "n", body = "x")
            val b = KumlNote(id = "n", body = "x", pin = pin(NotePlacement.BELOW))
            a shouldNotBe b
            b shouldBe KumlNote(id = "n", body = "x", pin = pin(NotePlacement.BELOW))
            b.hashCode() shouldBe KumlNote(id = "n", body = "x", pin = pin(NotePlacement.BELOW)).hashCode()
        }

        test("DSL text: defaults left out, whole and fractional numbers without exponent") {
            pin(NotePlacement.BELOW).toDsl() shouldBe "pin(side = NotePlacement.BELOW)"
            pin(NotePlacement.LEFT, gap = 48, shift = -120).toDsl() shouldBe
                "pin(side = NotePlacement.LEFT, gap = 48, shift = -120)"
            pin(NotePlacement.ABOVE, gap = 47.5, shift = -0.0).toDsl() shouldBe "pin(side = NotePlacement.ABOVE, gap = 47.5)"
            formatPinNumber(0.0001) shouldBe "0.0001"
            formatPinNumber(-1.5e-7) shouldBe "-0.00000015"
            expandExponent("1.0E-4") shouldBe "0.0001"
            expandExponent("1.5e+3") shouldBe "1500"
        }
    })
