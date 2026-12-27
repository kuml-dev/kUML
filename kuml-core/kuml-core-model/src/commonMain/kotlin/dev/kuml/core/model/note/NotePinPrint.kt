package dev.kuml.core.model.note

import kotlin.math.abs

/**
 * The DSL call that creates this pin: `pin(side = NotePlacement.BELOW, gap = 48, shift = -120)`. Default values are left out.
 * Numbers are written without exponent and independent of locale and platform.
 */
public fun NotePin.toDsl(): String =
    buildString {
        append("pin(side = NotePlacement.").append(side.name)
        if (gap != NotePin.DEFAULT_GAP) append(", gap = ").append(formatPinNumber(gap))
        if (shift != 0.0) append(", shift = ").append(formatPinNumber(shift))
        append(")")
    }

/**
 * Plain decimal text of [value] (a finite number within the pin limits): integers without fraction, others as the shortest
 * digits of the platform with a possible exponent expanded (JVM and JS differ in when they use one).
 */
internal fun formatPinNumber(value: Double): String {
    if (value == 0.0) return "0"
    if (value % 1.0 == 0.0 && abs(value) < 1e15) return value.toLong().toString()
    return expandExponent(value.toString())
}

/** Rewrites `[-]d.ddd(E|e)[+|-]n` as a plain decimal; text without exponent is returned unchanged. */
internal fun expandExponent(text: String): String {
    val at = text.indexOfFirst { it == 'E' || it == 'e' }
    if (at < 0) return text
    val exponent = text.substring(at + 1).removePrefix("+").toInt()
    var mantissa = text.substring(0, at)
    val sign = if (mantissa.startsWith("-")) "-" else ""
    mantissa = mantissa.removePrefix("-")
    val dot = mantissa.indexOf('.')
    val intDigits = if (dot < 0) mantissa.length else dot
    val digits = mantissa.replace(".", "")
    val point = intDigits + exponent
    val plain =
        when {
            point <= 0 -> "0." + "0".repeat(-point) + digits
            point >= digits.length -> digits + "0".repeat(point - digits.length)
            else -> digits.substring(0, point) + "." + digits.substring(point)
        }
    val trimmed = if ('.' in plain) plain.trimEnd('0').trimEnd('.') else plain
    return sign + trimmed
}
