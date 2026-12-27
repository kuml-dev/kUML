package dev.kuml.ui.validate

/**
 * Makes a user-supplied value safe for a finding message: control characters removed (no log injection) and
 * cut to 40 characters (no message inflation). For the rules that live in other modules.
 */
public object UiDiagnosticText {
    /** [text] cleaned and cut. */
    public fun plain(text: String): String = shownPlain(text = text)

    /** Like [plain], in double quotes. */
    public fun quoted(text: String): String = shown(text = text)
}
