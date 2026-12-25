package dev.kuml.ai.spi

/**
 * Backend-neutral reference to a model: provider plus the model id as configured by the user
 * (the same string stored in settings, e.g. `gemini-1.5-pro`).
 *
 * This is **identity only**. Capabilities, context length and legacy-alias resolution
 * (`gemini-1.5-pro` resolving to a newer model) live in the model catalog of the backend
 * adapter and are resolved when a call is made. Converting a backend model back into a
 * [KumlModelRef] therefore intentionally drops that metadata (see ADR-0017).
 */
public data class KumlModelRef(
    val provider: KumlProviderId,
    val modelId: String,
)
