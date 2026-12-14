package dev.kuml.transform.bpmnuml

/** Shared escaping for text written into generated `.kuml.kts` scripts (string literals and `//` comments). */
internal object ScriptText {
    /**
     * [s] as the content of a Kotlin string literal; `$` is escaped so no string template can be evaluated. Control
     * characters and the Unicode line separators are written as `\uXXXX`, so the value is restored exactly.
     */
    fun escapeString(s: String): String =
        buildString(s.length) {
            for (c in s) {
                when {
                    c == '\\' -> append("\\\\")
                    c == '$' -> append("\\$")
                    c == '"' -> append("\\\"")
                    c == '\n' -> append("\\n")
                    c == '\r' -> append("\\r")
                    c.isISOControl() || c.code == LINE_SEPARATOR || c.code == PARAGRAPH_SEPARATOR ->
                        append("\\u").append(c.code.toString(16).padStart(4, '0'))
                    else -> append(c)
                }
            }
        }

    private const val LINE_SEPARATOR = 0x2028
    private const val PARAGRAPH_SEPARATOR = 0x2029

    /** [s] as one safe comment fragment: line breaks (also Unicode ones) become spaces so it cannot leave the `//` line. */
    fun commentText(s: String): String =
        s
            .map {
                if (it == '\n' || it == '\r' || it == '\u0085' || it == ' ' || it == ' ' || it.isISOControl()) ' ' else it
            }.joinToString("")
}
