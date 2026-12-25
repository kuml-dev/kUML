package dev.kuml.io.svg

import dev.kuml.io.svg.ui.WcagContrast
import dev.kuml.renderer.theme.core.KumlTheme
import dev.kuml.renderer.theme.core.ThemeRegistry
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.collections.shouldContainAll
import io.kotest.matchers.shouldBe

/** WCAG 1.4.3 (4.5:1, not rounded) for the text colours of every built-in theme. */
private const val MIN_RATIO = 4.5

/** Blueprint step cards are hard-coded white and carry muted text. */
private const val BLUEPRINT_CARD = "#FFFFFF"

private val externalTextClasses = listOf("kuml-on-external", "kuml-on-external-small", "kuml-on-external-tag")
private val externalFillClasses = listOf("kuml-system-external", "kuml-person-external")

private val canvasTextClasses =
    listOf(
        "kuml-small",
        "kuml-edge-label",
        "kuml-stereotype",
        "kuml-tagged-value",
        "kuml-object-type",
        "kuml-erm-view-query",
        "kuml-erm-marker",
        "kuml-erm-default",
        "kuml-erm-index",
        "kuml-erm-idef1x-card",
        "kuml-title",
        "kuml-body",
        "kuml-keyword",
        "kuml-port-label",
    )

private val ruleRegex = Regex("""\.([A-Za-z0-9_-]+)\s*\{([^}]*)}""")
private val fillRegex = Regex("""(?:^|;)\s*fill:\s*(#[0-9A-Fa-f]{6})""")

private fun cssFills(theme: KumlTheme): Map<String, String> {
    val builder = SvgBuilder(pretty = false)
    SvgDocument.buildDefs(b = builder, theme = theme)
    return ruleRegex
        .findAll(builder.toString())
        .mapNotNull { m -> fillRegex.find(m.groupValues[2])?.let { m.groupValues[1] to it.groupValues[1] } }
        .toMap()
}

class ThemeContrastTest :
    FunSpec({
        ThemeRegistry.loadFromClasspath()

        test("all built-in themes are registered") {
            ThemeRegistry.names() shouldContainAll listOf("plain", "kuml", "elegant", "playful")
        }

        test("foreground and muted reach 4.5:1 on canvas, node fill and white card") {
            val violations = mutableListOf<String>()
            for (name in ThemeRegistry.names()) {
                val colors = ThemeRegistry.get(name)!!.colors
                val texts = listOf("foreground" to colors.foreground, "muted" to colors.muted)
                val surfaces =
                    listOf(
                        "background" to colors.background.toHex(),
                        "nodeFill" to colors.effectiveNodeFill.toHex(),
                        "blueprintCard" to BLUEPRINT_CARD,
                    )
                for ((textName, text) in texts) {
                    for ((surfaceName, surface) in surfaces) {
                        val ratio = WcagContrast.ratio(foreground = text.toHex(), background = surface)
                        if (ratio == null || ratio < MIN_RATIO) {
                            violations += "$name: $textName ${text.toHex()} on $surfaceName $surface = $ratio"
                        }
                    }
                }
            }
            violations shouldBe emptyList()
        }

        test("text colours of the emitted CSS reach 4.5:1") {
            val violations = mutableListOf<String>()
            for (name in ThemeRegistry.names()) {
                val theme = ThemeRegistry.get(name)!!
                val fills = cssFills(theme = theme)

                fun check(
                    textClass: String,
                    surfaceName: String,
                    surface: String?,
                ) {
                    val text = fills[textClass]
                    val ratio =
                        if (text == null || surface == null) {
                            null
                        } else {
                            WcagContrast.ratio(foreground = text, background = surface)
                        }
                    if (ratio == null || ratio < MIN_RATIO) {
                        violations += "$name: .$textClass $text on $surfaceName $surface = $ratio"
                    }
                }
                for (textClass in externalTextClasses) {
                    for (fillClass in externalFillClasses) {
                        check(textClass = textClass, surfaceName = fillClass, surface = fills[fillClass])
                    }
                }
                for (textClass in canvasTextClasses) {
                    check(textClass = textClass, surfaceName = "background", surface = theme.colors.background.toHex())
                    check(textClass = textClass, surfaceName = "nodeFill", surface = theme.colors.effectiveNodeFill.toHex())
                }
            }
            violations shouldBe emptyList()
        }
    })
