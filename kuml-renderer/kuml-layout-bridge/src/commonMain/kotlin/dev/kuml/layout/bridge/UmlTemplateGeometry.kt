package dev.kuml.layout.bridge

import dev.kuml.layout.Size
import dev.kuml.uml.UmlTemplateParameter
import dev.kuml.uml.displayText

/**
 * Geometry of the dashed template parameter box of a class (UML-0003), shared by the size provider and the SVG and
 * LaTeX renderers. The box sits on the top right corner and reaches [TEMPLATE_OUT] past the top and right edges.
 */
public object UmlTemplateGeometry {
    public const val TEMPLATE_OUT: Float = 10f
    public const val TEMPLATE_PAD_X: Float = 6f
    public const val TEMPLATE_PAD_Y: Float = 3f

    /** Space kept between the class title and the parameter box. */
    public const val TEMPLATE_TITLE_GAP: Float = 6f
    public const val TEMPLATE_MIN_W: Float = 24f
    public const val LINE_H: Float = 13f

    /** Same estimate as [UmlContentSizeProvider.BODY_CHAR_PX]. */
    public const val CHAR_PX: Float = UmlContentSizeProvider.BODY_CHAR_PX

    /** Height of a class header without a stereotype line: name baseline 18 plus 6. */
    public const val NATURAL_HEADER_H: Float = 24f

    /** Clearance between the lower edge of the box and the first divider. */
    private const val BOX_DIVIDER_GAP: Float = 4f

    /** Size of the parameter box for [params]. */
    public fun boxSize(params: List<UmlTemplateParameter>): Size {
        val textWidth = ((params.maxOfOrNull { it.displayText().length } ?: 0) * CHAR_PX).toInt()
        return Size(
            width = maxOf(TEMPLATE_MIN_W, textWidth + 2 * TEMPLATE_PAD_X),
            height = params.size * LINE_H + 2 * TEMPLATE_PAD_Y,
        )
    }

    /** Smallest class header height that keeps a box of height [boxH] above the first divider. */
    public fun requiredHeaderHeight(boxH: Float): Float = boxH - TEMPLATE_OUT + BOX_DIVIDER_GAP
}
