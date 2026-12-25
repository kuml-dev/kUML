package dev.kuml.ai.spi

/**
 * Stable, backend-neutral identity of an LLM provider (e.g. `openai`, `ollama`).
 *
 * This is a value class rather than an enum because custom SPI providers
 * ([KumlLlmProviderSpi]) may use arbitrary ids. It deliberately carries no reference to any
 * agent-framework type, so that the framework backend can be exchanged later (wave K1,
 * ADR-0017).
 *
 * The [value] is the same lowercase string that is persisted in `ai-settings.json`.
 */
@JvmInline
public value class KumlProviderId(
    public val value: String,
) {
    init {
        require(value.isNotBlank()) { "KumlProviderId must not be blank" }
    }

    override fun toString(): String = value

    public companion object {
        public val OPENAI: KumlProviderId = KumlProviderId(value = "openai")
        public val ANTHROPIC: KumlProviderId = KumlProviderId(value = "anthropic")
        public val GOOGLE: KumlProviderId = KumlProviderId(value = "google")
        public val OLLAMA: KumlProviderId = KumlProviderId(value = "ollama")
        public val GONKA: KumlProviderId = KumlProviderId(value = "gonka")

        /** The five providers that ship with kUML. */
        public val BUILT_IN: Set<KumlProviderId> = linkedSetOf(OPENAI, ANTHROPIC, GOOGLE, OLLAMA, GONKA)
    }
}
