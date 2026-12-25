package dev.kuml.ai.koog

import ai.koog.prompt.llm.LLMProvider
import ai.koog.prompt.llm.LLModel
import dev.kuml.ai.provider.BuiltInProviders
import dev.kuml.ai.provider.ModelCatalog
import dev.kuml.ai.provider.ProviderRegistry
import dev.kuml.ai.settings.KumlAiSettings
import dev.kuml.ai.settings.KumlAiSettingsStore
import dev.kuml.ai.spi.KumlModelRef
import dev.kuml.ai.spi.KumlProviderId
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.collections.shouldContainExactlyInAnyOrder
import io.kotest.matchers.nulls.shouldBeNull
import io.kotest.matchers.nulls.shouldNotBeNull
import io.kotest.matchers.shouldBe

/**
 * Wave K1 — lossless-mapping tests for the Koog adapter (ADR-0017).
 */
class KoogMappingTest :
    FunSpec({

        /**
         * Golden table frozen from the pre-K1 `ModelCatalog` table:
         * (providerId, configured modelId, resolved LLModel.id, resolved LLModel.provider.id).
         * Includes legacy aliases (e.g. gemini-1.5-pro resolving to gemini-2.5-pro) and ids whose
         * resolved Koog id differs from the configured one (claude-opus-4 -> claude-opus-4-0).
         */
        val golden =
            listOf(
                listOf("anthropic", "claude-haiku-3", "claude-haiku-4-5", "anthropic"),
                listOf("anthropic", "claude-haiku-4-5", "claude-haiku-4-5", "anthropic"),
                listOf("anthropic", "claude-opus-4", "claude-opus-4-0", "anthropic"),
                listOf("anthropic", "claude-opus-4-5", "claude-opus-4-5", "anthropic"),
                listOf("anthropic", "claude-opus-4-6", "claude-opus-4-6", "anthropic"),
                listOf("anthropic", "claude-sonnet-4", "claude-sonnet-4-0", "anthropic"),
                listOf("anthropic", "claude-sonnet-4-5", "claude-sonnet-4-5", "anthropic"),
                listOf("google", "gemini-1.5-flash", "gemini-2.0-flash-lite-001", "google"),
                listOf("google", "gemini-1.5-pro", "gemini-2.5-pro", "google"),
                listOf("google", "gemini-2.0-flash", "gemini-2.0-flash-lite-001", "google"),
                listOf("google", "gemini-2.0-flash-lite", "gemini-2.0-flash-lite-001", "google"),
                listOf("google", "gemini-2.0-pro", "gemini-2.5-pro", "google"),
                listOf("google", "gemini-2.5-flash", "gemini-2.5-flash", "google"),
                listOf("google", "gemini-2.5-flash-lite", "gemini-2.5-flash-lite", "google"),
                listOf("google", "gemini-2.5-pro", "gemini-2.5-pro", "google"),
                listOf("openai", "gpt-4.1", "gpt-4.1", "openai"),
                listOf("openai", "gpt-4.1-mini", "gpt-4.1-mini", "openai"),
                listOf("openai", "gpt-4o", "gpt-4o", "openai"),
                listOf("openai", "gpt-4o-mini", "gpt-4o-mini", "openai"),
                listOf("openai", "o1", "o1", "openai"),
                listOf("openai", "o3", "o3", "openai"),
                listOf("openai", "o3-mini", "o3-mini", "openai"),
            )

        test("provider id round-trips through the Koog provider for all five built-ins") {
            for (id in KumlProviderId.BUILT_IN) {
                val koog = id.toKoogOrNull()
                koog.shouldNotBeNull()
                koog.toKumlProviderId() shouldBe id
            }
        }

        test("built-in ids map to the expected Koog markers") {
            KumlProviderId.OPENAI.toKoogOrNull() shouldBe LLMProvider.OpenAI
            KumlProviderId.ANTHROPIC.toKoogOrNull() shouldBe LLMProvider.Anthropic
            KumlProviderId.GOOGLE.toKoogOrNull() shouldBe LLMProvider.Google
            KumlProviderId.OLLAMA.toKoogOrNull() shouldBe LLMProvider.Ollama
        }

        test("gonka resolves to the kUML marker and is identical to the BuiltInProviders instance") {
            val koog = KumlProviderId.GONKA.toKoogOrNull()
            koog.shouldNotBeNull()
            koog.id shouldBe "gonka"
            koog shouldBe KoogProviders.GONKA
            BuiltInProviders.gonka().koogProvider shouldBe koog
        }

        test("a custom provider id has no Koog mapping and does not crash") {
            KumlProviderId(value = "acme").toKoogOrNull().shouldBeNull()
            KumlModelRef(provider = KumlProviderId(value = "acme"), modelId = "m").toKoogModel().shouldBeNull()
        }

        test("a foreign Koog provider maps to its own lowercase id") {
            LLMProvider.MistralAI.toKumlProviderId().value shouldBe LLMProvider.MistralAI.id.lowercase()
        }

        test("every model catalog entry resolves to exactly the pre-K1 LLModel") {
            golden.size shouldBe KoogCatalog.keys.size
            for ((providerId, modelId, expectedId, expectedProvider) in golden) {
                val ref = KumlModelRef(provider = KumlProviderId(value = providerId), modelId = modelId)
                val model = ref.toKoogModel()
                model.shouldNotBeNull()
                model.id shouldBe expectedId
                model.provider.id shouldBe expectedProvider
                // The registry path used by desktop agents resolves to the very same model.
                ProviderRegistry.builtIns().resolveKoogModel(providerId = providerId, modelId = modelId) shouldBe model
                // The Koog-free registry path knows the same pairs and keeps the configured id.
                ProviderRegistry.builtIns().resolveModelRef(providerId = providerId, modelId = modelId) shouldBe ref
            }
        }

        test("model catalog still lists the same primary model ids per provider") {
            ModelCatalog.modelsFor("openai") shouldContainExactlyInAnyOrder golden.filter { it[0] == "openai" }.map { it[1] }
            ModelCatalog.modelsFor("anthropic") shouldContainExactlyInAnyOrder golden.filter { it[0] == "anthropic" }.map { it[1] }
            ModelCatalog.modelsFor("google") shouldContainExactlyInAnyOrder golden.filter { it[0] == "google" }.map { it[1] }
        }

        test("ollama accepts arbitrary ids including colons and slashes") {
            for (modelId in listOf("llama3.2", "qwen3-coder:30b", "library/some-model:latest")) {
                val ref = KumlModelRef(provider = KumlProviderId.OLLAMA, modelId = modelId)
                val model = ref.toKoogModel()
                model.shouldNotBeNull()
                model.id shouldBe modelId
                model.provider shouldBe LLMProvider.Ollama
                model.toKumlModelRef() shouldBe ref
            }
        }

        test("gonka passes any model id through") {
            val model = KumlModelRef(provider = KumlProviderId.GONKA, modelId = "net/hosted-1").toKoogModel()
            model.shouldNotBeNull()
            model.id shouldBe "net/hosted-1"
        }

        test("unknown model id of a table-backed provider falls back to a generic LLModel") {
            val model = KumlModelRef(provider = KumlProviderId.OPENAI, modelId = "gpt-99-future").toKoogModel()
            model.shouldNotBeNull()
            model shouldBe LLModel(LLMProvider.OpenAI, "gpt-99-future")
        }

        test("LLModel to KumlModelRef keeps identity only") {
            LLModel(LLMProvider.Anthropic, "claude-x").toKumlModelRef() shouldBe
                KumlModelRef(provider = KumlProviderId.ANTHROPIC, modelId = "claude-x")
        }

        test("a legacy ai-settings.json still loads and all its provider ids are valid KumlProviderIds") {
            val legacy =
                """
                {"schemaVersion":1,"enabledProviders":["openai","ollama","gonka"],"defaultProvider":"ollama",
                 "defaultModels":{"openai":"gpt-4o","ollama":"llama3.2"},"privacyMode":true,"temperature":0.2}
                """.trimIndent()
            val settings = KumlAiSettingsStore.DEFAULT_JSON.decodeFromString(KumlAiSettings.serializer(), legacy)
            settings.defaultProvider shouldBe "ollama"
            for (id in settings.enabledProviders) {
                KumlProviderId(value = id).toKoogOrNull().shouldNotBeNull()
            }
        }
    })
