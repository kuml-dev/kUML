package dev.kuml.io.xmi

/**
 * Turns model text into names that may stand as an element name, an attribute name or a namespace prefix.
 * Stereotype, profile and tag names are user data; they never reach the document unsanitised.
 */
internal object XmlNames {
    /** Prefixes and names an application must not take (`xml…` is reserved by XML Namespaces). */
    private fun isReserved(name: String): Boolean {
        val lower = name.lowercase()
        return lower == "xmi" || lower == "uml" || lower.startsWith("xml")
    }

    /**
     * An NCName without `.` and `:` from [raw]: `A-Z a-z 0-9 _ -` stay, anything else becomes `_`, the first character is
     * a letter or `_`, at most [OmgXmi.MAX_NAME_LENGTH] characters. A reserved name gets the prefix `p_`.
     */
    fun ncName(raw: String): String {
        val result = StringBuilder()
        // By code point: a supplementary character is one replacement, not two.
        raw.codePoints().limit(OmgXmi.MAX_NAME_LENGTH.toLong()).forEach { cp ->
            val c = if (cp < 128) cp.toChar() else '_'
            result.append(if (c in 'a'..'z' || c in 'A'..'Z' || c in '0'..'9' || c == '_' || c == '-') c else '_')
        }
        if (result.isEmpty()) return "_"
        if (result[0] !in 'a'..'z' && result[0] !in 'A'..'Z' && result[0] != '_') result.insert(0, '_')
        val name = result.toString()
        return if (isReserved(name)) "p_$name" else name
    }

    /** [candidate] if it is not in [taken], otherwise with `_2`, `_3` … (the suffix never exceeds the length cap by more than a few characters). */
    fun unique(
        candidate: String,
        taken: Set<String>,
    ): String {
        if (candidate !in taken) return candidate
        var n = 2
        while ("${candidate}_$n" in taken) n++
        return "${candidate}_$n"
    }
}
