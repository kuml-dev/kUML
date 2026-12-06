package dev.kuml.io.svg.uml

import dev.kuml.io.svg.SvgBuilder
import dev.kuml.io.svg.fmt2
import dev.kuml.io.svg.xmlEscapeAttr
import dev.kuml.layout.NodeLayout
import dev.kuml.renderer.theme.core.KumlTheme
import dev.kuml.uml.UmlInstanceSpecification
import dev.kuml.uml.UmlInstanceValueFormat

/**
 * Renders an [UmlInstanceSpecification] as a rectangle:
 *  - Header: `name : ClassifierName`, underlined per UML 2.x convention.
 *  - Instance value (optional): centred below the header, without a divider.
 *  - Slot compartment: one `feature = value` line per slot.
 *
 * Anonymous instances (empty [UmlInstanceSpecification.name]) render with a
 * leading colon: `: ClassifierName`.
 */
internal fun renderUmlInstance(
    element: UmlInstanceSpecification,
    layout: NodeLayout,
    theme: KumlTheme,
    builder: SvgBuilder,
    instancesById: Map<String, UmlInstanceSpecification> = emptyMap(),
    showSlotTypes: Boolean = true,
) {
    val x = layout.bounds.origin.x
    val y = layout.bounds.origin.y
    val w = layout.bounds.size.width
    val h = layout.bounds.size.height
    val bo = theme.borders

    builder.tag(
        name = "g",
        attrs = mapOf("id" to xmlEscapeAttr(element.id), "transform" to "translate(${fmt(x)},${fmt(y)})"),
    ) {
        tag(name = "rect", attrs = mapOf("width" to fmt(w), "height" to fmt(h), "class" to "kuml-instance"))

        // Underlined header: `name : Classifier` (or `: Classifier` if anonymous).
        val header =
            if (element.name.isEmpty()) {
                ": ${element.classifierName}"
            } else {
                "${element.name} : ${element.classifierName}"
            }

        tag(
            name = "text",
            attrs =
                mapOf(
                    "class" to "kuml-title",
                    "x" to fmt(w / 2f),
                    "y" to "18",
                    "text-anchor" to "middle",
                    "text-decoration" to "underline",
                ),
        ) { text(header) }

        val specification = element.specification
        if (specification != null) {
            tag(
                name = "text",
                attrs = mapOf("class" to "kuml-body", "x" to fmt(w / 2f), "y" to "38", "text-anchor" to "middle"),
            ) { text(UmlInstanceValueFormat.valueText(value = specification, instancesById = instancesById)) }
        }

        if (element.slots.isNotEmpty()) {
            var cy = if (specification != null) 46f else 24f
            tag(
                name = "line",
                attrs =
                    mapOf(
                        "x1" to "0",
                        "y1" to fmt(cy),
                        "x2" to fmt(w),
                        "y2" to fmt(cy),
                        "class" to "kuml-divider",
                    ),
            )
            cy += 14f
            for (slot in element.slots) {
                tag(
                    name = "text",
                    attrs = mapOf("class" to "kuml-body", "x" to fmt(bo.thinPx + 4f), "y" to fmt(cy)),
                ) {
                    text(UmlInstanceValueFormat.slotText(slot = slot, instancesById = instancesById, showType = showSlotTypes))
                }
                cy += 13f
            }
        }
    }
}

private fun fmt(v: Float): String = fmt2(v)
