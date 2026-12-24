package dev.kuml.uml.constraint

/**
 * Parser for the multiplicity text of a pin or variable (`*`, `n`, `a..b`, `a..*`). Pure and platform-neutral.
 * A missing or blank text means the default `1`.
 */
internal object PinMultiplicityText {
    private const val MAX_LENGTH = 20

    /** A parsed range; [upper] is `null` for an unbounded upper bound. */
    data class ParsedMultiplicity(
        val lower: Int,
        val upper: Int?,
    ) {
        val isInverted: Boolean get() = upper != null && upper < lower
    }

    /** Parses [text]; `null` on a syntax error (empty bound, negative or non-numeric number, too long, number overflow). */
    fun parse(text: String): ParsedMultiplicity? {
        val t = text.trim()
        if (t.isEmpty() || t.length > MAX_LENGTH) return null
        if (t == "*") return ParsedMultiplicity(lower = 0, upper = null)
        val dots = t.indexOf("..")
        if (dots < 0) {
            val n = number(t) ?: return null
            return ParsedMultiplicity(lower = n, upper = n)
        }
        val lower = number(t.substring(0, dots)) ?: return null
        val rest = t.substring(dots + 2).trim()
        val upper = if (rest == "*") null else number(rest) ?: return null
        return ParsedMultiplicity(lower = lower, upper = upper)
    }

    private fun number(raw: String): Int? {
        val s = raw.trim()
        if (s.isEmpty() || !s.all { it in '0'..'9' }) return null
        return s.toIntOrNull()
    }

    /** `null`/blank, `1` and `1..1` are exactly one; syntax errors and inverted ranges are not. */
    fun isExactlyOne(text: String?): Boolean {
        if (text.isNullOrBlank()) return true
        val p = parse(text) ?: return false
        return p.lower == 1 && p.upper == 1
    }

    /** `true` if [text] is present and either malformed or an inverted range. */
    fun isInvalid(text: String?): Boolean {
        if (text.isNullOrBlank()) return false
        val p = parse(text) ?: return true
        return p.isInverted
    }
}
