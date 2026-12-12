package dev.kuml.transform.bpmnuml

/** Shared escaping for text written into generated `.kuml.kts` scripts (string literals and `//` comments). */
internal object ScriptText {
    /** [s] as the content of a Kotlin string literal; `$` is escaped so no string template can be evaluated. */
    fun escapeString(s: String): String =
        s
            .replace("\\", "\\\\")
            .replace("$", "\\$")
            .replace("\"", "\\\"")
            .replace("\n", "\\n")
            .replace("\r", "\\r")

    /** [s] as one safe comment fragment: line breaks (also Unicode ones) become spaces so it cannot leave the `//` line. */
    fun commentText(s: String): String =
        s
            .map {
                if (it == '\n' || it == '\r' || it == '\u0085' || it == ' ' || it == ' ' || it.isISOControl()) ' ' else it
            }.joinToString("")
}
