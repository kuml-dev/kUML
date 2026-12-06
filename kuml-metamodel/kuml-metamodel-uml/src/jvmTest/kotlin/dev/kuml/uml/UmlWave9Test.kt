package dev.kuml.uml

import dev.kuml.core.model.KumlElement
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.string.shouldNotContain
import kotlinx.serialization.PolymorphicSerializer
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

/** UML-0016, UML-0017, UML-0018: display lines, multiplicity notation and serialization. */
class UmlWave9Test :
    FunSpec(body = {
        fun property(
            isDerived: Boolean = false,
            redefined: String? = null,
            isReadOnly: Boolean = false,
        ) = UmlProperty(
            id = "p",
            name = "total",
            type = UmlTypeRef(name = "Int"),
            isReadOnly = isReadOnly,
            isDerived = isDerived,
            redefinedProperty = redefined,
        )

        val star = Multiplicity(lower = 0, upper = null, starShorthand = true)
        val range = Multiplicity(lower = 0, upper = null)

        test("display lines") {
            property().displayLine() shouldBe "- total: Int"
            property(isDerived = true).displayLine() shouldBe "- /total: Int"
            property(isDerived = true).displayLine(showVisibility = false) shouldBe "/total: Int"
            property(redefined = "x").displayLine() shouldBe "- total: Int {redefines x}"
            property(redefined = "x", isReadOnly = true).displayLine() shouldBe "- total: Int {readOnly, redefines x}"
            property(isReadOnly = true).displayLine() shouldBe "- total: Int {readOnly}"
        }

        test("a written star keeps its notation but not a different meaning") {
            multiplicityLabel(multiplicity = star, explicit = false) shouldBe "*"
            multiplicityLabel(multiplicity = range, explicit = false) shouldBe "0..*"
            multiplicityLabel(multiplicity = star.copy(lower = 1), explicit = false) shouldBe "1..*"
            star shouldBe range
            star.hashCode() shouldBe range.hashCode()
        }

        test("new fields are absent from JSON unless set, and old JSON is read") {
            listOf(true, false).forEach { defaults ->
                val json = Json { encodeDefaults = defaults }
                val plain = json.encodeToString(property())
                plain shouldNotContain "isDerived"
                plain shouldNotContain "redefinedProperty"
                json.encodeToString(range) shouldNotContain "starShorthand"
                json.encodeToString(star) shouldContain "\"starShorthand\":true"
                json.decodeFromString<Multiplicity>(json.encodeToString(star)).starShorthand shouldBe true
            }
            Json.decodeFromString<Multiplicity>("{\"lower\":0,\"upper\":null}").starShorthand shouldBe false
            Json.decodeFromString<UmlProperty>("{\"id\":\"p\",\"name\":\"n\",\"type\":{\"name\":\"Int\"}}").isDerived shouldBe false
        }

        test("a substitution survives a polymorphic round trip") {
            val json = Json { serializersModule = UmlSerializersModule }
            val serializer = PolymorphicSerializer(KumlElement::class)
            val substitution: KumlElement = UmlSubstitution(id = "s", clientId = "A", supplierId = "B")
            json.decodeFromString(serializer, json.encodeToString(serializer, substitution)) shouldBe substitution
        }
    })
