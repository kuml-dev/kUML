package dev.kuml.io.xmi

/** XML 1.0 character rules and escaping. */
internal object XmlEscaping {
    private const val REPLACEMENT = '�'

    fun isXmlChar(cp: Int): Boolean =
        cp == 0x9 || cp == 0xA || cp == 0xD || cp in 0x20..0xD7FF || cp in 0xE000..0xFFFD || cp in 0x10000..0x10FFFF

    /** Replaces characters XML 1.0 cannot hold, unpaired surrogates included, by U+FFFD. */
    fun sanitize(
        s: String,
        onInvalid: (count: Int) -> Unit = {},
    ): String {
        var invalid = 0
        val result = StringBuilder(s.length)
        var i = 0
        while (i < s.length) {
            // An unpaired surrogate comes back as its own code, which is not an XML character.
            val cp = s.codePointAt(i)
            if (isXmlChar(cp)) {
                result.appendCodePoint(cp)
            } else {
                result.append(REPLACEMENT)
                invalid++
            }
            i += Character.charCount(cp)
        }
        if (invalid > 0) onInvalid(invalid)
        return result.toString()
    }

    /** Escapes an attribute value (in double quotes); line breaks and tabs survive as character references. */
    fun attr(s: String): String =
        buildString(s.length) {
            for (c in sanitize(s = s)) {
                when (c) {
                    '&' -> append("&amp;")
                    '<' -> append("&lt;")
                    '>' -> append("&gt;")
                    '"' -> append("&quot;")
                    '\'' -> append("&apos;")
                    '\t' -> append("&#9;")
                    '\n' -> append("&#10;")
                    '\r' -> append("&#13;")
                    else -> append(c)
                }
            }
        }

    /** Escapes element text. `>` is always escaped (`]]>`), and `\r` so that a parser keeps it. */
    fun text(s: String): String =
        buildString(s.length) {
            for (c in sanitize(s = s)) {
                when (c) {
                    '&' -> append("&amp;")
                    '<' -> append("&lt;")
                    '>' -> append("&gt;")
                    '\r' -> append("&#13;")
                    else -> append(c)
                }
            }
        }
}
