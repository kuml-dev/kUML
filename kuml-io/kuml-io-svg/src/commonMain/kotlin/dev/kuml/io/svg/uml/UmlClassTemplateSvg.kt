package dev.kuml.io.svg.uml

import dev.kuml.io.svg.SvgBuilder
import dev.kuml.io.svg.fmt2
import dev.kuml.layout.bridge.UmlTemplateGeometry
import dev.kuml.uml.UmlTemplateParameter
import dev.kuml.uml.displayText

/** Baseline of a text line below the top of its line slot. */
private const val TEXT_BASELINE: Float = 10f

/**
 * UML-0003: the dashed template parameter box on the top right corner of a class, in the local frame of the class.
 * The dash pattern is that of `.kuml-edge-dashed`; it is set on the element so that no style rule is added.
 */
internal fun SvgBuilder.drawTemplateBox(
    params: List<UmlTemplateParameter>,
    classWidth: Float,
) {
    val box = UmlTemplateGeometry.boxSize(params)
    val x = classWidth + UmlTemplateGeometry.TEMPLATE_OUT - box.width
    val y = -UmlTemplateGeometry.TEMPLATE_OUT
    tag(
        name = "rect",
        attrs =
            mapOf(
                "x" to fmt2(x),
                "y" to fmt2(y),
                "width" to fmt2(box.width),
                "height" to fmt2(box.height),
                "class" to "kuml-class",
                "stroke-dasharray" to "8 4",
            ),
    )
    params.forEachIndexed { index, parameter ->
        tag(
            name = "text",
            attrs =
                mapOf(
                    "class" to "kuml-body",
                    "x" to fmt2(x + UmlTemplateGeometry.TEMPLATE_PAD_X),
                    "y" to fmt2(y + UmlTemplateGeometry.TEMPLATE_PAD_Y + TEXT_BASELINE + index * UmlTemplateGeometry.LINE_H),
                ),
        ) { text(parameter.displayText()) }
    }
}
