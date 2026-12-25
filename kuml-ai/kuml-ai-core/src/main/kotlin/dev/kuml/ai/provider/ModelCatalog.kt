package dev.kuml.ai.provider

import dev.kuml.ai.koog.KoogCatalog
import dev.kuml.ai.spi.ModelDescriptor

/**
 * Koog-free view of the model catalog: known model ids, display names and context windows per
 * provider id. The (providerId, modelId) to Koog `LLModel` table itself lives in the adapter
 * package (`dev.kuml.ai.koog.KoogCatalog`) since wave K1 (ADR-0017); adding a new model means
 * one line there plus its display name / context window here.
 *
 * Koog 1.0.0 changes (V3.1.20):
 * - AnthropicModels.Haiku_3 removed — replaced by Haiku_4_5 as the entry-level model.
 * - GoogleModels no longer compiled into kuml-ai-core (google client is runtimeOnly and
 *   pinned to 1.0.0-beta-preview7 which has a different GoogleModels API). Google models
 *   are now expressed as raw LLModel instances with known model-id strings so the catalog
 *   does not depend on the google client at compile time.
 */
public object ModelCatalog {
    /**
     * Context window sizes (in tokens) for known models.
     * Used to populate [ModelDescriptor.contextWindowTokens] in built-in provider listings.
     * Entries reflect publicly documented values; null means the context window is
     * unknown or dynamic.
     */
    private val contextWindows: Map<Pair<String, String>, Int> =
        mapOf(
            // ── OpenAI ───────────────────────────────────────────────────────
            ("openai" to "gpt-4o") to 128_000,
            ("openai" to "gpt-4o-mini") to 128_000,
            ("openai" to "gpt-4.1") to 1_047_576,
            ("openai" to "gpt-4.1-mini") to 1_047_576,
            ("openai" to "o1") to 200_000,
            ("openai" to "o3") to 200_000,
            ("openai" to "o3-mini") to 200_000,
            // ── Anthropic ────────────────────────────────────────────────────
            ("anthropic" to "claude-haiku-3") to 200_000,
            ("anthropic" to "claude-haiku-4-5") to 200_000,
            ("anthropic" to "claude-sonnet-4") to 200_000,
            ("anthropic" to "claude-sonnet-4-5") to 200_000,
            ("anthropic" to "claude-opus-4") to 200_000,
            ("anthropic" to "claude-opus-4-5") to 200_000,
            ("anthropic" to "claude-opus-4-6") to 200_000,
            // ── Google ───────────────────────────────────────────────────────
            ("google" to "gemini-2.0-flash-lite") to 1_048_576,
            ("google" to "gemini-2.5-pro") to 1_048_576,
            ("google" to "gemini-2.5-flash") to 1_048_576,
            ("google" to "gemini-2.5-flash-lite") to 1_048_576,
        )

    /**
     * Human-readable display names for known models.
     */
    private val displayNames: Map<Pair<String, String>, String> =
        mapOf(
            // ── OpenAI ───────────────────────────────────────────────────────
            ("openai" to "gpt-4o") to "GPT-4o",
            ("openai" to "gpt-4o-mini") to "GPT-4o Mini",
            ("openai" to "gpt-4.1") to "GPT-4.1",
            ("openai" to "gpt-4.1-mini") to "GPT-4.1 Mini",
            ("openai" to "o1") to "o1",
            ("openai" to "o3") to "o3",
            ("openai" to "o3-mini") to "o3-mini",
            // ── Anthropic ────────────────────────────────────────────────────
            ("anthropic" to "claude-haiku-4-5") to "Claude Haiku 4.5",
            ("anthropic" to "claude-sonnet-4") to "Claude Sonnet 4",
            ("anthropic" to "claude-sonnet-4-5") to "Claude Sonnet 4.5",
            ("anthropic" to "claude-opus-4") to "Claude Opus 4",
            ("anthropic" to "claude-opus-4-5") to "Claude Opus 4.5",
            ("anthropic" to "claude-opus-4-6") to "Claude Opus 4.6",
            // ── Google ───────────────────────────────────────────────────────
            ("google" to "gemini-2.0-flash-lite") to "Gemini 2.0 Flash Lite",
            ("google" to "gemini-2.5-pro") to "Gemini 2.5 Pro",
            ("google" to "gemini-2.5-flash") to "Gemini 2.5 Flash",
            ("google" to "gemini-2.5-flash-lite") to "Gemini 2.5 Flash Lite",
        )

    /** Returns all known model ids for a given provider. */
    public fun modelsFor(providerId: String): List<String> = KoogCatalog.keys.filter { it.first == providerId }.map { it.second }

    /**
     * Returns [ModelDescriptor] entries for all known models of a given provider.
     * Excludes legacy alias entries (the same model id may be listed only once).
     * Ollama and Gonka return an empty list — both have dynamic, network/locally-hosted
     * model catalogs rather than a static table (no verified ground truth for Gonka's
     * hosted model ids — fabricating plausible-looking ones would be worse than leaving
     * it dynamic).
     */
    public fun descriptorsFor(providerId: String): List<ModelDescriptor> {
        if (providerId == "ollama" || providerId == "gonka") return emptyList()
        // Deduplicate: some entries are legacy aliases pointing to the same LLModel.
        // Keep only primary entries (those whose modelId appears in displayNames).
        val primaryKeys = displayNames.keys.filter { it.first == providerId }
        return primaryKeys.map { key ->
            ModelDescriptor(
                modelId = key.second,
                displayName = displayNames[key] ?: key.second,
                contextWindowTokens = contextWindows[key],
            )
        }
    }
}
