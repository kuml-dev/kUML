package dev.kuml.ui.layout

import dev.kuml.layout.TextWrap

/** Text styles of the layout (the model only knows Body and Caption; headings come from titles). */
public enum class UiTextStyle { H1, H2, H3, Body, Label, Caption }

/**
 * Text measuring from fixed tables (monospaced advance per style); no platform font is involved,
 * so JVM, JS and Wasm agree. [textScalePercent] scales line height and advance (rounded up).
 */
public class UiTextMetrics(
    private val textScalePercent: Int = 100,
) {
    init {
        require(textScalePercent in 50..400) { "textScalePercent must be in 50..400 but was $textScalePercent" }
    }

    private fun scaled(v: Int): Int = (v * textScalePercent + 99) / 100

    /** Line height of [style]. */
    public fun lineHeight(style: UiTextStyle): Int =
        scaled(
            when (style) {
                UiTextStyle.H1 -> 36
                UiTextStyle.H2 -> 28
                UiTextStyle.H3 -> 24
                UiTextStyle.Body -> 20
                UiTextStyle.Label -> 20
                UiTextStyle.Caption -> 18
            },
        )

    /** Advance (width of one UTF-16 unit) of [style]. */
    public fun advance(style: UiTextStyle): Int =
        scaled(
            when (style) {
                UiTextStyle.H1 -> 16
                UiTextStyle.H2 -> 13
                UiTextStyle.H3 -> 11
                UiTextStyle.Body -> 8
                UiTextStyle.Label -> 8
                UiTextStyle.Caption -> 7
            },
        )

    /** Width of [line] in [style], clamped to [UiLayoutTokens.MAX_DP]. */
    public fun lineWidth(
        line: String,
        style: UiTextStyle,
    ): Int = (line.length.toLong() * advance(style)).coerceAtMost(UiLayoutTokens.MAX_DP.toLong()).toInt()

    /**
     * Wraps [text] greedily to [maxWidth]. Only ASCII whitespace separates words: characters that the
     * JS regex `\s` counts as whitespace but the JVM does not (no-break space, U+2000..U+200A and so
     * on) are shielded from [TextWrap], so every platform breaks identically.
     */
    public fun wrap(
        text: String,
        style: UiTextStyle,
        maxWidth: Int,
    ): UiTextLayout {
        val words = text.split(' ', '\t', '\n', '\r', '\u000C', '\u000B').filter { it.isNotEmpty() }
        if (words.isEmpty()) return UiTextLayout(style = style, lines = emptyList(), lineHeight = lineHeight(style))
        val shielded = words.joinToString(" ") { shield(it) }
        val wrapped =
            TextWrap.wrapToWidth(
                text = shielded,
                maxWidthPx = maxWidth.coerceAtLeast(0).toFloat(),
                charPx = advance(style).toFloat(),
            )
        var next = 0
        val lines =
            wrapped.map { line ->
                val count = line.split(' ').size
                val joined = words.subList(next, next + count).joinToString(" ")
                next += count
                joined
            }
        return UiTextLayout(style = style, lines = lines, lineHeight = lineHeight(style))
    }

    private fun shield(word: String): String {
        var needs = false
        for (c in word) if (isJsOnlySpace(c)) needs = true
        if (!needs) return word
        return buildString { for (c in word) append(if (isJsOnlySpace(c)) '\uE000' else c) }
    }

    private fun isJsOnlySpace(c: Char): Boolean =
        c.isWhitespace() ||
            when (c.code) {
                0x00A0, 0x1680, 0x2028, 0x2029, 0x202F, 0x205F, 0x3000, 0xFEFF -> true
                in 0x2000..0x200A -> true
                else -> false
            }
}
