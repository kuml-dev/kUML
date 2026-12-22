package dev.kuml.ui.validate

private const val MAX_SHOWN_LENGTH = 40
private const val DEL = 127
private const val C1_START = 0x80
private const val C1_END = 0x9f

private fun isControl(c: Char): Boolean = c.code < ' '.code || c.code == DEL || c.code in C1_START..C1_END

/**
 * Text of a user-supplied value for a message: control characters removed (no log injection), cut to
 * 40 characters (no message inflation) and marked with "..." where it was cut. Cost is bounded by the cut.
 */
internal fun shownPlain(text: String): String {
    val cut = text.take(MAX_SHOWN_LENGTH).filterNot { isControl(c = it) }
    return if (text.length > MAX_SHOWN_LENGTH) "$cut..." else cut
}

/** Like [shownPlain], in double quotes. */
internal fun shown(text: String): String = "\"${shownPlain(text = text)}\""
