package dev.kuml.io.svg.uml

import dev.kuml.core.model.KumlElement
import dev.kuml.io.svg.DIAGRAM_FRAME_INSET_PX
import dev.kuml.io.svg.SvgBuilder
import dev.kuml.io.svg.fmt2
import dev.kuml.layout.LayoutResult
import dev.kuml.layout.bridge.uml.UmlActivityFrameGeometry

/** SVG-side delegate of [UmlActivityFrameGeometry]: binds the SVG inset and the SVG pin layout (UML-0076). */
internal object UmlActivityFrame {
    const val SIDE_MARGIN: Float = UmlActivityFrameGeometry.SIDE_MARGIN
    const val HEADER_ONE_LINE: Float = UmlActivityFrameGeometry.HEADER_ONE_LINE
    const val HEADER_TWO_LINES: Float = UmlActivityFrameGeometry.HEADER_TWO_LINES
    const val BOTTOM_MARGIN: Float = UmlActivityFrameGeometry.BOTTOM_MARGIN
    const val MIN_NODE_PITCH: Float = UmlActivityFrameGeometry.MIN_NODE_PITCH
    const val MIN_FRAME_WIDTH: Float = UmlActivityFrameGeometry.MIN_FRAME_WIDTH
    const val MAX_EXTRA_HEADER_CHARS: Int = UmlActivityFrameGeometry.MAX_EXTRA_HEADER_CHARS

    fun fit(
        layout: LayoutResult,
        elements: List<KumlElement>,
        padding: Float,
    ): UmlActivityFrameGeometry.Fit? =
        UmlActivityFrameGeometry.fit(
            layout = layout,
            elements = elements,
            padding = padding,
            frameInsetPx = DIAGRAM_FRAME_INSET_PX,
            pinCentreY = { node, bounds, pinId, expected ->
                UmlActivityPinBinding
                    .attachment(node = node, bounds = bounds, pinId = pinId, expected = expected)
                    ?.let { it.rect.origin.y + it.rect.size.height / 2f }
            },
        )

    /** [fit] for any diagram, several and nested frames included (UML-0077). */
    fun fitAuto(
        layout: LayoutResult,
        elements: List<KumlElement>,
        padding: Float,
    ): UmlActivityFrameGeometry.FitGrouped? =
        UmlActivityFrameGeometry.fitAuto(
            layout = layout,
            elements = elements,
            padding = padding,
            frameInsetPx = DIAGRAM_FRAME_INSET_PX,
            pinCentreY = { node, bounds, pinId, expected ->
                UmlActivityPinBinding
                    .attachment(node = node, bounds = bounds, pinId = pinId, expected = expected)
                    ?.let { it.rect.origin.y + it.rect.size.height / 2f }
            },
        )
}

/**
 * Draws the activity frame: a rounded rectangle without fill, the name at the top left and, if there are parameters
 * without a node, a second line `name : Type, ...`. [padding] is the render padding added to layout coordinates.
 */
internal fun renderUmlActivityFrame(
    builder: SvgBuilder,
    plan: UmlActivityFrameGeometry.Plan,
    padding: Float,
) {
    val f = plan.frame
    builder.tag(name = "g", attrs = mapOf("class" to "kuml-activity-frame")) {
        tag(
            name = "rect",
            attrs =
                mapOf(
                    "x" to fmt2(f.origin.x + padding),
                    "y" to fmt2(f.origin.y + padding),
                    "width" to fmt2(f.size.width),
                    "height" to fmt2(f.size.height),
                    "rx" to "12",
                    "ry" to "12",
                    "class" to "kuml-ibd-frame kuml-activity-frame-box",
                ),
        )
        tag(
            name = "text",
            attrs =
                mapOf(
                    "class" to "kuml-title kuml-activity-frame-title",
                    "x" to fmt2(f.origin.x + padding + 8f),
                    "y" to fmt2(f.origin.y + padding + 18f),
                ),
        ) { text(plan.activity.name) }
        plan.extraLine?.let { line ->
            tag(
                name = "text",
                attrs =
                    mapOf(
                        "class" to "kuml-small kuml-activity-frame-params",
                        "x" to fmt2(f.origin.x + padding + 8f),
                        "y" to fmt2(f.origin.y + padding + 34f),
                    ),
            ) { text(line) }
        }
    }
}
