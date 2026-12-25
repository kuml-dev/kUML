package dev.kuml.ai.provider

import dev.kuml.ai.koog.KoogClients
import dev.kuml.ai.koog.KoogProviders
import dev.kuml.ai.koog.toKoogOrNull
import dev.kuml.ai.spi.KumlProviderId

/**
 * Factory functions for the five built-in providers.
 *
 * Each provider maps a kUML string id to a [KumlLlmProvider]. Since wave K1 (ADR-0017) all
 * Koog-specific construction — the `LLMProvider` markers and the reflective `LLMClient`
 * factories (V3.1.15 tree-shaking: client JARs are `runtimeOnly`) — lives in the adapter
 * package `dev.kuml.ai.koog` ([KoogClients], [KoogProviders]).
 *
 * **Gonka:** unlike the other four, Gonka's marker and client ship in one third-party jar
 * (`de.betchvaia:koog-gonka`). kUML constructs its own marker for Gonka (see
 * [KoogProviders.GONKA]); only the *client* is behind `runtimeOnly` + reflection.
 */
public object BuiltInProviders {
    /** kUML's own provider id AND the `LLMProvider.id` string koog-gonka's own provider uses. */
    internal const val GONKA_PROVIDER_ID: String = KoogProviders.GONKA_PROVIDER_ID

    /** Resolves a `KoogHttpClient.Factory` via ServiceLoader; see [KoogClients.resolveHttpClientFactory]. */
    internal fun resolveHttpClientFactory(): Any = KoogClients.resolveHttpClientFactory()

    public fun openAi(): KumlLlmProvider =
        KumlLlmProvider(
            id = "openai",
            displayName = "OpenAI",
            koogProvider = KumlProviderId.OPENAI.toKoogOrNull(),
            isLocal = false,
            clientFactory = { key -> KoogClients.openAi(apiKey = key) },
            supportedModels = ModelCatalog.descriptorsFor("openai"),
        )

    public fun anthropic(): KumlLlmProvider =
        KumlLlmProvider(
            id = "anthropic",
            displayName = "Anthropic",
            koogProvider = KumlProviderId.ANTHROPIC.toKoogOrNull(),
            isLocal = false,
            clientFactory = { key -> KoogClients.anthropic(apiKey = key) },
            supportedModels = ModelCatalog.descriptorsFor("anthropic"),
        )

    public fun google(): KumlLlmProvider =
        KumlLlmProvider(
            id = "google",
            displayName = "Google Gemini",
            koogProvider = KumlProviderId.GOOGLE.toKoogOrNull(),
            isLocal = false,
            clientFactory = { key -> KoogClients.google(apiKey = key) },
            supportedModels = ModelCatalog.descriptorsFor("google"),
        )

    public fun ollama(): KumlLlmProvider =
        KumlLlmProvider(
            id = "ollama",
            displayName = "Ollama (local)",
            koogProvider = KumlProviderId.OLLAMA.toKoogOrNull(),
            isLocal = true,
            clientFactory = { _ -> KoogClients.ollama() },
            supportedModels = emptyList(), // dynamic model ids — no static catalog
        )

    /**
     * Gonka — decentralized/blockchain-based AI-compute network, OpenAI-compatible API.
     * Cloud provider (see [dev.kuml.ai.privacy.PrivacyMode] — deliberately NOT added to
     * `LOCAL_PROVIDERS`): calls leave the user's machine to third-party, network-selected
     * compute hosts, which is strictly worse for privacy than a single named corporate API.
     * Only ApiKey (Broker) auth is wired — `GonkaAuth.Wallet` is NOT used: its dispatch path
     * throws UnsupportedOperationException by design. Do not add a Wallet code path without
     * re-checking koog-gonka upstream.
     */
    public fun gonka(): KumlLlmProvider =
        KumlLlmProvider(
            id = GONKA_PROVIDER_ID,
            displayName = "Gonka",
            koogProvider = KumlProviderId.GONKA.toKoogOrNull(),
            isLocal = false,
            clientFactory = { key -> KoogClients.gonka(apiKey = key) },
            supportedModels = emptyList(), // dynamic, network-hosted model catalog — like Ollama
        )

    /** All five built-in providers as a list. */
    public fun all(): List<KumlLlmProvider> = listOf(openAi(), anthropic(), google(), ollama(), gonka())
}
