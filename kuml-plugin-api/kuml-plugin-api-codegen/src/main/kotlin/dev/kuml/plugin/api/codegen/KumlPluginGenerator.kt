package dev.kuml.plugin.api.codegen

import dev.kuml.core.model.KumlDiagram

/**
 * Model-to-text generator of a codegen plugin. Data in, data out: the generator must not write files itself,
 * it returns them and the host writes them into the output directory.
 *
 * Stability: experimental (ADR-0018).
 */
public interface KumlPluginGenerator {
    /** Unique identifier, e.g. "typescript". */
    public val id: String

    /** Human-readable name. */
    public val displayName: String

    /**
     * Generates files from [diagram].
     *
     * @param diagram The source diagram.
     * @param options Generator-specific options (package name, etc.).
     * @return The generated files. See [GeneratedFile] for the rules that their paths must follow.
     * @throws dev.kuml.codegen.api.CodeGenerationException for a business-logic failure
     */
    public fun generate(
        diagram: KumlDiagram,
        options: Map<String, String>,
    ): List<GeneratedFile>
}
