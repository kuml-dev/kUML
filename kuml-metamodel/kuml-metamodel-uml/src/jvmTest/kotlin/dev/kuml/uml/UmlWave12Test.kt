package dev.kuml.uml

import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.kotest.matchers.shouldNotBe
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.string.shouldNotContain
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

/** UML-0026 (symbolic multiplicity bounds) and UML-0032 (`Visibility.UNSPECIFIED`) in the metamodel. */
class UmlWave12Test :
    FunSpec(body = {
        fun property(
            name: String,
            visibility: Visibility = Visibility.PRIVATE,
            multiplicity: Multiplicity = Multiplicity(),
        ) = UmlProperty(
            id = name,
            name = name,
            visibility = visibility,
            type = UmlTypeRef(name = "Int"),
            multiplicity = multiplicity,
        )

        val upperK = Multiplicity(lower = 0, upper = null, upperSymbol = "k")
        val lowerK = Multiplicity(lower = 0, upper = null, lowerSymbol = "k")
        val nPlus1 = Multiplicity(lower = 0, upper = null, lowerSymbol = "n+1", upperSymbol = "n+1")

        // ── UML-0032 ──────────────────────────────────────────────────────────

        test("an unspecified visibility draws no mark and no placeholder space") {
            property(name = "a", visibility = Visibility.PUBLIC).displayLine() shouldBe "+ a: Int"
            property(name = "b", visibility = Visibility.UNSPECIFIED).displayLine() shouldBe "b: Int"
            property(name = "b").displayLine() shouldBe "- b: Int"
            Visibility.UNSPECIFIED.displaySymbol() shouldBe ""
        }

        test("operations without visibility mark have no leading space") {
            UmlOperation(id = "o", name = "op", visibility = Visibility.PUBLIC).displayLine() shouldBe "+ op()"
            UmlOperation(id = "o", name = "op", visibility = Visibility.UNSPECIFIED).displayLine() shouldBe "op()"
            UmlOperation(id = "o", name = "op", visibility = Visibility.UNSPECIFIED).displayLine(showVisibility = false) shouldBe "op()"
        }

        test("the new visibility is appended, ordinals of the old values stay") {
            Visibility.PUBLIC.ordinal shouldBe 0
            Visibility.PRIVATE.ordinal shouldBe 1
            Visibility.PROTECTED.ordinal shouldBe 2
            Visibility.PACKAGE.ordinal shouldBe 3
            Visibility.UNSPECIFIED.ordinal shouldBe 4
        }

        test("an unspecified visibility survives JSON, old JSON loads unchanged") {
            val json = Json { encodeDefaults = true }
            val p = property(name = "b", visibility = Visibility.UNSPECIFIED)
            json.decodeFromString<UmlProperty>(json.encodeToString(p)) shouldBe p
            Json
                .decodeFromString<UmlProperty>(
                    "{\"id\":\"p\",\"name\":\"n\",\"visibility\":\"PUBLIC\",\"type\":{\"name\":\"Int\"}}",
                ).visibility shouldBe Visibility.PUBLIC
        }

        // ── UML-0026 ──────────────────────────────────────────────────────────

        test("labels of symbolic multiplicities") {
            multiplicityLabel(multiplicity = upperK, explicit = false) shouldBe "0..k"
            multiplicityLabel(multiplicity = nPlus1, explicit = false) shouldBe "n+1"
            multiplicityLabel(multiplicity = lowerK, explicit = false) shouldBe "k..*"
            multiplicityLabel(
                multiplicity = Multiplicity(lower = 0, upper = null, lowerSymbol = "k", upperSymbol = "m"),
                explicit = false,
            ) shouldBe
                "k..m"
            multiplicityLabel(multiplicity = Multiplicity(lower = 2, upper = null, upperSymbol = "k"), explicit = false) shouldBe "2..k"
            property(name = "x", multiplicity = upperK).displayLine() shouldBe "- x: Int [0..k]"
        }

        test("numeric labels are unchanged") {
            multiplicityLabel(multiplicity = Multiplicity(), explicit = false) shouldBe null
            multiplicityLabel(multiplicity = Multiplicity(), explicit = true) shouldBe "1"
            multiplicityLabel(multiplicity = Multiplicity(lower = 0, upper = null), explicit = false) shouldBe "0..*"
            multiplicityLabel(multiplicity = Multiplicity(lower = 0, upper = null, starShorthand = true), explicit = false) shouldBe "*"
            multiplicityLabel(multiplicity = Multiplicity(lower = 2, upper = 2), explicit = false) shouldBe "2"
            multiplicityLabel(multiplicity = Multiplicity(lower = 1, upper = null), explicit = false) shouldBe "1..*"
        }

        test("a star shorthand does not hide a symbol") {
            multiplicityLabel(multiplicity = upperK.copy(starShorthand = true), explicit = false) shouldBe "0..k"
        }

        test("equality and hash take the symbols into account, the star notation stays ignored") {
            upperK shouldNotBe Multiplicity(lower = 0, upper = null)
            upperK shouldNotBe lowerK
            upperK shouldBe Multiplicity(lower = 0, upper = null, upperSymbol = "k")
            upperK.hashCode() shouldBe Multiplicity(lower = 0, upper = null, upperSymbol = "k").hashCode()
            Multiplicity(lower = 0, upper = null, starShorthand = true) shouldBe Multiplicity(lower = 0, upper = null)
            setOf(upperK, lowerK, Multiplicity(lower = 0, upper = null)).size shouldBe 3
            mapOf(upperK to 1)[Multiplicity(lower = 0, upper = null, upperSymbol = "k")] shouldBe 1
        }

        test("symbol rules") {
            isValidMultiplicitySymbol("k") shouldBe true
            isValidMultiplicitySymbol("n+1") shouldBe true
            isValidMultiplicitySymbol("a<b") shouldBe true
            isValidMultiplicitySymbol("x".repeat(MAX_MULTIPLICITY_SYMBOL_LENGTH)) shouldBe true
            listOf(
                "",
                " ",
                " k",
                "k ",
                "*",
                "a..b",
                "a[b",
                "a]b",
                "a{b",
                "a}b",
                "a\nb",
                "a\u0000b",
                "a\tb",
                "12",
                "x".repeat(MAX_MULTIPLICITY_SYMBOL_LENGTH + 1),
            ).forEach { isValidMultiplicitySymbol(it) shouldBe false }
        }

        test("the constructor rejects invalid symbols") {
            shouldThrow<IllegalArgumentException> { Multiplicity(lowerSymbol = "12") }
            shouldThrow<IllegalArgumentException> { Multiplicity(upperSymbol = "a\nb") }
            shouldThrow<IllegalArgumentException> { Multiplicity(upperSymbol = "x".repeat(65)) }
        }

        test("JSON: numeric multiplicities serialize byte-identically, symbols round trip") {
            listOf(true, false).forEach { defaults ->
                val json = Json { encodeDefaults = defaults }
                json.encodeToString(Multiplicity()).let { it shouldNotContain "Symbol" }
                json.encodeToString(Multiplicity(lower = 0, upper = null)) shouldBe "{\"lower\":0,\"upper\":null}"
                json.encodeToString(Multiplicity(lower = 1, upper = 1)) shouldBe (if (defaults) "{\"lower\":1,\"upper\":1}" else "{}")
                json.encodeToString(upperK) shouldContain "\"upperSymbol\":\"k\""
                json.encodeToString(upperK) shouldNotContain "lowerSymbol"
                json.decodeFromString<Multiplicity>(json.encodeToString(upperK)) shouldBe upperK
                json.decodeFromString<Multiplicity>(json.encodeToString(nPlus1)) shouldBe nPlus1
            }
            json().encodeToString(Multiplicity(lower = 0, upper = null, starShorthand = true)) shouldContain "\"starShorthand\":true"
            Json.decodeFromString<Multiplicity>("{\"lower\":0,\"upper\":null}") shouldBe Multiplicity(lower = 0, upper = null)
        }

        test("JSON with an invalid symbol is rejected") {
            shouldThrow<IllegalArgumentException> {
                Json.decodeFromString<Multiplicity>("{\"lower\":0,\"upper\":null,\"upperSymbol\":\"a[b\"}")
            }
            shouldThrow<IllegalArgumentException> {
                Json.decodeFromString<Multiplicity>("{\"lower\":0,\"upper\":null,\"upperSymbol\":\"12\"}")
            }
        }
    })

private fun json(): Json = Json { encodeDefaults = false }
