package dev.kuml.io.svg.uml

import dev.kuml.renderer.theme.core.KumlTheme
import dev.kuml.uml.UmlOperation
import dev.kuml.uml.UmlParameter
import dev.kuml.uml.UmlProperty
import dev.kuml.uml.displayLine
import dev.kuml.uml.signatureLine

/** Formatiert eine [UmlProperty], z. B. `+ name: Type [0..1] {readOnly}` (siehe [displayLine]). */
internal fun UmlProperty.format(showVisibility: Boolean = true): String = displayLine(showVisibility = showVisibility)

/**
 * Formatiert eine [UmlOperation] als `+ name(params): ReturnType`.
 *
 * Parameter mit angewendeten Stereotypen erhalten einen Inline-Präfix
 * `«Stereo» name: Type`, sofern [theme] `showFeatureStereotypes = true` setzt.
 * Mehrere Stereotypen werden mit dem Theme-`joinSeparator` separiert.
 */
internal fun UmlOperation.format(
    theme: KumlTheme,
    showVisibility: Boolean = true,
): String = displayLine(showVisibility = showVisibility) { it.formatParameter(theme) }

/**
 * Formatiert einen einzelnen [UmlParameter] einer Signatur als `name: Type` (bei `out`/`inout` mit Richtung davor),
 * optional mit Stereotyp-Präfix `«Stereo» out name: Type`.
 *
 * Stereotyp-Präfix wird nur dann eingebaut, wenn:
 *  - der Parameter mindestens eine angewendete Stereotyp-Anwendung hat
 *  - das [theme] `stereotypes.showFeatureStereotypes = true` setzt
 */
internal fun UmlParameter.formatParameter(theme: KumlTheme): String {
    val base = signatureLine()
    if (!theme.stereotypes.showFeatureStereotypes) return base
    if (appliedStereotypes.isEmpty()) return base
    val joined =
        appliedStereotypes.joinToString(theme.stereotypes.joinSeparator) {
            it.stereotypeName
        }
    return "«$joined» $base"
}

/**
 * Wraps already-escaped feature text in an underlined `<tspan>` when the feature is
 * static (UML 2.5: class-scope features are underlined). The `kuml-static-underline`
 * class makes the element findable by invariant tests. Using `text-decoration` on a
 * tspan keeps the underline exactly as wide as the glyphs in every SVG consumer.
 */
internal fun staticUnderline(
    escapedContent: String,
    isStatic: Boolean,
): String =
    if (isStatic) {
        "<tspan class=\"kuml-static-underline\" text-decoration=\"underline\">$escapedContent</tspan>"
    } else {
        escapedContent
    }

/** CSS class of a classifier name; an abstract classifier is set in italics (UML-0043). */
internal fun abstractTitleClass(
    base: String,
    isAbstract: Boolean,
): String = if (isAbstract) "$base kuml-title-abstract" else base

/** Extra SVG attributes of a classifier name text: italics for an abstract classifier. */
internal fun abstractTitleStyle(isAbstract: Boolean): Map<String, String> = if (isAbstract) mapOf("font-style" to "italic") else emptyMap()
