package dev.kuml.ui.dsl.print

/** Maximum line width of the printed script; a longer statement puts every argument on its own line. */
internal const val MAX_LINE_WIDTH = 100

/** One indentation level of the printed script. */
internal const val INDENT = "    "

private const val CONTROL_LIMIT = 0x20
private const val DELETE = 0x7F
private const val C1_LAST = 0x9F
private const val LINE_SEPARATOR = 0x2028
private const val PARAGRAPH_SEPARATOR = 0x2029
private const val BYTE_ORDER_MARK = 0xFEFF
private const val HIGH_SURROGATE_FIRST = 0xD800
private const val HIGH_SURROGATE_LAST = 0xDBFF
private const val LOW_SURROGATE_FIRST = 0xDC00
private const val LOW_SURROGATE_LAST = 0xDFFF
private const val HEX_RADIX = 16
private const val UNICODE_DIGITS = 4

/**
 * Kotlin string literal for [value]. Escapes `"`, `\`, `$` (string templates), the usual line
 * breaks and every character that is invisible or ambiguous (control characters, line separators,
 * the byte order mark and unpaired surrogates) as `\uXXXX`. Valid surrogate pairs (emoji) and all
 * other characters stay as they are. No platform formatter is used, so JVM, JS and Wasm agree.
 */
internal fun quote(value: String): String {
    val out = StringBuilder(value.length + 2)
    out.append('"')
    var i = 0
    while (i < value.length) {
        val c = value[i]
        val code = c.code
        when {
            c == '"' -> out.append('\\').append('"')
            c == '\\' -> out.append('\\').append('\\')
            c == '$' -> out.append('\\').append('$')
            c == '\n' -> out.append('\\').append('n')
            c == '\r' -> out.append('\\').append('r')
            c == '\t' -> out.append('\\').append('t')
            code in HIGH_SURROGATE_FIRST..HIGH_SURROGATE_LAST &&
                i + 1 < value.length &&
                value[i + 1].code in LOW_SURROGATE_FIRST..LOW_SURROGATE_LAST -> {
                out.append(c).append(value[i + 1])
                i++
            }
            needsUnicodeEscape(code = code) -> out.append(unicodeEscape(code = code))
            else -> out.append(c)
        }
        i++
    }
    out.append('"')
    return out.toString()
}

private fun needsUnicodeEscape(code: Int): Boolean =
    code < CONTROL_LIMIT ||
        code in DELETE..C1_LAST ||
        code == LINE_SEPARATOR ||
        code == PARAGRAPH_SEPARATOR ||
        code == BYTE_ORDER_MARK ||
        code in HIGH_SURROGATE_FIRST..LOW_SURROGATE_LAST

private fun unicodeEscape(code: Int): String = "\\u" + code.toString(HEX_RADIX).padStart(UNICODE_DIGITS, '0')

/** Literal of an optional string: the quoted text or `null`. */
internal fun quoteOrNull(value: String?): String = if (value == null) "null" else quote(value = value)
