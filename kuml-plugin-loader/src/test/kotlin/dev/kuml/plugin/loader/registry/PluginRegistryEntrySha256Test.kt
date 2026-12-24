package dev.kuml.plugin.loader.registry

import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import kotlinx.serialization.json.Json

class PluginRegistryEntrySha256Test :
    FunSpec({
        val json = Json { ignoreUnknownKeys = true }
        val base = """{"id":"a","category":"theme","name":"A","version":"1.0.0","manifest":"m","downloads":"https://x/a.jar""""

        test("an index entry without sha256 still parses") {
            json.decodeFromString<PluginRegistryEntry>("$base}").sha256 shouldBe null
        }

        test("sha256 round-trips") {
            val e = json.decodeFromString<PluginRegistryEntry>("$base,\"sha256\":\"abcd\"}")
            e.sha256 shouldBe "abcd"
            json
                .decodeFromString<PluginRegistryEntry>(
                    Json {
                        encodeDefaults = true
                    }.encodeToString(PluginRegistryEntry.serializer(), e),
                ).sha256 shouldBe
                "abcd"
        }
    })
