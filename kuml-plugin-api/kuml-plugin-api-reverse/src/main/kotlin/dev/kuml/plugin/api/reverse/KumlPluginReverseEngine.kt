package dev.kuml.plugin.api.reverse

/**
 * A source-to-model engine of a reverse plugin. It reads no files: the host collects the files that match
 * [includeGlobs] and not [excludeGlobs], reads them and passes their text.
 *
 * Globs follow [dev.kuml.codegen.reverse.SourceFileFilter]: they match the file name or the path relative to
 * the source root, for example `*.cs` or `*.d.ts`.
 *
 * Stability: experimental (ADR-0018).
 */
public interface KumlPluginReverseEngine {
    /** Machine-readable id, for example `csharp`. */
    public val id: String

    /** Human-readable one-liner. */
    public val description: String

    /** Files this engine analyses. Must not be empty. */
    public val includeGlobs: List<String>

    /** Files to leave out, even if they match [includeGlobs]. */
    public val excludeGlobs: List<String> get() = emptyList()

    /**
     * Analyses the files of [input] and returns a model.
     *
     * The host calls this on a thread of its own and waits for a limited time (in `kuml reverse` 300 seconds unless
     * `--plugin-timeout` says otherwise). Then the thread is interrupted and the run fails; an engine with long work
     * should react to the interrupt.
     */
    public fun analyze(input: ReverseInput): ReverseOutput
}
