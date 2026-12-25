package dev.kuml.io.svg.bpmn

import dev.kuml.io.svg.SvgBuilder
import dev.kuml.io.svg.fmt2
import dev.kuml.io.svg.xmlEscapeAttr
import dev.kuml.layout.Rect
import dev.kuml.renderer.theme.core.KumlTheme

/** Baseline below the top of the label rectangle (11 px text in a 14 px box). */
private const val BASELINE_PX = 10f

/**
 * The external label of an event or gateway at its planned [box], drawn after all edges with a halo in [haloFill] so
 * that a line running behind it does not cross the text. Two text elements instead of `paint-order`, which Batik does
 * not render reliably.
 */
internal fun renderBpmnSymbolLabel(
    elementId: String,
    label: String,
    box: Rect,
    haloFill: String,
    theme: KumlTheme,
    builder: SvgBuilder,
) {
    val position =
        mapOf(
            "x" to fmt2(box.origin.x + box.size.width / 2f),
            "y" to fmt2(box.origin.y + BASELINE_PX),
            "text-anchor" to "middle",
            "font-family" to theme.typography.body.family,
            "font-size" to "11",
        )
    builder.tag(name = "g", attrs = mapOf("id" to xmlEscapeAttr("$elementId-label"), "class" to "kuml-label")) {
        tag(
            name = "text",
            attrs =
                position +
                    mapOf("fill" to haloFill, "stroke" to haloFill, "stroke-width" to "3", "stroke-linejoin" to "round"),
        ) { text(label) }
        tag(name = "text", attrs = position + ("fill" to theme.colors.foreground.toHex())) { text(label) }
    }
}
