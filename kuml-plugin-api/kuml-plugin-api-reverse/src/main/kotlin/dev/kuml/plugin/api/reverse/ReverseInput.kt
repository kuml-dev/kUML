package dev.kuml.plugin.api.reverse

/**
 * Input of [KumlPluginReverseEngine.analyze].
 *
 * Stability: experimental (ADR-0018).
 *
 * @property files the source files the host has collected and read, per source root sorted by [SourceFile.path].
 * @property modelName name of the resulting model.
 */
public class ReverseInput(
    public val files: List<SourceFile>,
    public val modelName: String,
)
