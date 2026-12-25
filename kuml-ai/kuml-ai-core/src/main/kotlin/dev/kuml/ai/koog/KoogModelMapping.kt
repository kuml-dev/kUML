package dev.kuml.ai.koog

import ai.koog.prompt.llm.LLMProvider
import ai.koog.prompt.llm.LLModel
import dev.kuml.ai.provider.ProviderRegistry
import dev.kuml.ai.spi.KumlModelRef

/**
 * Resolves a model string for a Koog provider to a Koog [LLModel].
 *
 * Order is significant and unchanged from the pre-K1 `ProviderRegistry`: Ollama pass-through,
 * Gonka pass-through (dynamic network catalog), table lookup, then generic `LLModel(provider, id)`
 * for unknown ids of a table-backed provider. Unknown providers resolve to null.
 */
internal fun resolveKoogModel(
    koogProvider: LLMProvider,
    modelId: String,
): LLModel? {
    if (koogProvider == LLMProvider.Ollama) return KoogCatalog.resolveOllama(modelId)
    if (koogProvider.id == KoogProviders.GONKA_PROVIDER_ID) return LLModel(koogProvider, modelId)

    val providerId =
        when (koogProvider) {
            LLMProvider.OpenAI -> "openai"
            LLMProvider.Anthropic -> "anthropic"
            LLMProvider.Google -> "google"
            else -> return null
        }
    return KoogCatalog.resolve(providerId = providerId, modelId = modelId) ?: LLModel(koogProvider, modelId)
}

/**
 * Resolves this reference to the Koog [LLModel] (including catalog metadata and legacy-alias
 * resolution), or null for custom providers / unknown providers.
 *
 * This is a deliberately small public bridge for modules that still talk to Koog directly
 * (desktop agent loop, until wave K2). See ADR-0017.
 */
public fun KumlModelRef.toKoogModel(): LLModel? {
    val koog = provider.toKoogOrNull() ?: return null
    return resolveKoogModel(koogProvider = koog, modelId = modelId)
}

/**
 * Identity-only mapping: provider + model id. Capabilities and context length are dropped on
 * purpose (they live in the catalog), see ADR-0017.
 */
public fun LLModel.toKumlModelRef(): KumlModelRef = KumlModelRef(provider = provider.toKumlProviderId(), modelId = id)

/**
 * Registry-based variant of [toKoogModel] for a provider id string as stored in settings.
 * Returns null for unregistered ids and for custom SPI providers (no Koog mapping).
 */
public fun ProviderRegistry.resolveKoogModel(
    providerId: String,
    modelId: String,
): LLModel? {
    val provider = get(providerId) ?: return null
    val koog = provider.koogProvider ?: return null // custom providers not resolvable
    return resolveKoogModel(koogProvider = koog, modelId = modelId)
}
