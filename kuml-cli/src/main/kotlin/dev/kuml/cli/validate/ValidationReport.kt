package dev.kuml.cli.validate

import java.io.File
import java.nio.file.Path

/** Level of a finding in a machine-readable validation report. */
internal enum class ReportLevel { ERROR, WARNING, NOTE }

/** One finding of `kuml validate`, already mapped for the SARIF and JUnit writers. */
internal data class ReportFinding(
    val ruleId: String,
    /** [ReportLevel.ERROR] exactly when the finding makes the run fail. */
    val level: ReportLevel,
    /** The original severity: `error`, `warning` or `hint`. */
    val severity: String,
    val category: String,
    val message: String,
    val line: Int? = null,
    /** Only meaningful together with [line]. */
    val column: Int? = null,
    /** Element id or name. */
    val location: String? = null,
    /** Title of the rule; set for the rules that have one (traceability). */
    val ruleDescription: String? = null,
)

/** The content of one `kuml validate` report. */
internal data class ValidationReport(
    /** Relative to the working directory with `/` separators, not encoded (JUnit). */
    val displayPath: String,
    /** Percent-encoded (SARIF). */
    val artifactUri: String,
    val findings: List<ReportFinding>,
    val exitCode: Int,
)

/** Text hygiene of reports: no local directories, no control or bidi characters, bounded size. */
internal object ReportText {
    const val MAX_MESSAGE: Int = 4_000

    /** Findings beyond this number are replaced by one `KUML-REPORT-TRUNCATED` finding. */
    const val MAX_FINDINGS: Int = 5_000

    private const val REPLACEMENT = '\uFFFD'

    /**
     * Removes the local prefixes of [workingDir] (to nothing) and [userHome] (to `~`), replaces characters that are
     * not allowed in a report by U+FFFD and truncates to [max] without cutting a surrogate pair. [extraRoots] are
     * treated like [workingDir]. The most specific prefix is replaced first.
     */
    fun clean(
        text: String,
        workingDir: File,
        userHome: String?,
        max: Int = MAX_MESSAGE,
        extraRoots: List<File> = emptyList(),
    ): String {
        // Pattern and replacement, longest prefix first.
        val rules = mutableListOf<Triple<Int, Regex, String>>()
        for (root in extraRoots + workingDir) {
            for (variant in variants(root.path)) {
                rules += Triple(variant.length, Regex(Regex.escape(variant) + "[/\\\\]"), "")
            }
        }
        if (!userHome.isNullOrEmpty()) {
            for (variant in variants(userHome)) {
                // Not inside a longer name: /home/ann must not rewrite /home/anna.
                rules += Triple(variant.length, Regex(Regex.escape(variant) + "(?![\\p{L}\\p{N}_-])"), "~")
            }
        }
        var result = text
        for ((_, pattern, replacement) in rules.sortedByDescending { it.first }) {
            result = pattern.replace(result) { replacement }
        }
        return truncate(text = scrub(result), max = max)
    }

    /** The path of [file] relative to [workingDir] with `/`, or only the file name when it lies outside. */
    fun displayPath(
        file: File,
        workingDir: File,
    ): String {
        val path = file.absoluteFile.toPath()
        val base = workingDir.absoluteFile.toPath()
        // `..` behind a symlink cannot be removed textually.
        if (path.none { it.toString() == ".." }) {
            relative(path = path.normalize(), base = base.normalize())?.let { return it }
        }
        val real = runCatching { path.toRealPath() }.getOrNull()
        val realBase = runCatching { base.toRealPath() }.getOrNull()
        if (real != null && realBase != null) {
            relative(path = real, base = realBase)?.let { return it }
        }
        return file.name
    }

    /** Percent-encodes every segment of [displayPath] (UTF-8), keeping only the unreserved characters of RFC 3986. */
    fun uri(displayPath: String): String =
        displayPath.split('/').joinToString("/") { segment ->
            buildString {
                for (byte in segment.toByteArray(Charsets.UTF_8)) {
                    val c = byte.toInt().and(0xFF).toChar()
                    if (c in 'a'..'z' || c in 'A'..'Z' || c in '0'..'9' || c in "-._~") {
                        append(c)
                    } else {
                        append('%').append(
                            c.code
                                .toString(16)
                                .uppercase()
                                .padStart(2, '0'),
                        )
                    }
                }
            }
        }

    private fun relative(
        path: Path,
        base: Path,
    ): String? = if (path != base && path.startsWith(base)) base.relativize(path).joinToString("/") { it.toString() } else null

    /** Textual and real form of a directory, also with `/` instead of `\`. Empty and root directories are ignored. */
    private fun variants(directory: String): List<String> {
        if (directory.isEmpty()) return emptyList()
        val file = File(directory)
        val forms =
            listOfNotNull(
                runCatching {
                    file.absoluteFile
                        .toPath()
                        .normalize()
                        .toString()
                }.getOrNull(),
                runCatching { file.canonicalPath }.getOrNull(),
                directory,
            )
        return forms
            .flatMap { listOf(it, it.replace('\\', '/')) }
            .map { it.trimEnd('/', '\\') }
            .filterNot { it.isEmpty() || it.matches(Regex("[A-Za-z]:")) }
            .distinct()
    }

    private fun scrub(text: String): String {
        val result = StringBuilder(text.length)
        var i = 0
        while (i < text.length) {
            val c = text[i]
            if (c.isHighSurrogate() && i + 1 < text.length && text[i + 1].isLowSurrogate()) {
                result.append(c).append(text[i + 1])
                i += 2
                continue
            }
            result.append(if (isForbidden(c)) REPLACEMENT else c)
            i++
        }
        return result.toString()
    }

    private fun isForbidden(c: Char): Boolean {
        val code = c.code
        return (code < 0x20 && c != '\t' && c != '\n' && c != '\r') ||
            code in 0x7f..0x9f ||
            code == 0x061c ||
            code == 0x200e ||
            code == 0x200f ||
            code in 0x202a..0x202e ||
            code in 0x2066..0x2069 ||
            c.isSurrogate() ||
            code == 0xfffe ||
            code == 0xffff
    }

    private fun truncate(
        text: String,
        max: Int,
    ): String {
        if (text.length <= max) return text
        val end = if (max > 0 && text[max - 1].isHighSurrogate()) max - 1 else max
        return text.substring(0, end)
    }
}
