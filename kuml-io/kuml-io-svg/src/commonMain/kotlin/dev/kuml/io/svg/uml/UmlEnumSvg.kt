package dev.kuml.io.svg.uml

import dev.kuml.io.svg.SvgBuilder
import dev.kuml.io.svg.fmt2
import dev.kuml.io.svg.xmlEscapeAttr
import dev.kuml.layout.NodeLayout
import dev.kuml.layout.bridge.UmlTemplateGeometry
import dev.kuml.renderer.theme.core.KumlTheme
import dev.kuml.uml.UmlEnumeration

/**
 * Rendert eine [UmlEnumeration] — wie UmlClass, aber mit `«enumeration»`-Stereotyp-Header
 * und Literals-Liste.
 *
 * In V1.1: Wenn [UmlEnumeration.appliedStereotypes] gesetzt sind, werden diese als
 * zusätzliche `«…»`-Zeile vor dem `«enumeration»`-Keyword gerendert.
 */
internal fun renderUmlEnum(
    element: UmlEnumeration,
    layout: NodeLayout,
    theme: KumlTheme,
    builder: SvgBuilder,
) {
    val x = layout.bounds.origin.x
    val y = layout.bounds.origin.y
    val w = layout.bounds.size.width
    val h = layout.bounds.size.height

    builder.tag(
        name = "g",
        attrs = mapOf("id" to xmlEscapeAttr(element.id), "transform" to "translate(${fmt(x)},${fmt(y)})"),
    ) {
        tag(name = "rect", attrs = mapOf("width" to fmt(w), "height" to fmt(h), "class" to "kuml-enum"))

        var cy = 18f

        // UML-0040: a template enumeration gets a taller header so that the parameter box stays above the first divider.
        var templateExtra = 0f
        if (element.templateParameters.isNotEmpty()) {
            val stereoAdvance =
                if (StereotypeHelper.headerLabel(element = element, theme = theme.stereotypes) == null) {
                    0f
                } else {
                    theme.stereotypes.headerFontSize + 4f
                }
            val naturalHeader = cy + stereoAdvance + 14f + 6f
            val boxHeight = UmlTemplateGeometry.boxSize(element.templateParameters).height
            templateExtra = maxOf(0f, UmlTemplateGeometry.requiredHeaderHeight(boxHeight) - naturalHeader)
            cy += templateExtra / 2f
        }

        // Applied stereotypes header (V1.1) — prepended before «enumeration»
        val stereoAdv = StereotypeHelper.renderHeader(element = element, theme = theme, builder = this, cx = w / 2f, cy = cy)
        cy += stereoAdv

        // Fixed «enumeration» keyword always present
        tag(
            name = "text",
            attrs =
                mapOf(
                    "class" to "kuml-keyword",
                    "x" to fmt(w / 2f),
                    "y" to fmt(cy),
                    "text-anchor" to "middle",
                ),
        ) { text("«enumeration»") }
        cy += 14f

        tag(
            name = "text",
            attrs =
                mapOf(
                    "class" to abstractTitleClass(base = "kuml-title", isAbstract = element.isAbstract),
                    "x" to fmt(w / 2f),
                    "y" to fmt(cy),
                    "text-anchor" to "middle",
                ) + abstractTitleStyle(element.isAbstract),
        ) { text(element.name) }
        cy += 6f + templateExtra / 2f

        if (element.literals.isNotEmpty()) {
            tag(
                name = "line",
                attrs = mapOf("x1" to "0", "y1" to fmt(cy), "x2" to fmt(w), "y2" to fmt(cy), "class" to "kuml-divider"),
            )
            cy += 14f
        }

        for (lit in element.literals) {
            tag(
                name = "text",
                attrs = mapOf("class" to "kuml-body", "x" to "8", "y" to fmt(cy)),
            ) { text(lit.name) }
            cy += 13f
        }

        // Template parameter box (UML-0040), last so that it lies on top of the enumeration box.
        if (element.templateParameters.isNotEmpty()) drawTemplateBox(params = element.templateParameters, classWidth = w)
    }
}

private fun fmt(v: Float): String = fmt2(v)
