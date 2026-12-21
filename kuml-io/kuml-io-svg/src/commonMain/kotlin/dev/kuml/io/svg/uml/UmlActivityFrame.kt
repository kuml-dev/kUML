package dev.kuml.io.svg.uml

import dev.kuml.core.model.KumlElement
import dev.kuml.core.model.layout.LayoutSpec
import dev.kuml.io.svg.DIAGRAM_FRAME_INSET_PX
import dev.kuml.io.svg.SvgBuilder
import dev.kuml.io.svg.fmt2
import dev.kuml.layout.LayoutDirection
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
        layoutSpec: LayoutSpec? = null,
        expansionSnapFlow: LayoutDirection? = null,
    ): UmlActivityFrameGeometry.FitGrouped? =
        UmlActivityFrameGeometry.fitAuto(
            layout = layout,
            elements = elements,
            padding = padding,
            frameInsetPx = DIAGRAM_FRAME_INSET_PX,
            layoutSpec = layoutSpec,
            expansionSnapFlow = expansionSnapFlow,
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
        // Wave D4: the variables line (kUML presentation extension), below the parameter line if there is one.
        plan.variablesLine?.let { line ->
            val dy = if (plan.extraLine == null) 34f else UmlActivityFrameGeometry.VARIABLES_DY_AFTER_EXTRA
            tag(
                name = "text",
                attrs =
                    mapOf(
                        "class" to "kuml-small kuml-activity-frame-variables",
                        "x" to fmt2(f.origin.x + padding + 8f),
                        "y" to fmt2(f.origin.y + padding + dy),
                    ),
            ) { text(line) }
        }
    }
}

/**
 * Draws the swimlanes of the activity partitions (UML-0091), below the nodes: per lane a 1 px outline and a neutral
 * header band (the classes of the SysML 2 lanes). The names follow in [renderUmlActivityLaneHeaders], after the edges.
 * A dimension with sub-partitions has no outline, only its header band (UML-0090). The header band of a row lies at its
 * left side (UML-0092).
 * Writes nothing for a plan without lanes, so a diagram without partitions stays byte-identical.
 */
internal fun renderUmlActivityLanes(
    builder: SvgBuilder,
    plan: UmlActivityFrameGeometry.Plan,
    padding: Float,
) {
    for (lane in plan.lanes) {
        val r = lane.rect
        val row = lane.orientation == UmlActivityFrameGeometry.LaneOrientation.ROW
        builder.tag(name = "g", attrs = mapOf("id" to "umlActivityPartition:${lane.id}")) {
            if (!(lane.isDimension && lane.hasSubPartitions)) {
                tag(
                    name = "rect",
                    attrs =
                        mapOf(
                            "x" to fmt2(r.origin.x + padding),
                            "y" to fmt2(r.origin.y + padding),
                            "width" to fmt2(r.size.width),
                            "height" to fmt2(r.size.height),
                            "class" to "kuml-lane",
                        ),
                )
            }
            tag(
                name = "rect",
                attrs =
                    mapOf(
                        "x" to fmt2(r.origin.x + padding),
                        "y" to fmt2(r.origin.y + padding),
                        "width" to fmt2(if (row) lane.headerHeight else r.size.width),
                        "height" to fmt2(if (row) r.size.height else lane.headerHeight),
                        "class" to "kuml-lane-header-band",
                    ),
            )
        }
    }
}

/**
 * Draws the lane names (UML-0091) after every edge: wrapped to the lane width, never shortened, centred, 13 px semi-bold.
 * The text goes through [SvgBuilder.text], which escapes it; no escaping before.
 * UML-0090: an external partition has `«external»` above its name, the name of a dimension is italic.
 * UML-0092: the name of a row is turned by 90 degrees (read from bottom to top) and wrapped to the row height.
 */
internal fun renderUmlActivityLaneHeaders(
    builder: SvgBuilder,
    plan: UmlActivityFrameGeometry.Plan,
    padding: Float,
) {
    for (lane in plan.lanes) {
        val r = lane.rect
        val row = lane.orientation == UmlActivityFrameGeometry.LaneOrientation.ROW
        // The length of the header the title runs along.
        val along = if (row) r.size.height else r.size.width
        val lines = UmlActivityFrameGeometry.laneTitleLines(title = lane.title, laneWidthPx = along)
        val transform =
            if (row) {
                "translate(${fmt2(r.origin.x + padding)},${fmt2(r.origin.y + padding + r.size.height)}) rotate(-90)"
            } else {
                "translate(${fmt2(r.origin.x + padding)},${fmt2(r.origin.y + padding)})"
            }
        builder.tag(
            name = "g",
            attrs =
                mapOf(
                    "id" to "umlActivityPartitionHeader:${lane.id}",
                    "transform" to transform,
                    "class" to "kuml-lane-header",
                ),
        ) {
            tag(
                name = "text",
                attrs =
                    mapOf(
                        "class" to "kuml-title",
                        "text-anchor" to "middle",
                        "style" to "font-size:13px;font-weight:600;font-style:${if (lane.isDimension) "italic" else "normal"}",
                    ),
            ) {
                if (lane.isExternal) {
                    tag(
                        name = "tspan",
                        attrs =
                            mapOf(
                                "class" to "kuml-keyword",
                                "style" to "font-size:12px;font-weight:400",
                                "x" to fmt2(along / 2f),
                                "y" to fmt2(18f),
                            ),
                    ) { text("«external»") }
                }
                val firstLine = if (lane.isExternal) 34f else 18f
                lines.forEachIndexed { i, line ->
                    tag(
                        name = "tspan",
                        attrs = mapOf("x" to fmt2(along / 2f), "y" to fmt2(firstLine + i * 16f)),
                    ) { text(line) }
                }
            }
        }
    }
}
