package dev.kuml.io.svg.ui.validate

import dev.kuml.io.svg.ui.UiTheme
import dev.kuml.io.svg.ui.WcagContrast
import dev.kuml.ui.Dimension
import dev.kuml.ui.Spacing
import dev.kuml.ui.layout.UiLayoutTokens
import dev.kuml.ui.validate.UiDiagnostic
import dev.kuml.ui.validate.UiDiagnosticText
import dev.kuml.ui.validate.UiRules

private const val MILLI = 1000

/** Absorbs the representation error of a decimal like 3.05 (stored as 3.04999...). */
private const val EPSILON = 1e-9

/** A ratio cut (not rounded) to three decimals, without `String.format`; a ratio of 4.4999 must not read as 4.5. */
internal fun ratioText(value: Double): String {
    val whole = value.toLong()
    val fraction = ((value - whole) * MILLI + EPSILON).toLong().coerceIn(0, MILLI - 1L)
    return "$whole." + fraction.toString().padStart(3, '0')
}

/**
 * The theme rules UI-VOC-007 (the scales of spacing and dimension) and UI-A11Y-023 (contrast of the
 * theme colors, WCAG 2.2). Pure, never throws; the findings have no screen and no element.
 */
public object UiThemeValidator {
    /**
     * Checks [theme]. The scales are read through [spacing] and [dimension] (the layout tokens by default), so a
     * custom layout can be checked too. "Monotone" means strictly increasing: two steps with the same value could
     * not be told apart.
     */
    public fun validate(
        theme: UiTheme,
        spacing: (Spacing) -> Int = UiLayoutTokens::spacing,
        dimension: (Dimension) -> Int = UiLayoutTokens::dimension,
    ): List<UiDiagnostic> {
        val out = ArrayList<UiDiagnostic>()
        scale(
            out = out,
            what = "spacing",
            names = Spacing.entries.map { it.name },
            values = Spacing.entries.map(spacing),
            minimum = 0,
        )
        scale(
            out = out,
            what = "dimension",
            names = Dimension.entries.map { it.name },
            values = Dimension.entries.map(dimension),
            minimum = 1,
        )
        contrast(out = out, theme = theme)
        return out
    }

    private fun scale(
        out: MutableList<UiDiagnostic>,
        what: String,
        names: List<String>,
        values: List<Int>,
        minimum: Int,
    ) {
        for (i in values.indices) {
            val v = values[i]
            if (v < minimum || v > UiLayoutTokens.MAX_DP) {
                out += voc007("The $what step ${names[i]} is $v dp; it must be between $minimum and ${UiLayoutTokens.MAX_DP}.")
                return
            }
            if (i > 0 && v <= values[i - 1]) {
                out +=
                    voc007(
                        "The $what scale is not strictly increasing: ${names[i]} ($v dp) does not exceed ${names[i - 1]} (${values[i - 1]} dp).",
                    )
                return
            }
        }
    }

    private fun voc007(message: String): UiDiagnostic = UiRules.diagnostic(ruleId = "UI-VOC-007", message = message, screenId = null)

    private fun contrast(
        out: MutableList<UiDiagnostic>,
        theme: UiTheme,
    ) {
        if (theme.scrimPercent !in 0..100) {
            out += a11y023("The scrim opacity is ${theme.scrimPercent} %; it must be between 0 and 100.")
        }
        if (WcagContrast.parse(color = theme.scrimColor) == null) {
            out +=
                a11y023(
                    "The scrim color ${UiDiagnosticText.quoted(text = theme.scrimColor)} is not a #RRGGBB color and cannot be measured.",
                )
        }
        for (pair in theme.contrastPairs()) {
            val name = UiDiagnosticText.quoted(text = pair.name)
            val ratio = WcagContrast.ratio(foreground = pair.foreground, background = pair.background)
            if (ratio == null) {
                out += a11y023("The color pair $name cannot be measured: a color is not a #RRGGBB value.")
            } else if (ratio < pair.minRatio) {
                out +=
                    a11y023("The color pair $name has a contrast of ${ratioText(value = ratio)}:1, below the minimum ${pair.minRatio}:1.")
            }
        }
    }

    private fun a11y023(message: String): UiDiagnostic = UiRules.diagnostic(ruleId = "UI-A11Y-023", message = message, screenId = null)
}
