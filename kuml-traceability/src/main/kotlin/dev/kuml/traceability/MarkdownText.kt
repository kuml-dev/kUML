package dev.kuml.traceability

/** Longest content of one table cell or text fragment before it is visibly cut. */
internal const val MAX_CELL_CHARS: Int = 2_000
internal const val TRUNCATION_MARK: String = "… (truncated, see JSON)"

// Everything that can start a link, image, HTML tag, autolink, table cell, code span, emphasis,
// Obsidian comment (%%), tag, or math.
private const val ESCAPED = "\\`*_[]<>|~&!$%=#:@"

/** One line of Markdown built from trusted [literal] parts and escaped [user] strings, cut at [MAX_CELL_CHARS]. */
internal class Cell {
    private val out = StringBuilder()
    private var full = false

    fun literal(text: String): Cell {
        if (!full) append(text)
        return this
    }

    fun user(raw: String): Cell {
        var i = 0
        while (i < raw.length && !full) {
            val codePoint = raw.codePointAt(i)
            // `www.` would become a link without any Markdown syntax.
            if (codePoint == '.'.code &&
                i >= 3 &&
                raw.regionMatches(thisOffset = i - 3, other = "www", otherOffset = 0, length = 3, ignoreCase = true)
            ) {
                append("\\.")
            } else {
                token(codePoint)?.let { append(it) }
            }
            i += Character.charCount(codePoint)
        }
        return this
    }

    val isEmpty: Boolean get() = out.isEmpty()

    override fun toString(): String = out.toString()

    // Whole tokens only: a cut can never leave a lone backslash behind.
    private fun append(token: String) {
        if (out.length + token.length > MAX_CELL_CHARS) {
            out.append(TRUNCATION_MARK)
            full = true
        } else {
            out.append(token)
        }
    }

    private fun token(codePoint: Int): String? {
        if (codePoint == '\n'.code || codePoint == '\r'.code || codePoint == '\t'.code) return " "
        return when (Character.getType(codePoint).toByte()) {
            Character.CONTROL,
            Character.FORMAT,
            Character.SURROGATE,
            Character.LINE_SEPARATOR,
            Character.PARAGRAPH_SEPARATOR,
            -> null
            else -> {
                val text = String(Character.toChars(codePoint))
                if (text.length == 1 && text[0] in ESCAPED) "\\$text" else text
            }
        }
    }
}

internal object MarkdownText {
    fun cell(raw: String): String = Cell().user(raw).toString()
}
