package dev.kuml.io.svg.ui

import kotlin.math.pow

private const val CHANNEL_MAX = 255.0
private const val LOW_THRESHOLD = 0.04045
private const val LOW_DIVISOR = 12.92
private const val GAMMA_OFFSET = 0.055
private const val GAMMA_DIVISOR = 1.055
private const val GAMMA = 2.4
private const val RED_WEIGHT = 0.2126
private const val GREEN_WEIGHT = 0.7152
private const val BLUE_WEIGHT = 0.0722
private const val FLARE = 0.05
private const val HEX_LENGTH = 7
private const val HEX_RADIX = 16

/**
 * Contrast ratio after WCAG 2.2 (success criterion 1.4.3, relative luminance of sRGB). The result is not
 * rounded: WCAG does not allow rounding up, so a ratio of 4.49 does not reach 4.5. A color that is not
 * `#RRGGBB` gives `null`, never black.
 */
public object WcagContrast {
    /** `#RRGGBB` (case-insensitive) as three channels 0..255, or `null` for anything else. */
    public fun parse(color: String): IntArray? {
        if (color.length != HEX_LENGTH || color[0] != '#') return null
        val out = IntArray(3)
        for (i in 0 until 3) {
            val hi = digit(color[1 + 2 * i])
            val lo = digit(color[2 + 2 * i])
            if (hi < 0 || lo < 0) return null
            out[i] = hi * HEX_RADIX + lo
        }
        return out
    }

    /** Relative luminance 0.0 (black) to 1.0 (white), or `null` if [color] is malformed. */
    public fun relativeLuminance(color: String): Double? {
        val rgb = parse(color = color) ?: return null
        return RED_WEIGHT * linear(rgb[0]) + GREEN_WEIGHT * linear(rgb[1]) + BLUE_WEIGHT * linear(rgb[2])
    }

    /** `(L1 + 0.05) / (L2 + 0.05)` with the lighter color first; `null` if a color is malformed. */
    public fun ratio(
        foreground: String,
        background: String,
    ): Double? {
        val a = relativeLuminance(color = foreground) ?: return null
        val b = relativeLuminance(color = background) ?: return null
        val lighter = maxOf(a, b)
        val darker = minOf(a, b)
        return (lighter + FLARE) / (darker + FLARE)
    }

    private fun linear(channel: Int): Double {
        val c = channel / CHANNEL_MAX
        return if (c <= LOW_THRESHOLD) c / LOW_DIVISOR else ((c + GAMMA_OFFSET) / GAMMA_DIVISOR).pow(GAMMA)
    }

    private fun digit(c: Char): Int =
        when (c) {
            in '0'..'9' -> c - '0'
            in 'a'..'f' -> c - 'a' + 10
            in 'A'..'F' -> c - 'A' + 10
            else -> -1
        }
}
