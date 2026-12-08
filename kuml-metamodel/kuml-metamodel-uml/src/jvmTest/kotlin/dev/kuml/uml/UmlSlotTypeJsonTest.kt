package dev.kuml.uml

import dev.kuml.core.model.DiagramConfig
import dev.kuml.core.model.ObjectDiagramConfig
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.string.shouldNotContain
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

/** UML-0033: the new slot type and config flag are compatible with JSON written before they existed. */
class UmlSlotTypeJsonTest :
    FunSpec({

        val json =
            Json {
                serializersModule = UmlSerializersModule
                classDiscriminator = "@type"
                encodeDefaults = true
            }

        val literal = UmlInstanceValue.Literal("1")

        test("a slot with a type round-trips") {
            val slot = UmlSlot(definingFeatureId = "f", featureName = "n", values = listOf(literal), featureType = "Integer")
            val text = json.encodeToString(slot)
            text shouldContain "featureType"
            json.decodeFromString<UmlSlot>(text) shouldBe slot
        }

        test("a slot without a type is written without the field") {
            val text = json.encodeToString(UmlSlot(definingFeatureId = "f", featureName = "n", values = listOf(literal)))
            text shouldNotContain "featureType"
        }

        test("old slot JSON without featureType loads with null") {
            val old =
                """{"definingFeatureId":"f","featureName":"n","values":[{"@type":"dev.kuml.uml.UmlInstanceValue.Literal","text":"1"}]}"""
            val decoded =
                Json {
                    ignoreUnknownKeys = true
                    serializersModule = UmlSerializersModule
                    classDiscriminator = "@type"
                }.decodeFromString<UmlSlot>(old)
            decoded.featureType shouldBe null
        }

        test("the default object config is written without showSlotTypes") {
            json.encodeToString<DiagramConfig>(ObjectDiagramConfig()) shouldNotContain "showSlotTypes"
        }

        test("a config with showSlotTypes = false round-trips") {
            val text = json.encodeToString<DiagramConfig>(ObjectDiagramConfig(showSlotTypes = false))
            text shouldContain "showSlotTypes"
            json.decodeFromString<DiagramConfig>(text) shouldBe ObjectDiagramConfig(showSlotTypes = false)
        }

        test("old config JSON without showSlotTypes loads with true") {
            val text = json.encodeToString<DiagramConfig>(ObjectDiagramConfig()).replace(",\"showSlotTypes\":true", "")
            (json.decodeFromString<DiagramConfig>(text) as ObjectDiagramConfig).showSlotTypes shouldBe true
        }
    })
