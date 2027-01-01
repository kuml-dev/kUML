package dev.kuml.cli

import java.io.File
import java.nio.file.Path

/**
 * Resolves the output format and default output path for the render command.
 *
 * Format resolution priority:
 * 1. `--format` flag, if set
 * 2. Suffix of `--output` path, if it is the extension of a built-in format
 * 3. Fallback: `"svg"`
 *
 * A suffix never selects a renderer plugin; only `--format` does.
 */
internal object FormatResolver {
    /** Formats of `kuml render` without plugins, in the order of the help text. */
    internal val BUILT_IN_FORMATS: Set<String> = linkedSetOf("svg", "png", "latex", "tex", "apng", "webp", "mp4")

    /**
     * Resolves the output format from the given options.
     *
     * @param format Explicit `--format` option value, or null if not set.
     * @param output Explicit `--output` path, or null if not set.
     * @param input The input script file (used as fallback context).
     * @return The resolved format: a built-in format (`tex` becomes `latex`) or the unchanged `--format` value.
     */
    internal fun resolve(
        format: String?,
        output: Path?,
        @Suppress("UNUSED_PARAMETER") input: File,
    ): String {
        if (format != null) {
            // `tex` is an alias for `latex` — the file extension users expect.
            return if (format == "tex") "latex" else format
        }
        if (output != null) {
            val name = output.fileName?.toString() ?: ""
            if (name.endsWith(".svg")) return "svg"
            if (name.endsWith(".png")) return "png"
            if (name.endsWith(".tex")) return "latex"
            if (name.endsWith(".apng")) return "apng"
            if (name.endsWith(".webp")) return "webp"
            if (name.endsWith(".mp4")) return "mp4"
        }
        return "svg"
    }

    /**
     * Computes the default output path when `--output` is not set.
     *
     * Strips `.kuml.kts` or `.kts` from the input filename and appends the format suffix.
     *
     * Examples:
     * - `order.kuml.kts` + `svg` → `order.svg`
     * - `order.kts` + `png` → `order.png`
     *
     * @param input The input script file.
     * @param format The resolved output format; a plugin format is used as the file extension.
     * @return The default output [Path] adjacent to the input file.
     */
    internal fun defaultOutput(
        input: File,
        format: String,
    ): Path {
        val base =
            input.name
                .removeSuffix(".kuml.kts")
                .removeSuffix(".kts")
        val parent = input.parentFile ?: File(".")
        // Map internal format key → on-disk extension.
        val ext =
            when (format) {
                "latex" -> "tex"
                else -> format
            }
        return parent.resolve("$base.$ext").toPath()
    }
}
