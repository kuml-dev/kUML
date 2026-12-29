package dev.kuml.plugin.loader.text

/**
 * Neutralises text that comes from a plugin manifest, a plugin JAR or the registry before it is shown to a user.
 */
public object PluginDisplayText {
    /** Default upper bound of a sanitised string, in UTF-16 units. */
    public const val DEFAULT_MAX_LENGTH: Int = 200

    /**
     * Makes plugin- or registry-controlled text safe for a terminal: one line, no control/format characters, bounded length.
     *
     * Control, format (bidi, zero-width, tags), line/paragraph separator and unpaired surrogate code points are
     * replaced by `?` (not removed), so that manipulation stays visible. Longer text is cut and ends with `…`;
     * a surrogate pair is never split.
     */
    public fun sanitize(
        raw: String,
        maxLength: Int = DEFAULT_MAX_LENGTH,
    ): String {
        require(maxLength >= 1) { "maxLength must be positive" }
        val out = StringBuilder()
        var index = 0
        while (index < raw.length && out.length <= maxLength) {
            val codePoint = raw.codePointAt(index)
            index += Character.charCount(codePoint)
            if (isUnsafe(codePoint)) out.append('?') else out.appendCodePoint(codePoint)
        }
        if (out.length <= maxLength) return out.toString()
        var cut = maxLength - 1
        if (cut > 0 && out[cut - 1].isHighSurrogate()) cut--
        return out.substring(0, cut) + "…"
    }

    private fun isUnsafe(codePoint: Int): Boolean =
        when (Character.getType(codePoint).toByte()) {
            Character.CONTROL,
            Character.FORMAT,
            Character.LINE_SEPARATOR,
            Character.PARAGRAPH_SEPARATOR,
            Character.SURROGATE,
            -> true
            else -> false
        }
}
