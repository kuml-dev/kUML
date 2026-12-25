package dev.kuml.ai.koog

import ai.koog.prompt.executor.clients.anthropic.AnthropicModels
import ai.koog.prompt.executor.clients.openai.OpenAIModels
import ai.koog.prompt.llm.LLMProvider
import ai.koog.prompt.llm.LLModel

/**
 * The (providerId, modelId) to Koog [LLModel] table. Pure Koog territory: the public,
 * Koog-free view of the same catalog is [dev.kuml.ai.provider.ModelCatalog].
 *
 * Koog 1.0.0 notes (V3.1.20): `AnthropicModels.Haiku_3` was removed — `Haiku_4_5` is the
 * entry-level model. Google models are raw [LLModel] instances so the catalog does not depend on
 * the (runtimeOnly, beta-pinned) Google client at compile time.
 */
internal object KoogCatalog {
    private val table: Map<Pair<String, String>, LLModel> =
        mapOf(
            // ── OpenAI ───────────────────────────────────────────────────────
            ("openai" to "gpt-4o") to OpenAIModels.Chat.GPT4o,
            ("openai" to "gpt-4o-mini") to OpenAIModels.Chat.GPT4oMini,
            ("openai" to "gpt-4.1") to OpenAIModels.Chat.GPT4_1,
            ("openai" to "gpt-4.1-mini") to OpenAIModels.Chat.GPT4_1Mini,
            ("openai" to "o1") to OpenAIModels.Chat.O1,
            ("openai" to "o3") to OpenAIModels.Chat.O3,
            ("openai" to "o3-mini") to OpenAIModels.Chat.O3Mini,
            // ── Anthropic ────────────────────────────────────────────────────
            // Legacy "claude-haiku-3" id still maps to Haiku_4_5 for settings compatibility.
            ("anthropic" to "claude-haiku-3") to AnthropicModels.Haiku_4_5,
            ("anthropic" to "claude-haiku-4-5") to AnthropicModels.Haiku_4_5,
            ("anthropic" to "claude-sonnet-4") to AnthropicModels.Sonnet_4,
            ("anthropic" to "claude-sonnet-4-5") to AnthropicModels.Sonnet_4_5,
            ("anthropic" to "claude-opus-4") to AnthropicModels.Opus_4,
            ("anthropic" to "claude-opus-4-5") to AnthropicModels.Opus_4_5,
            ("anthropic" to "claude-opus-4-6") to AnthropicModels.Opus_4_6,
            // ── Google ───────────────────────────────────────────────────────
            ("google" to "gemini-2.0-flash-lite") to LLModel(LLMProvider.Google, "gemini-2.0-flash-lite-001"),
            ("google" to "gemini-2.5-pro") to LLModel(LLMProvider.Google, "gemini-2.5-pro"),
            ("google" to "gemini-2.5-flash") to LLModel(LLMProvider.Google, "gemini-2.5-flash"),
            ("google" to "gemini-2.5-flash-lite") to LLModel(LLMProvider.Google, "gemini-2.5-flash-lite"),
            // Legacy aliases for compatibility with settings that used old model ids
            ("google" to "gemini-2.0-flash") to LLModel(LLMProvider.Google, "gemini-2.0-flash-lite-001"),
            ("google" to "gemini-2.0-pro") to LLModel(LLMProvider.Google, "gemini-2.5-pro"),
            ("google" to "gemini-1.5-pro") to LLModel(LLMProvider.Google, "gemini-2.5-pro"),
            ("google" to "gemini-1.5-flash") to LLModel(LLMProvider.Google, "gemini-2.0-flash-lite-001"),
        )

    /** All (providerId, modelId) keys, including legacy aliases. */
    val keys: Set<Pair<String, String>> get() = table.keys

    fun resolve(
        providerId: String,
        modelId: String,
    ): LLModel? = table[providerId to modelId]

    /** Ollama accepts any model name the user pulled — no table lookup. */
    fun resolveOllama(modelId: String): LLModel = LLModel(LLMProvider.Ollama, modelId)
}
