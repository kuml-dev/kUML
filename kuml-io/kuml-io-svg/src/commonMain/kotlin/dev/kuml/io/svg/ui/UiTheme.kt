package dev.kuml.io.svg.ui

import dev.kuml.ui.layout.UiTextStyle

/** Typography of one text style: font size in px, CSS weight. Line height and advance come from the layout. */
public data class UiTypeSpec(
    val style: UiTextStyle,
    val fontSize: Int,
    val weight: Int,
)

/**
 * How the renderer marks a state that carries information (error, success): with a text prefix and an icon next to
 * the color ([TextAndIcon]), or by color alone ([ColorOnly], which fails WCAG 1.4.1 and is reported by UI-A11Y-011).
 */
public enum class UiStatusMarker { TextAndIcon, ColorOnly }

/** A foreground/background pair of a theme with the minimum contrast ratio WCAG 2.2 demands for it. */
public data class UiContrastPair(
    val name: String,
    val foreground: String,
    val background: String,
    val minRatio: Double,
)

/**
 * Colors, typography, stroke widths and radii of the UI renderer. Colors are `#RRGGBB` strings; the pairs
 * that must reach a contrast ratio are listed by [contrastPairs], so a test (and any custom theme) can measure them.
 */
public data class UiTheme(
    val name: String,
    val textDefault: String,
    val textMuted: String,
    val textDisabled: String,
    val textInverse: String,
    val surfaceDefault: String,
    val surfaceSubtle: String,
    val surfaceSunken: String,
    val surfaceInverse: String,
    val borderDefault: String,
    val borderStrong: String,
    val borderFocus: String,
    /** Decorative only (dividers); not part of [contrastPairs]. */
    val divider: String,
    val scrimColor: String,
    /** Opacity of the scrim in percent. */
    val scrimPercent: Int,
    val fontFamily: String,
    val typography: List<UiTypeSpec>,
    val strokeThin: Int,
    val strokeThick: Int,
    val radiusControl: Int,
    val radiusChip: Int,
    val radiusDialog: Int,
    /**
     * Declares how this theme marks states. It feeds the validator rule UI-A11Y-011 only: the wireframe
     * renderer always draws the icon and the text, whatever this value is.
     */
    val statusMarker: UiStatusMarker = UiStatusMarker.TextAndIcon,
) {
    /** The type spec of [style]; falls back to the body spec for an incomplete custom theme. */
    public fun type(style: UiTextStyle): UiTypeSpec =
        typography.firstOrNull { it.style == style }
            ?: typography.firstOrNull { it.style == UiTextStyle.Body }
            ?: UiTypeSpec(style = style, fontSize = 14, weight = 400)

    /** The scrim laid over [base], as `#RRGGBB` (integer arithmetic, so every platform agrees). */
    public fun scrimOver(base: String): String {
        val under = parseHex(base)
        val over = parseHex(scrimColor)
        val p = scrimPercent.coerceIn(0, 100)
        val mixed = IntArray(3) { (over[it] * p + under[it] * (100 - p) + 50) / 100 }
        return toHex(mixed)
    }

    /**
     * All pairs that need a contrast ratio, with their minimum (text 4.5, UI components 3.0). The list holds
     * every text/surface and line/surface pair the frame renderer draws, disabled text included (4.5, a
     * deliberate choice of wave 1b-2: disabled controls stay legible). Disabled text on `surfaceSunken` is not
     * listed because the renderer never draws it there.
     */
    public fun contrastPairs(): List<UiContrastPair> =
        listOf(
            UiContrastPair(
                name = "text.default on surface.default",
                foreground = textDefault,
                background = surfaceDefault,
                minRatio = TEXT_MIN,
            ),
            UiContrastPair(
                name = "text.default on surface.subtle",
                foreground = textDefault,
                background = surfaceSubtle,
                minRatio = TEXT_MIN,
            ),
            UiContrastPair(
                name = "text.default on surface.sunken",
                foreground = textDefault,
                background = surfaceSunken,
                minRatio = TEXT_MIN,
            ),
            UiContrastPair(
                name = "text.muted on surface.default",
                foreground = textMuted,
                background = surfaceDefault,
                minRatio = TEXT_MIN,
            ),
            UiContrastPair(name = "text.muted on surface.subtle", foreground = textMuted, background = surfaceSubtle, minRatio = TEXT_MIN),
            UiContrastPair(name = "text.muted on surface.sunken", foreground = textMuted, background = surfaceSunken, minRatio = TEXT_MIN),
            UiContrastPair(
                name = "text.disabled on surface.default",
                foreground = textDisabled,
                background = surfaceDefault,
                minRatio = TEXT_MIN,
            ),
            UiContrastPair(
                name = "text.disabled on surface.subtle",
                foreground = textDisabled,
                background = surfaceSubtle,
                minRatio = TEXT_MIN,
            ),
            UiContrastPair(
                name = "text.inverse on surface.inverse",
                foreground = textInverse,
                background = surfaceInverse,
                minRatio = TEXT_MIN,
            ),
            UiContrastPair(
                name = "border.default on surface.default",
                foreground = borderDefault,
                background = surfaceDefault,
                minRatio = UI_MIN,
            ),
            UiContrastPair(
                name = "border.default on surface.subtle",
                foreground = borderDefault,
                background = surfaceSubtle,
                minRatio = UI_MIN,
            ),
            UiContrastPair(
                name = "border.default on surface.sunken",
                foreground = borderDefault,
                background = surfaceSunken,
                minRatio = UI_MIN,
            ),
            UiContrastPair(
                name = "border.strong on surface.default",
                foreground = borderStrong,
                background = surfaceDefault,
                minRatio = UI_MIN,
            ),
            UiContrastPair(
                name = "border.strong on surface.subtle",
                foreground = borderStrong,
                background = surfaceSubtle,
                minRatio = UI_MIN,
            ),
            UiContrastPair(
                name = "border.strong on surface.sunken",
                foreground = borderStrong,
                background = surfaceSunken,
                minRatio = UI_MIN,
            ),
            UiContrastPair(
                name = "border.focus on surface.default",
                foreground = borderFocus,
                background = surfaceDefault,
                minRatio = UI_MIN,
            ),
            UiContrastPair(
                name = "border.focus on surface.subtle",
                foreground = borderFocus,
                background = surfaceSubtle,
                minRatio = UI_MIN,
            ),
            UiContrastPair(
                name = "border.focus on surface.sunken",
                foreground = borderFocus,
                background = surfaceSunken,
                minRatio = UI_MIN,
            ),
            UiContrastPair(
                name = "surface.default on scrimmed surface.default",
                foreground = surfaceDefault,
                background = scrimOver(surfaceDefault),
                minRatio = UI_MIN,
            ),
        )

    public companion object {
        /** Minimum contrast ratio of text. */
        public const val TEXT_MIN: Double = 4.5

        /** Minimum contrast ratio of UI components and graphics. */
        public const val UI_MIN: Double = 3.0

        /** Black-and-white wireframe theme (ADR-0019 1b-2). */
        public val Wireframe: UiTheme =
            UiTheme(
                name = "wireframe",
                textDefault = "#1A1A1A",
                textMuted = "#595959",
                textDisabled = "#6B6B6B",
                textInverse = "#FFFFFF",
                surfaceDefault = "#FFFFFF",
                surfaceSubtle = "#F2F2F2",
                surfaceSunken = "#EBEBEB",
                surfaceInverse = "#1A1A1A",
                borderDefault = "#6B6B6B",
                borderStrong = "#1A1A1A",
                borderFocus = "#000000",
                divider = "#D9D9D9",
                scrimColor = "#000000",
                scrimPercent = 50,
                fontFamily = "system-ui, -apple-system, 'Segoe UI', Roboto, Arial, sans-serif",
                typography =
                    listOf(
                        UiTypeSpec(style = UiTextStyle.H1, fontSize = 28, weight = 700),
                        UiTypeSpec(style = UiTextStyle.H2, fontSize = 22, weight = 700),
                        UiTypeSpec(style = UiTextStyle.H3, fontSize = 18, weight = 700),
                        UiTypeSpec(style = UiTextStyle.Body, fontSize = 14, weight = 400),
                        UiTypeSpec(style = UiTextStyle.Label, fontSize = 13, weight = 600),
                        UiTypeSpec(style = UiTextStyle.Caption, fontSize = 12, weight = 400),
                    ),
                strokeThin = 1,
                strokeThick = 2,
                radiusControl = 4,
                radiusChip = 16,
                radiusDialog = 8,
            )
    }
}

private const val HEX_DIGITS: String = "0123456789ABCDEF"

/** Parses `#RRGGBB` into three ints; anything malformed becomes black. */
internal fun parseHex(color: String): IntArray {
    val out = IntArray(3)
    if (color.length != 7 || color[0] != '#') return out
    for (i in 0 until 3) {
        val hi = HEX_DIGITS.indexOf(color[1 + 2 * i].uppercaseChar())
        val lo = HEX_DIGITS.indexOf(color[2 + 2 * i].uppercaseChar())
        if (hi < 0 || lo < 0) return IntArray(3)
        out[i] = hi * 16 + lo
    }
    return out
}

private fun toHex(rgb: IntArray): String =
    buildString {
        append('#')
        for (c in rgb) {
            val v = c.coerceIn(0, 255)
            append(HEX_DIGITS[v / 16]).append(HEX_DIGITS[v % 16])
        }
    }
