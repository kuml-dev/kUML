package dev.kuml.ui.dsl

private const val COMBINING_FIRST = '\u0300'
private const val COMBINING_LAST = '\u036F'

/** Slug rule of ADR-0019 2.6; the same result on JVM, JS and Wasm (no platform normalizer). */
internal object Slug {
    /**
     * Slug of [text]: lowercase, German folds, extra letter folds, Latin decomposition table,
     * combining marks dropped, everything outside `[a-z0-9]` becomes `-`, runs of `-` collapse,
     * `-` is trimmed at both ends. Returns `""` for an empty rest; the caller falls back to the
     * kind name. Scripts outside the tables (Latin Extended-B, Greek, CJK, emoji) turn into `-`.
     */
    fun of(text: String): String {
        val folded = StringBuilder(text.length + 8)
        for (c in text.lowercase()) {
            val replacement = GERMAN_FOLDS[c] ?: EXTRA_LETTER_FOLDS[c] ?: LATIN_DECOMPOSITION[c]
            if (replacement != null) {
                folded.append(replacement)
            } else if (c !in COMBINING_FIRST..COMBINING_LAST) {
                folded.append(c)
            }
        }
        val out = StringBuilder(folded.length)
        var lastDash = true
        for (c in folded) {
            if (c in 'a'..'z' || c in '0'..'9') {
                out.append(c)
                lastDash = false
            } else if (!lastDash) {
                out.append('-')
                lastDash = true
            }
        }
        if (out.isNotEmpty() && out.last() == '-') out.setLength(out.length - 1)
        return out.toString()
    }
}
