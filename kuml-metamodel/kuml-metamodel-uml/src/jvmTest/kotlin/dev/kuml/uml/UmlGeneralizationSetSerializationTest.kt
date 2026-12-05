package dev.kuml.uml

import dev.kuml.core.model.DiagramType
import dev.kuml.core.model.KumlDiagram
import dev.kuml.core.model.KumlMetaValue
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldNotContain
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

class UmlGeneralizationSetSerializationTest :
    FunSpec(body = {
        val json =
            Json {
                serializersModule = UmlSerializersModule
                classDiscriminator = "@type"
                encodeDefaults = true
            }

        fun diagram(vararg elements: dev.kuml.core.model.KumlElement) =
            KumlDiagram(name = "Devices", type = DiagramType.CLASS, elements = elements.toList())

        test(name = "a set with all fields round-trips") {
            val set =
                UmlGeneralizationSet(
                    id = "gset::Device::category",
                    name = "category",
                    isCovering = true,
                    isDisjoint = true,
                    powertypeId = "DeviceCategory",
                    generalizationIds = listOf("g1", "g2"),
                    metadata = mapOf("kuml.layout.sharedTarget" to KumlMetaValue.Flag(true)),
                )
            val before = diagram(set)
            json.decodeFromString<KumlDiagram>(json.encodeToString(before)) shouldBe before
        }

        test(name = "default flags and a missing power type are not written") {
            val text = json.encodeToString(diagram(UmlGeneralizationSet(id = "s")))
            text shouldNotContain "isCovering"
            text shouldNotContain "isDisjoint"
            text shouldNotContain "powertypeId"
        }

        test(name = "JSON without a set loads and re-encodes unchanged") {
            val before =
                diagram(
                    UmlClass(id = "Device", name = "Device"),
                    UmlClass(id = "Phone", name = "Phone"),
                    UmlGeneralization(id = "g1", specificId = "Phone", generalId = "Device"),
                )
            val text = json.encodeToString(before)
            text shouldNotContain "GeneralizationSet"
            json.encodeToString(json.decodeFromString<KumlDiagram>(text)) shouldBe text
        }
    })
