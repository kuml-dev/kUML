package dev.kuml.ai.koog

import ai.koog.prompt.llm.LLMProvider
import dev.kuml.ai.spi.KumlProviderId

/**
 * Koog-side provider marker objects that are not statically exposed by Koog itself.
 *
 * Gonka's `LLMProvider` marker is constructed by kUML (see [GonkaProviderMarker]) so that the
 * `koog-gonka` jar stays `runtimeOnly`.
 */
internal object KoogProviders {
    /** kUML's own provider id AND the `LLMProvider.id` string koog-gonka's own provider uses. */
    const val GONKA_PROVIDER_ID: String = "gonka"

    /**
     * kUML's own [LLMProvider] marker for Gonka — deliberately NOT a reflective load of
     * koog-gonka's own `GonkaLLMProvider` object. Koog's `LLMProvider.equals()`/`hashCode()`
     * are structural on (id, display), so this independently constructed instance is
     * interchangeable with koog-gonka's own marker for every `MultiLLMPromptExecutor` lookup.
     *
     * Declared as a private named `object` subclass (not a bare `LLMProvider(...)` call) so that
     * the vault key — derived from `::class.simpleName` — stays unique and stable
     * ("gonkaprovidermarker"), see [vaultKeyName].
     */
    private object GonkaProviderMarker : LLMProvider(GONKA_PROVIDER_ID, "Gonka")

    val GONKA: LLMProvider = GonkaProviderMarker
}

/**
 * Maps a kUML provider id to the Koog [LLMProvider], or `null` for providers Koog has no marker
 * for (custom SPI providers — Koog's [LLMProvider] cannot be extended by third parties).
 *
 * Gonka resolves to the kUML-built marker instance, never via a static Koog constant.
 */
internal fun KumlProviderId.toKoogOrNull(): LLMProvider? =
    when (value) {
        KumlProviderId.OPENAI.value -> LLMProvider.OpenAI
        KumlProviderId.ANTHROPIC.value -> LLMProvider.Anthropic
        KumlProviderId.GOOGLE.value -> LLMProvider.Google
        KumlProviderId.OLLAMA.value -> LLMProvider.Ollama
        KumlProviderId.GONKA.value -> KoogProviders.GONKA
        else -> null
    }

/**
 * Maps a Koog [LLMProvider] back to the kUML provider id.
 * Built-ins map to their well-known ids; any other Koog provider maps to its own lowercase id.
 */
internal fun LLMProvider.toKumlProviderId(): KumlProviderId =
    when {
        this == LLMProvider.OpenAI -> KumlProviderId.OPENAI
        this == LLMProvider.Anthropic -> KumlProviderId.ANTHROPIC
        this == LLMProvider.Google -> KumlProviderId.GOOGLE
        this == LLMProvider.Ollama -> KumlProviderId.OLLAMA
        id == KoogProviders.GONKA_PROVIDER_ID -> KumlProviderId.GONKA
        else -> KumlProviderId(value = id.lowercase())
    }

/**
 * The provider-specific segment of the API-key vault key (`kuml.ai.<segment>.apiKey`).
 *
 * **Must stay byte-identical to the pre-K1 value**, which was
 * `LLMProvider::class.simpleName.lowercase()` — Koog's concrete marker class names
 * (e.g. `openaillmprovider`, and `gonkaprovidermarker` for kUML's Gonka marker): otherwise
 * existing keychain entries would be orphaned. It is therefore derived from the Koog instance
 * exactly as before; the golden test `VaultKeyStabilityTest` pins the literal strings.
 * Custom providers (never persisted before K1) use their lowercase id.
 */
internal fun vaultKeyName(provider: KumlProviderId): String =
    provider.toKoogOrNull()?.let { it::class.simpleName?.lowercase() } ?: provider.value.lowercase()
