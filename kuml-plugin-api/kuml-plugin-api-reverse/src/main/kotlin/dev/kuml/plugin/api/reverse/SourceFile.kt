package dev.kuml.plugin.api.reverse

/**
 * One source file handed to a reverse engine.
 *
 * Stability: experimental (ADR-0018).
 *
 * @property path path relative to its source root, with `/` separators and without `..`. It is unique
 *   **within one root only**: two roots may contain files with the same path.
 * @property content the decoded text without a byte order mark.
 */
public class SourceFile(
    public val path: String,
    public val content: String,
)
