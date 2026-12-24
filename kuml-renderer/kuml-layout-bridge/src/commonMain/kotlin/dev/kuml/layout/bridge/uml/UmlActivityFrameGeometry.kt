package dev.kuml.layout.bridge.uml

import dev.kuml.core.model.KumlElement
import dev.kuml.core.model.layout.LayoutCodes
import dev.kuml.core.model.layout.LayoutFlow
import dev.kuml.core.model.layout.LayoutSpec
import dev.kuml.layout.EdgeId
import dev.kuml.layout.EdgeRoute
import dev.kuml.layout.GroupId
import dev.kuml.layout.GroupLayout
import dev.kuml.layout.Insets
import dev.kuml.layout.LayoutDirection
import dev.kuml.layout.LayoutResult
import dev.kuml.layout.LayoutWarning
import dev.kuml.layout.NodeId
import dev.kuml.layout.NodeLayout
import dev.kuml.layout.Point
import dev.kuml.layout.Rect
import dev.kuml.layout.Size
import dev.kuml.layout.bridge.UmlActClusterLayout
import dev.kuml.layout.bridge.UmlActLaneLayout
import dev.kuml.uml.ActivityFrames
import dev.kuml.uml.UmlActivity
import dev.kuml.uml.UmlActivityEdge
import dev.kuml.uml.UmlActivityNode
import dev.kuml.uml.UmlActivityNodeKind
import dev.kuml.uml.UmlParameter
import dev.kuml.uml.UmlParameterNodeRole
import dev.kuml.uml.UmlPinDirection
import dev.kuml.uml.displayLabel
import dev.kuml.uml.effectiveParameterRole
import kotlin.math.abs

/**
 * The activity frame with its parameter nodes (UML-0076). The layout engine sees parameter nodes as ordinary nodes and
 * knows no frame; this step runs after the layout and before the shapes and pins are bound:
 *
 * - the frame is the bounding box of all other nodes plus a margin and a header for the name; the margin on a side is
 *   at least [SIDE_MARGIN] and reaches past half the widest parameter node of that side, so the nodes (centred on the
 *   edge) do not cover the content,
 * - every parameter node moves onto the frame edge (input role left, output role right; `IN`/`INOUT` single nodes are input, UML-0078), to the height of the
 *   first node or pin it is connected to (the height the engine gave it if it has no edge), pushed apart to at least
 *   [MIN_NODE_PITCH],
 * - the edges of parameter nodes are routed again (three orthogonal segments), because the move invalidates them,
 * - the canvas is fitted to the frame, the nodes and the other content (top and bottom tight, left and right never
 *   smaller), so the empty ranks the engine reserved for the parameter nodes do not remain.
 *
 * All coordinates here are layout coordinates (without the render padding). At most [UmlActivity.MAX_PARAMETERS]
 * parameter nodes are placed; further ones stay where the engine put them.
 */
public object UmlActivityFrameGeometry {
    public const val SIDE_MARGIN: Float = 48f
    public const val HEADER_ONE_LINE: Float = 36f
    public const val HEADER_TWO_LINES: Float = 52f

    /** Header with the parameter line and the variables line (wave D4, kUML presentation extension). */
    public const val HEADER_THREE_LINES: Float = 68f
    public const val BOTTOM_MARGIN: Float = 24f
    public const val MIN_NODE_PITCH: Float = 36f
    public const val MIN_FRAME_WIDTH: Float = 160f

    /** Distance between the hulls of activity frames that stand side by side with swimlanes (UML-0092), like [SIDE_MARGIN]. */
    public const val FRAME_GAP: Float = 48f
    public const val MAX_EXTRA_HEADER_CHARS: Int = 120
    private const val EDGE_CLEAR_LEFT = 10f
    private const val EDGE_CLEAR_TOP = 22f
    private const val EDGE_CLEAR_OTHER = 10f
    private const val NODE_EDGE_PAD = 14f
    private const val REGION_LABEL_TOP = 3f
    private const val REGION_LABEL_LINE_H = 13f
    private const val NODE_CLEARANCE = 24f
    private const val TITLE_CHAR_PX = 7.6f
    private const val SMALL_CHAR_PX = 6.2f
    private const val CORNER_RADIUS = 4f

    /** Frame drawing constants shared by the SVG and LaTeX renderers. */
    public const val FRAME_CORNER_RADIUS: Float = 12f

    // Interruptible regions and structured nodes (UML-0093). One set of numbers for all renderers.
    public const val REGION_RADIUS: Float = 10f
    public const val REGION_PAD: Float = 12f
    public const val REGION_HEAD: Float = 18f
    public const val REGION_STROKE: Float = 1.25f
    public const val REGION_DASH: String = "6 4"
    public const val STRUCT_RADIUS: Float = 6f
    public const val STRUCT_STROKE: Float = 1.5f
    public const val STRUCT_HEAD: Float = 36f
    public const val STRUCT_PAD: Float = 16f

    /** Free space between the header band and the first child (UML-0094), so an arrow head ends below the band. */
    public const val STRUCT_BODY_GAP: Float = 12f

    /** Top padding of a structured node: the band plus the gap. */
    public const val STRUCT_TOP_PAD: Float = STRUCT_HEAD + STRUCT_BODY_GAP

    /** Upper limit of the width a header text may demand when an edge enters from outside. */
    public const val STRUCT_SIDE_MAX_W: Float = 480f

    /** Height of the `<<structured>>` text line and of the name line (the rectangles behind them in an emergency). */
    public const val STRUCT_LABEL_LINE1_H: Float = 13f
    public const val STRUCT_LABEL_LINE2_H: Float = 15f
    public const val STRUCT_LINE_BG_PAD: Float = 1f
    public const val STRUCT_MIN_W: Float = 160f
    public const val STRUCT_MIN_H: Float = 80f
    public const val BOLT_PATH: String = "M6 0 L0 9 L4 9 L2 16 L10 6 L6 6 L8 0 Z"
    public const val BOLT_W: Float = 10f
    public const val BOLT_H: Float = 16f
    public const val MAX_STRUCT_DEPTH: Int = 4
    public const val REGION_COLOR: String = "#666666"

    /** Radius of the ordinal badge of a sequence child (wave D7); the diameter is [UmlStructuredControlGeometry.BADGE_DIAMETER]. */
    public const val CONTROL_BADGE_RADIUS: Float = UmlStructuredControlGeometry.BADGE_DIAMETER / 2f

    public const val STRUCT_COLOR: String = "#555555"
    public const val BOLT_COLOR: String = "#333333"
    public const val STRUCT_HEADER_FILL: String = "#FAFAFA"
    public const val STRUCT_LABEL: String = "\u00ABstructured\u00BB"

    // Expansion nodes (UML 2.5.1 16.12): a row of small cells on the frame line.
    public const val EXPANSION_CELL: Float = 10f
    public const val EXPANSION_CELLS: Int = 3
    public const val EXPANSION_GAP: Float = 8f
    public const val EXPANSION_ROOM: Float = 14f

    // The header text of a structured node moves sideways when an edge would cross it (UML-0094).

    /** Width of the `<<structured>>` line at 11 px. */
    public const val STRUCT_LABEL_W: Float = 72f

    /** Width of one character of the name at 13 px semi-bold. */
    public const val STRUCT_TITLE_CHAR_PX: Float = 7.6f

    /** Distance of a left or right aligned header text from the frame border. */
    public const val STRUCT_LABEL_INSET: Float = 10f

    /** Free space around the header text that an edge must keep. */
    public const val STRUCT_LABEL_CLEAR: Float = 6f

    /** Width of the header text block of a structured node named [name]; never negative, never wider than the frame is meant to carry. */
    public fun structLabelWidth(name: String): Float = maxOf(STRUCT_LABEL_W, name.length * STRUCT_TITLE_CHAR_PX)

    /** The anchor x of the header text of [band] in layout coordinates (before any renderer padding). */
    public fun structLabelX(band: StructuredBand): Float =
        when (band.labelAlign) {
            HeaderAlign.CENTER -> band.rect.origin.x + band.rect.size.width / 2f
            HeaderAlign.START -> band.rect.origin.x + STRUCT_LABEL_INSET
            HeaderAlign.END -> band.rect.origin.x + band.rect.size.width - STRUCT_LABEL_INSET
        }

    /** The box of the header text of [band] (layout coordinates), clamped into the frame; the area a knockout fills. */
    public fun structLabelRect(band: StructuredBand): Rect {
        val frameW = band.rect.size.width
        val w = structLabelWidth(band.name).coerceAtMost(maxOf(0f, frameW - 2 * STRUCT_LABEL_INSET))
        val x =
            when (band.labelAlign) {
                HeaderAlign.CENTER -> band.rect.origin.x + (frameW - w) / 2f
                HeaderAlign.START -> band.rect.origin.x + STRUCT_LABEL_INSET
                HeaderAlign.END -> band.rect.origin.x + frameW - STRUCT_LABEL_INSET - w
            }
        return Rect(
            origin = Point(x = x, y = band.rect.origin.y + 2f),
            size = Size(width = w, height = maxOf(0f, band.headerHeight - 4f)),
        )
    }

    /**
     * The width a frame needs so that the header text can step aside to one end and a centred edge into a child still
     * misses it (UML-0094): twice text, inset and clearance, plus 2 px; capped at [STRUCT_SIDE_MAX_W].
     */
    public fun structHeaderSideMinWidth(name: String): Float =
        kotlin.math
            .ceil(2f * (STRUCT_LABEL_INSET + structLabelWidth(name) + STRUCT_LABEL_CLEAR) + 2f)
            .coerceAtMost(STRUCT_SIDE_MAX_W)

    /**
     * The two narrow boxes behind the text lines (`<<structured>>`, name) of [band]; used instead of one big box when no
     * side is free. The first line is [STRUCT_LABEL_W] wide, the second as wide as the name, each plus [STRUCT_LINE_BG_PAD].
     */
    public fun structLabelLineRects(band: StructuredBand): List<Rect> {
        val frameW = band.rect.size.width
        val maxW = maxOf(0f, frameW - 2 * STRUCT_LABEL_INSET)
        val widths = listOf(STRUCT_LABEL_W.coerceAtMost(maxW), structLabelWidth(band.name).coerceAtMost(maxW))
        val tops = listOf(band.rect.origin.y + 3f, band.rect.origin.y + 3f + STRUCT_LABEL_LINE1_H)
        val heights = listOf(STRUCT_LABEL_LINE1_H, STRUCT_LABEL_LINE2_H)
        return widths.indices.map { i ->
            val w = widths[i]
            val x =
                when (band.labelAlign) {
                    HeaderAlign.CENTER -> band.rect.origin.x + (frameW - w) / 2f
                    HeaderAlign.START -> band.rect.origin.x + STRUCT_LABEL_INSET
                    HeaderAlign.END -> band.rect.origin.x + frameW - STRUCT_LABEL_INSET - w
                }
            Rect(
                origin = Point(x = x - STRUCT_LINE_BG_PAD, y = tops[i] - STRUCT_LINE_BG_PAD),
                size = Size(width = w + 2 * STRUCT_LINE_BG_PAD, height = heights[i] + 2 * STRUCT_LINE_BG_PAD),
            )
        }
    }

    /** The corner points of [BOLT_PATH] (a closed polygon of absolute `M`/`L` commands), for renderers without an SVG path. */
    public fun boltPoints(): List<Point> =
        BOLT_PATH
            .replace("M", "")
            .replace("L", "")
            .replace("Z", "")
            .trim()
            .split(' ')
            .map { it.toFloat() }
            .chunked(2)
            .map { Point(x = it[0], y = it[1]) }

    /** The anchor x of the name of [band] (left end of the text for `START`, right end for `END`). */
    public fun regionLabelX(band: RegionBand): Float =
        if (band.labelAlign == HeaderAlign.END) {
            band.rect.origin.x + band.rect.size.width - REGION_PAD
        } else {
            band.rect.origin.x + REGION_PAD
        }

    /** One narrow box per name line of [band] (layout coordinates); the area a knockout fills. */
    public fun regionLabelLineRects(band: RegionBand): List<Rect> {
        val maxW = maxOf(0f, band.rect.size.width - 2 * REGION_PAD)
        return band.labelLines.mapIndexed { i, line ->
            val w = (line.length * UmlActClusterLayout.NAME_CHAR_PX).coerceAtMost(maxW)
            val x = if (band.labelAlign == HeaderAlign.END) regionLabelX(band) - w else regionLabelX(band)
            Rect(
                origin =
                    Point(
                        x = x - STRUCT_LINE_BG_PAD,
                        y = band.rect.origin.y + REGION_LABEL_TOP + i * REGION_HEAD - STRUCT_LINE_BG_PAD,
                    ),
                size = Size(width = w + 2 * STRUCT_LINE_BG_PAD, height = REGION_LABEL_LINE_H + 2 * STRUCT_LINE_BG_PAD),
            )
        }
    }

    /** Lines of a region name wrapped to [widthPx] (at most six, never shortened); the same rule for all renderers. */
    public fun regionLabelLines(
        name: String,
        widthPx: Float,
    ): List<String> = UmlActLaneLayout.laneTitleLines(title = name, laneWidthPx = widthPx)

    public const val TITLE_DX: Float = 8f
    public const val TITLE_DY: Float = 18f
    public const val EXTRA_DX: Float = 8f
    public const val EXTRA_DY: Float = 34f

    /** Baseline offset of the variables line when the parameter line is drawn above it (wave D4). */
    public const val VARIABLES_DY_AFTER_EXTRA: Float = 50f
    private const val HEADER_ROOM = 24f
    private const val HEADER_ROOM_TWO = 38f
    private const val HEADER_ROOM_THREE = 52f

    /** What the renderer needs to draw the frame, in layout coordinates after the fit. */
    public data class Plan(
        public val activity: UmlActivity,
        public val frame: Rect,
        /** Second header line: the parameters without a node, or `null`. */
        public val extraLine: String?,
        /**
         * Swimlanes of the activity partitions (UML-0091), empty without partitions. With sub-partitions (UML-0090) the
         * bands of the partitions that have sub-partitions come first (outer before inner), then the columns.
         */
        public val lanes: List<LaneBand> = emptyList(),
        /** Interruptible regions of the activity (UML-0093), in declaration order; empty without regions. */
        public val regions: List<RegionBand> = emptyList(),
        /** Structured activity nodes drawn as frames (UML-0093), outer before inner; empty without structured nodes. */
        public val structured: List<StructuredBand> = emptyList(),
        /** Interrupting-edge marks (lightning bolts) of the regions (UML-0093); empty without interrupting edges. */
        public val interrupts: List<InterruptMark> = emptyList(),
        /**
         * Variables header line `variables: total : Integer, ...` (wave D4; a kUML presentation extension, not UML
         * notation), or `null` without variables. Drawn below [extraLine], or at its place if that is `null`.
         */
        public val variablesLine: String? = null,
    )

    /**
     * One interruptible region (UML-0093) in layout coordinates after the fit: dashed rounded [rect]; the name is shown
     * wrapped in [labelLines] (empty for an unnamed region, which then has no header room).
     */
    public data class RegionBand(
        public val id: String,
        public val name: String,
        public val rect: Rect,
        public val labelLines: List<String>,
        /** Where the name sits; `START` unless an edge crosses it there (UML-0090). */
        public val labelAlign: HeaderAlign = HeaderAlign.START,
        /** Emergency: neither end is free of edges, every name line gets a narrow filled box (UML-0090). */
        public val labelKnockout: Boolean = false,
    )

    /**
     * One structured activity node (UML-0093) drawn as a frame around its children: [rect] with a header of [headerHeight]
     * at the top that carries `<<structured>>` and the [name].
     */
    public data class StructuredBand(
        public val id: String,
        public val name: String,
        public val rect: Rect,
        public val headerHeight: Float,
        /** Where the header text sits; `CENTER` unless an edge crosses the centre (UML-0094). */
        public val labelAlign: HeaderAlign = HeaderAlign.CENTER,
        /** Emergency: no position was free of edges, the two text lines get a narrow filled box each (UML-0094). */
        public val labelKnockout: Boolean = false,
        /** The first header line: `<<structured>>`, or `<<mode>>` of an expansion region. */
        public val keyword: String = STRUCT_LABEL,
        /** Cell rows of the expansion nodes (only with an expansion snap flow, SVG). */
        public val expansion: List<ExpansionGlyph> = emptyList(),
        /** Sections, badges and pins of a conditional, loop or sequence node (wave D7); `null` for other frames. */
        public val control: ControlDetails? = null,
    ) {
        /** `true` for the frame of an expansion region. */
        public val isExpansion: Boolean get() = control == null && keyword != STRUCT_LABEL
    }

    /** A divider line between two sections of a control node frame. */
    public data class ControlLine(
        public val from: Point,
        public val to: Point,
        public val strokeWidth: Float,
    )

    /** The label of a section; [origin] is the left end of the text baseline, [title] the tooltip. */
    public data class ControlLabel(
        public val origin: Point,
        public val text: String,
        public val title: String,
    )

    /** The ordinal badge of a child of a sequence node; [center] is the circle centre. */
    public data class ControlBadge(
        public val childId: String,
        public val ordinal: Int,
        public val center: Point,
        public val title: String,
    )

    /** An input or output pin of a control node on its frame border. */
    public data class ControlPin(
        public val id: String,
        public val name: String,
        public val direction: UmlPinDirection,
        public val rect: Rect,
        public val label: String,
    )

    /** What a frame of a conditional, loop or sequence node shows besides the header (wave D7). */
    public data class ControlDetails(
        public val kind: UmlActivityNodeKind,
        public val varsLine: String,
        public val lines: List<ControlLine>,
        public val labels: List<ControlLabel>,
        public val badges: List<ControlBadge>,
        public val pins: List<ControlPin>,
    ) {
        /** These details moved by ([dx], [dy]). */
        public fun shifted(
            dx: Float,
            dy: Float,
        ): ControlDetails {
            fun Point.m() = Point(x = x + dx, y = y + dy)

            fun Rect.m() = copy(origin = origin.m())
            return copy(
                lines = lines.map { it.copy(from = it.from.m(), to = it.to.m()) },
                labels = labels.map { it.copy(origin = it.origin.m()) },
                badges = badges.map { it.copy(center = it.center.m()) },
                pins = pins.map { it.copy(rect = it.rect.m()) },
            )
        }
    }

    /** One expansion node drawn as a row of cells; [vertical] rows sit on a left or right frame side. */
    public data class ExpansionGlyph(
        public val id: String,
        public val direction: UmlPinDirection,
        public val rect: Rect,
        public val vertical: Boolean,
    )

    /** Horizontal position of the header text of a structured node (UML-0094). */
    public enum class HeaderAlign { CENTER, START, END }

    /** The point where the lightning bolt of an interrupting edge is drawn (UML-0093), in layout coordinates. */
    public data class InterruptMark(
        public val edgeId: String,
        public val center: Point,
    )

    /**
     * One swimlane (UML-0091) or band over sub-partitions (UML-0090) in layout coordinates after the fit: the whole
     * [rect] with a header band of [headerHeight] at its top. Without sub-partitions all lanes have the same header
     * height; with them it differs per band. [title] is shown wrapped, see [laneTitleLines]; the column of a super
     * partition's own nodes has an empty title.
     */
    public data class LaneBand(
        public val id: String,
        public val title: String,
        public val rect: Rect,
        public val headerHeight: Float,
        /** UML `isDimension` (UML-0090): the title is italic; with [hasSubPartitions] the outline is not drawn. */
        public val isDimension: Boolean = false,
        /** UML `isExternal` (UML-0090): `«external»` stands above the title. */
        public val isExternal: Boolean = false,
        /** `true` for a band over the columns of sub-partitions. */
        public val hasSubPartitions: Boolean = false,
        /** [LaneOrientation.ROW] for a horizontal flow (UML-0092). */
        public val orientation: LaneOrientation = LaneOrientation.COLUMN,
    )

    /** How a swimlane lies (UML-0092). */
    public enum class LaneOrientation {
        /** A column for the flow `Down` or `Up`; [LaneBand.headerHeight] is the height of the header band at the top. */
        COLUMN,

        /**
         * A row for the flow `Right` or `Left`; [LaneBand.headerHeight] is the thickness of the header strip at the left
         * side, the title runs from bottom to top and is wrapped to the row height.
         */
        ROW,
    }

    /** Lines of a lane title wrapped to [laneWidthPx] (at most six, never shortened); the same rule for all renderers. */
    public fun laneTitleLines(
        title: String,
        laneWidthPx: Float,
    ): List<String> = UmlActLaneLayout.laneTitleLines(title = title, laneWidthPx = laneWidthPx)

    public class Fit(
        public val layout: LayoutResult,
        public val plan: Plan,
    )

    /** The fit, or `null` when [elements] hold no activity (the layout is then used unchanged). */
    public fun fit(
        layout: LayoutResult,
        elements: List<KumlElement>,
        padding: Float,
        frameInsetPx: Float,
        pinCentreY: (node: UmlActivityNode?, bounds: Rect, pinId: String?, expected: UmlPinDirection) -> Float? = { _, _, _, _ -> null },
        laneRects: List<Rect> = emptyList(),
    ): Fit? {
        val activity = elements.filterIsInstance<UmlActivity>().firstOrNull() ?: return null
        val activityNodes = elements.filterIsInstance<UmlActivityNode>()
        val paramNodes =
            activityNodes
                .filter { it.kind == UmlActivityNodeKind.ACTIVITY_PARAMETER && NodeId(it.id) in layout.nodes }
                .take(UmlActivity.MAX_PARAMETERS)
        val paramIds = paramNodes.map { it.id }.toSet()
        val parametersById = activity.parameters.associateBy { it.id }

        val others =
            layout.nodes
                .filterKeys { it.value !in paramIds }
                .values
                .map { it.bounds } + laneRects
        val box =
            if (others.isEmpty()) {
                Rect(origin = Point(x = 0f, y = 0f), size = Size(width = 0f, height = 0f))
            } else {
                val l = others.minOf { it.origin.x }
                val t = others.minOf { it.origin.y }
                val r = others.maxOf { it.origin.x + it.size.width }
                val b = others.maxOf { it.origin.y + it.size.height }
                Rect(origin = Point(x = l, y = t), size = Size(width = r - l, height = b - t))
            }

        val shownIds = elements.filterIsInstance<UmlActivityNode>().mapNotNull { it.parameterId }.toSet()
        val extra =
            activity.parameters
                .take(UmlActivity.MAX_PARAMETERS)
                .filter { it.id !in shownIds }
                .joinToString(", ") { it.displayLabel() }
        val extraLine =
            extra.takeIf { it.isNotEmpty() }?.let {
                if (it.length >
                    MAX_EXTRA_HEADER_CHARS
                ) {
                    it.take(MAX_EXTRA_HEADER_CHARS - 1) + "…"
                } else {
                    it
                }
            }
        val variablesLine = variablesLineOf(activity)
        val topPad = headerTop(extraLine = extraLine, variablesLine = variablesLine)
        val headerRoom = headerRoomOf(extraLine = extraLine, variablesLine = variablesLine)

        val minWidth =
            maxOf(
                MIN_FRAME_WIDTH,
                activity.name.length * TITLE_CHAR_PX + 16f,
                (extraLine?.length ?: 0) * SMALL_CHAR_PX + 16f,
                (variablesLine?.length ?: 0) * SMALL_CHAR_PX + 16f,
            )
        // Parameter nodes: side by direction.
        val paramInfo =
            paramNodes.map { node ->
                val bounds = layout.nodes.getValue(NodeId(node.id)).bounds
                Triple(node, bounds, isLeft(node = node, parameter = parametersById[node.parameterId]))
            }
        val leftMargin =
            maxOf(SIDE_MARGIN, (paramInfo.filter { it.third }.maxOfOrNull { it.second.size.width } ?: 0f) / 2f + NODE_CLEARANCE)
        val rightMargin =
            maxOf(
                SIDE_MARGIN,
                (paramInfo.filterNot { it.third }.maxOfOrNull { it.second.size.width } ?: 0f) / 2f + NODE_CLEARANCE,
            )
        val left = box.origin.x - leftMargin
        val top = box.origin.y - topPad
        val width = maxOf(box.size.width + leftMargin + rightMargin, minWidth)
        val right = left + width
        val lo = top + headerRoom + NODE_EDGE_PAD
        val boxBottom = box.origin.y + box.size.height

        val nodeById = activityNodes.associateBy { it.id }
        val boundsOfOthers =
            layout.nodes
                .filterKeys { it.value !in paramIds }
                .mapKeys { it.key.value }
                .mapValues { it.value.bounds }
        val edges = elements.filterIsInstance<UmlActivityEdge>()

        /** The height the node wants: that of the first node or pin it is connected to, else the engine's. */
        fun desiredY(
            id: String,
            engineCentre: Float,
        ): Float {
            for (e in edges) {
                val otherIsTarget = e.sourceId == id && e.targetId !in paramIds
                val otherIsSource = e.targetId == id && e.sourceId !in paramIds
                if (!otherIsTarget && !otherIsSource) continue
                val otherId = if (otherIsTarget) e.targetId else e.sourceId
                val otherBounds = boundsOfOthers[otherId] ?: continue
                val pinY =
                    pinCentreY(
                        nodeById[otherId],
                        otherBounds,
                        if (otherIsTarget) e.targetPinId else e.sourcePinId,
                        if (otherIsTarget) UmlPinDirection.IN else UmlPinDirection.OUT,
                    )
                return pinY ?: (otherBounds.origin.y + otherBounds.size.height / 2f)
            }
            return engineCentre
        }

        val leftSide = mutableSetOf<String>()
        val placed = mutableMapOf<String, Rect>()
        var bottom = boxBottom + BOTTOM_MARGIN
        for (side in listOf(true, false)) {
            val onSide =
                paramInfo
                    .filter { it.third == side }
                    .map { (node, b, _) ->
                        Triple(
                            node,
                            b,
                            partnerCentreY(node = node, paramNodes = paramNodes, edges = edges, placed = placed)
                                ?: desiredY(node.id, b.origin.y + b.size.height / 2f),
                        )
                    }.sortedWith(compareBy({ it.third }, { it.first.id }))
            var prev = Float.NEGATIVE_INFINITY
            for ((node, b, wanted) in onSide) {
                val cy = maxOf(wanted.coerceIn(lo, maxOf(lo, boxBottom)), prev + MIN_NODE_PITCH)
                prev = cy
                val cx = if (side) left else right
                placed[node.id] = Rect(origin = Point(x = cx - b.size.width / 2f, y = cy - b.size.height / 2f), size = b.size)
                if (side) leftSide += node.id
                bottom = maxOf(bottom, cy + b.size.height / 2f + NODE_EDGE_PAD)
            }
        }
        val frame = Rect(origin = Point(x = left, y = top), size = Size(width = width, height = bottom - top))

        val newNodes =
            layout.nodes.mapValues { (id, nl) -> placed[id.value]?.let { nl.copy(bounds = it) } ?: nl }
        val edgeIndex = elements.filterIsInstance<UmlActivityEdge>().associateBy { it.id }
        val newEdges =
            layout.edges.mapValues { (id, route) ->
                val edge = edgeIndex[id.value]
                if (edge == null || (edge.sourceId !in paramIds && edge.targetId !in paramIds)) {
                    route
                } else {
                    paramRoute(edge = edge, boundsOf = { newNodes[NodeId(it)]?.bounds }, leftSide = leftSide, paramIds = paramIds) ?: route
                }
            }

        // Canvas: fitted to the content. Top and bottom are tight (the engine reserved ranks for the parameter nodes that
        // are gone now); left and right only grow, because guard labels may reach past the nodes.
        var minX = frame.origin.x
        var maxX = frame.origin.x + frame.size.width
        var minY = frame.origin.y
        var maxY = frame.origin.y + frame.size.height

        fun cover(r: Rect) {
            minX = minOf(minX, r.origin.x)
            maxX = maxOf(maxX, r.origin.x + r.size.width)
            minY = minOf(minY, r.origin.y)
            maxY = maxOf(maxY, r.origin.y + r.size.height)
        }
        placed.values.forEach(::cover)
        newNodes.filterKeys { it.value !in paramIds }.values.forEach { cover(it.bounds) }
        layout.groups.values.forEach { cover(it.bounds) }
        for ((id, route) in newEdges) {
            val e = edgeIndex[id.value]
            if (e != null && (e.sourceId in paramIds || e.targetId in paramIds)) continue
            for (p in listOf(route.source, route.target) + routePoints(route)) {
                minY = minOf(minY, p.y)
                maxY = maxOf(maxY, p.y)
            }
        }
        val targetX = maxOf(0f, EDGE_CLEAR_LEFT + frameInsetPx - padding)
        val targetY = maxOf(0f, EDGE_CLEAR_TOP - padding)
        val dx = maxOf(0f, targetX - minX)
        val dy = targetY - minY
        val canvasW = maxOf(layout.canvas.width + dx, maxX + dx + maxOf(0f, EDGE_CLEAR_OTHER + frameInsetPx - padding))
        val canvasH = maxY + dy + maxOf(0f, EDGE_CLEAR_OTHER - padding)
        val fitted =
            layout.copy(canvas = Size(width = canvasW, height = canvasH), nodes = newNodes, edges = newEdges)
        val shifted = if (dx == 0f && dy == 0f) fitted else shift(layout = fitted, dx = dx, dy = dy)
        val shiftedFrame = frame.copy(origin = Point(x = frame.origin.x + dx, y = frame.origin.y + dy))
        return Fit(
            layout = shifted,
            plan = Plan(activity = activity, frame = shiftedFrame, extraLine = extraLine, variablesLine = variablesLine),
        )
    }

    /**
     * The fit for any diagram (UML-0077): the legacy [fit] for at most one frame without owner references, else
     * [fitGrouped]. The plans are outer before inner. `null` when [elements] hold no activity.
     *
     * Several top-level frames with activity partitions (UML-0092) are fitted one by one, like a single frame each, and
     * then stand side by side ([FRAME_GAP] apart): left to right for the flow `Down`/`Up`, top to bottom for
     * `Right`/`Left`, in declaration order and aligned at their headers. Lane IDs are then `<activityId>::<partitionId>`.
     * This needs a diagram of top-level activities, their nodes and the edges within one activity; every other diagram is
     * fitted as a whole and warns with `KUML-LAYOUT-W016` if its partitions are not drawn.
     */
    public fun fitAuto(
        layout: LayoutResult,
        elements: List<KumlElement>,
        padding: Float,
        frameInsetPx: Float,
        pinCentreY: (node: UmlActivityNode?, bounds: Rect, pinId: String?, expected: UmlPinDirection) -> Float? = { _, _, _, _ -> null },
        layoutSpec: LayoutSpec? = null,
        /**
         * Layout flow for the expansion nodes of expansion regions (cells and edge ends on them); `null` (LaTeX, Kuiver)
         * draws no cells and leaves the edges at the frame border.
         */
        expansionSnapFlow: LayoutDirection? = null,
    ): FitGrouped? {
        val sideBySide =
            sideBySideFrames(elements = elements, layout = layout)?.let {
                fitSideBySide(
                    frames = it,
                    layout = layout,
                    padding = padding,
                    frameInsetPx = frameInsetPx,
                    pinCentreY = pinCentreY,
                    layoutSpec = layoutSpec,
                    expansionSnapFlow = expansionSnapFlow,
                )
            }
        val fitted =
            sideBySide
                ?: fitOne(
                    layout = layout,
                    elements = elements,
                    padding = padding,
                    frameInsetPx = frameInsetPx,
                    pinCentreY = pinCentreY,
                    layoutSpec = layoutSpec,
                    expansionSnapFlow = expansionSnapFlow,
                )
                ?: return null
        return withClusterWarnings(fitted0 = fitted, elements = elements)
    }

    /** The fit of one diagram as a whole (without the partition warning of [fitAuto]); `internal` for the tests. */
    internal fun fitOne(
        layout: LayoutResult,
        elements: List<KumlElement>,
        padding: Float,
        frameInsetPx: Float,
        pinCentreY: (node: UmlActivityNode?, bounds: Rect, pinId: String?, expected: UmlPinDirection) -> Float? = { _, _, _, _ -> null },
        layoutSpec: LayoutSpec? = null,
        expansionSnapFlow: LayoutDirection? = null,
    ): FitGrouped? {
        val legacy = ActivityFrames.mode(elements) == ActivityFrames.Mode.LEGACY
        // UML-0091: partitions become swimlane columns before the frame is fitted around them. A single frame counts even
        // if its nodes name it as owner (the DSL does that), then the frame is fitted like a legacy one.
        // UML-0093: regions and structured nodes. Empty (nothing below runs, the output is unchanged) without them.
        val clusters = UmlActClusterLayout.analyze(elements)
        val lanes =
            UmlActLaneLayout.normalize(
                elements = if (clusters.isEmpty) elements else clusters.remapped,
                layout = layout,
                spec = layoutSpec,
                clusters = clusters,
            )
        val fitted =
            if (legacy || lanes != null) {
                // The lane pass replaced all groups, so no cluster group of the engine is left to drop. (Dropping by ID would
                // also lose the band of a sub-partition `region` / `x`, whose ID equals that of the region `x`.)
                val base = lanes?.layout ?: layout
                // The frames must lie inside the activity frame, so the fit sees them before it runs.
                val clusterRects =
                    if (clusters.isEmpty) {
                        emptyList()
                    } else {
                        UmlActClusterLayout
                            .bands(
                                analysis = clusters,
                                elements = elements,
                                layout = base,
                                useGroups = lanes == null,
                                snapFlow = expansionSnapFlow,
                            ).rects()
                    }
                val laneRects = lanes?.bands.orEmpty().mapNotNull { base.groups[GroupId(it.id)]?.bounds } + clusterRects
                fit(
                    layout = base,
                    elements = elements,
                    padding = padding,
                    frameInsetPx = frameInsetPx,
                    pinCentreY = pinCentreY,
                    laneRects = laneRects,
                )?.let { f ->
                    val bands =
                        lanes?.bands.orEmpty().mapNotNull { l ->
                            f.layout.groups[GroupId(l.id)]?.let {
                                LaneBand(
                                    id = l.id,
                                    title = l.title,
                                    rect = it.bounds,
                                    headerHeight = l.headerHeight,
                                    isDimension = l.isDimension,
                                    isExternal = l.isExternal,
                                    hasSubPartitions = l.hasSubPartitions,
                                    orientation = l.orientation,
                                )
                            }
                        }
                    // The lane groups are drawn from the plan; the generic group renderer must not draw them again.
                    val groups = f.layout.groups - bands.map { GroupId(it.id) }.toSet()
                    FitGrouped(layout = f.layout.copy(groups = groups), plans = listOf(f.plan.copy(lanes = bands)))
                }
            } else {
                // The cluster frames can reach past the node boxes, so the activity frame has to know them (UML-0090).
                val clusterRects =
                    if (clusters.isEmpty) {
                        emptyMap()
                    } else {
                        clusterRectsByActivity(
                            clusters = clusters,
                            elements = elements,
                            layout = layout,
                            snapFlow = expansionSnapFlow,
                        )
                    }
                fitGrouped(
                    layout = layout,
                    elements = elements,
                    padding = padding,
                    frameInsetPx = frameInsetPx,
                    pinCentreY = pinCentreY,
                    clusterRects = clusterRects,
                )
            }
        if (fitted == null) return null
        return if (clusters.isEmpty) {
            fitted
        } else {
            drawClusters(
                fitted = fitted,
                clusters = clusters,
                elements = elements,
                useGroups = lanes == null,
                snapFlow = expansionSnapFlow,
            )
        }
    }

    /** The diagram split into one part per activity frame (UML-0092): the elements and the engine layout of each. */
    private class SideBySide(
        val activities: List<UmlActivity>,
        val elements: List<List<KumlElement>>,
        val layouts: List<LayoutResult>,
    )

    /**
     * The parts of a diagram whose frames can stand side by side with their own swimlanes, else `null`: at least two
     * top-level activities, nothing but activities, nodes and edges, every node in a frame, every edge inside one frame,
     * every partition of a node declared by its own activity, and every node and edge of [layout] in exactly one part.
     * Hostile input (duplicate IDs, unknown owners, more frames than [UmlActivity.MAX_PER_DIAGRAM]) gives `null`.
     */
    private fun sideBySideFrames(
        elements: List<KumlElement>,
        layout: LayoutResult,
    ): SideBySide? {
        if (!UmlActLaneLayout.hasPartitionMembers(elements)) return null
        if (elements.any { it !is UmlActivity && it !is UmlActivityNode && it !is UmlActivityEdge }) return null
        val activities = elements.filterIsInstance<UmlActivity>()
        if (activities.size < 2 || activities.any { it.ownerActivityId != null }) return null
        val own = ownership(elements)
        // Fails for duplicate activity IDs and for more activities than the limit.
        if (own.activities.size != activities.size || own.parentOf.isNotEmpty()) return null

        val nodes = elements.filterIsInstance<UmlActivityNode>()
        val edges = elements.filterIsInstance<UmlActivityEdge>()
        val nodeIds = nodes.mapTo(HashSet()) { it.id }
        val edgeIds = edges.mapTo(HashSet()) { it.id }
        if (nodeIds.size != nodes.size || edgeIds.size != edges.size) return null
        if (layout.nodes.keys.any { it.value !in nodeIds } || layout.edges.keys.any { it.value !in edgeIds }) return null

        val partitionsOf = own.activities.associate { a -> a.id to a.partitions.mapTo(HashSet()) { it.id } }
        val knownPartitions = partitionsOf.values.flatMapTo(HashSet()) { it }
        for (n in nodes) {
            val owner = own.nodeOwner[n.id] ?: return null
            val partition = n.partitionIds.firstOrNull() ?: continue
            if (partition in knownPartitions && partition !in partitionsOf.getValue(owner)) return null
        }
        val edgeOwner = HashMap<String, String>()
        for (e in edges) {
            val owner = own.nodeOwner[e.sourceId] ?: return null
            if (own.nodeOwner[e.targetId] != owner) return null
            edgeOwner[e.id] = owner
        }

        val elementsByActivity = HashMap<String, MutableList<KumlElement>>()
        for (element in elements) {
            val owner =
                when (element) {
                    is UmlActivity -> element.id
                    is UmlActivityNode -> own.nodeOwner.getValue(element.id)
                    else -> edgeOwner.getValue(element.id)
                }
            elementsByActivity.getOrPut(owner) { mutableListOf() } += element
        }
        val parts = own.activities.map { elementsByActivity.getValue(it.id) }
        val layouts =
            own.activities.mapIndexed { i, activity ->
                val analysis = UmlActClusterLayout.analyze(parts[i])
                val groupIds =
                    analysis.clusters.keys + analysis.regions.map { it.id } + analysis.expansions.keys + activity.id
                layout.copy(
                    nodes = layout.nodes.filterKeys { own.nodeOwner[it.value] == activity.id },
                    edges = layout.edges.filterKeys { edgeOwner[it.value] == activity.id },
                    groups = layout.groups.filterKeys { it.value in groupIds },
                )
            }
        return SideBySide(activities = own.activities, elements = parts, layouts = layouts)
    }

    /**
     * Fits every part of [frames] like a single frame and places the results side by side (UML-0092). `null` if a part
     * cannot be fitted, has a coordinate that is not finite, or no part draws a swimlane: then the whole diagram is
     * fitted as before.
     */
    @Suppress("LongMethod")
    private fun fitSideBySide(
        frames: SideBySide,
        layout: LayoutResult,
        padding: Float,
        frameInsetPx: Float,
        pinCentreY: (node: UmlActivityNode?, bounds: Rect, pinId: String?, expected: UmlPinDirection) -> Float?,
        layoutSpec: LayoutSpec?,
        expansionSnapFlow: LayoutDirection?,
    ): FitGrouped? {
        val fits =
            frames.layouts.indices.map { i ->
                val fit =
                    fitOne(
                        layout = frames.layouts[i],
                        elements = frames.elements[i],
                        padding = padding,
                        frameInsetPx = frameInsetPx,
                        pinCentreY = pinCentreY,
                        layoutSpec = layoutSpec,
                        expansionSnapFlow = expansionSnapFlow,
                    ) ?: return null
                val plan = fit.plans.singleOrNull() ?: return null
                // Two activities may use the same partition ID or name: the lane IDs carry the activity.
                val lanes = plan.lanes.map { it.copy(id = "${frames.activities[i].id}::${it.id}") }
                FitGrouped(layout = fit.layout, plans = listOf(plan.copy(lanes = lanes)))
            }
        if (fits.all {
                it.plans
                    .single()
                    .lanes
                    .isEmpty()
            }
        ) {
            return null
        }
        val hulls = fits.map { hull(it) ?: return null }

        // `Down`/`Up`: a row of frames with a common top edge; `Right`/`Left`: a column with a common left edge.
        val row = layoutSpec?.direction != LayoutFlow.Right && layoutSpec?.direction != LayoutFlow.Left

        fun main(r: Rect): Float = if (row) r.origin.x else r.origin.y

        fun cross(r: Rect): Float = if (row) r.origin.y else r.origin.x

        fun mainEnd(r: Rect): Float = if (row) r.origin.x + r.size.width else r.origin.y + r.size.height

        val leftLimit = maxOf(0f, EDGE_CLEAR_LEFT + frameInsetPx - padding)
        val topLimit = maxOf(0f, EDGE_CLEAR_TOP - padding)
        val mainStart = maxOf(if (row) leftLimit else topLimit, hulls.minOf { main(it) })
        val crossStart = maxOf(if (row) topLimit else leftLimit, hulls.minOf { cross(it) })
        // The common position of the frame edges: no hull may reach in front of crossStart.
        val frameCross =
            fits.indices.maxOf { i -> crossStart + (cross(fits[i].plans.single().frame) - cross(hulls[i])) }

        var next = mainStart
        var maxRight = 0f
        var maxBottom = 0f
        val nodes = HashMap<NodeId, NodeLayout>()
        val edges = HashMap<EdgeId, EdgeRoute>()
        val groups = LinkedHashMap<GroupId, GroupLayout>()
        val warnings = LinkedHashSet<LayoutWarning>()
        val plans = ArrayList<Plan>()
        for ((i, fit) in fits.withIndex()) {
            val dMain = next - main(hulls[i])
            val dCross = frameCross - cross(fit.plans.single().frame)
            val dx = if (row) dMain else dCross
            val dy = if (row) dCross else dMain
            val moved = shift(layout = fit.layout, dx = dx, dy = dy)
            nodes += moved.nodes
            edges += moved.edges
            groups += moved.groups
            warnings += moved.warnings.filter { it !in layout.warnings }
            plans += shiftPlan(plan = fit.plans.single(), dx = dx, dy = dy)
            maxRight = maxOf(maxRight, hulls[i].origin.x + hulls[i].size.width + dx)
            maxBottom = maxOf(maxBottom, hulls[i].origin.y + hulls[i].size.height + dy)
            next = mainEnd(hulls[i]) + dMain + FRAME_GAP
        }
        val canvas =
            Size(
                width = maxRight + maxOf(0f, EDGE_CLEAR_OTHER + frameInsetPx - padding),
                height = maxBottom + maxOf(0f, EDGE_CLEAR_OTHER - padding),
            )
        // The engine order of nodes and edges is kept: the renderers draw in map order.
        val merged =
            layout.copy(
                canvas = canvas,
                nodes = layout.nodes.keys.associateWith { nodes.getValue(it) },
                edges = layout.edges.keys.associateWith { edges.getValue(it) },
                groups = groups,
                warnings = layout.warnings + warnings,
            )
        return FitGrouped(layout = merged, plans = plans)
    }

    /** The box around everything [fit] draws except edge labels; `null` if a coordinate is not finite. */
    private fun hull(fit: FitGrouped): Rect? {
        val rects = ArrayList<Rect>()

        fun point(p: Point) {
            rects += Rect(origin = p, size = Size(width = 0f, height = 0f))
        }
        for (plan in fit.plans) {
            rects += plan.frame
            plan.lanes.forEach { rects += it.rect }
            plan.regions.forEach { rects += it.rect }
            for (s in plan.structured) {
                rects += s.rect
                s.expansion.forEach { rects += it.rect }
            }
            for (mark in plan.interrupts) {
                rects +=
                    Rect(
                        origin = Point(x = mark.center.x - BOLT_W / 2f, y = mark.center.y - BOLT_H / 2f),
                        size = Size(width = BOLT_W, height = BOLT_H),
                    )
            }
        }
        fit.layout.nodes.values
            .forEach { rects += it.bounds }
        fit.layout.groups.values
            .forEach { rects += it.bounds }
        for (route in fit.layout.edges.values) {
            point(route.source)
            point(route.target)
            routePoints(route).forEach(::point)
        }
        val finite =
            rects.all { it.origin.x.isFinite() && it.origin.y.isFinite() && it.size.width.isFinite() && it.size.height.isFinite() }
        if (!finite) return null
        val left = rects.minOf { it.origin.x }
        val top = rects.minOf { it.origin.y }
        val right = rects.maxOf { it.origin.x + it.size.width }
        val bottom = rects.maxOf { it.origin.y + it.size.height }
        return Rect(origin = Point(x = left, y = top), size = Size(width = right - left, height = bottom - top))
    }

    /** [plan] moved by ([dx], [dy]); for renderers that move a fitted layout. */
    public fun shiftPlan(
        plan: Plan,
        dx: Float,
        dy: Float,
    ): Plan {
        fun Rect.s() = copy(origin = Point(x = origin.x + dx, y = origin.y + dy))
        return plan.copy(
            frame = plan.frame.s(),
            lanes = plan.lanes.map { it.copy(rect = it.rect.s()) },
            regions = plan.regions.map { it.copy(rect = it.rect.s()) },
            structured =
                plan.structured.map { band ->
                    band.copy(
                        rect = band.rect.s(),
                        expansion = band.expansion.map { it.copy(rect = it.rect.s()) },
                        control = band.control?.shifted(dx = dx, dy = dy),
                    )
                },
            interrupts = plan.interrupts.map { it.copy(center = Point(x = it.center.x + dx, y = it.center.y + dy)) },
        )
    }

    /**
     * The rectangles of the regions and structured nodes per activity ID, computed as [drawClusters] will draw them and
     * assigned to the activity by the same rule. Rectangles with a coordinate that is not finite are dropped.
     */
    private fun clusterRectsByActivity(
        clusters: UmlActClusterLayout.Analysis,
        elements: List<KumlElement>,
        layout: LayoutResult,
        snapFlow: LayoutDirection?,
    ): Map<String, List<Rect>> {
        val own = ownership(elements)
        val first = own.activities.firstOrNull()?.id ?: return emptyMap()
        val bands =
            UmlActClusterLayout.bands(
                analysis = clusters,
                elements = elements,
                layout = layout,
                useGroups = true,
                snapFlow = snapFlow,
            )
        val only = own.activities.size == 1
        val regionActivity = clusters.regions.associate { it.id to it.activityId }
        val result = HashMap<String, MutableList<Rect>>()

        fun add(
            activityId: String?,
            r: Rect,
        ) {
            if (!(r.origin.x.isFinite() && r.origin.y.isFinite() && r.size.width.isFinite() && r.size.height.isFinite())) return
            val target = if (only) first else activityId ?: first
            result.getOrPut(target) { mutableListOf() } += r
        }
        for (s in bands.structured) add(own.nodeOwner[s.id], s.rect)
        for (r in bands.regions) add(regionActivity[r.id], r.rect)
        return result
    }

    /** Frames of the regions and structured nodes into the plans and the layout (UML-0093). */
    private fun drawClusters(
        fitted: FitGrouped,
        clusters: UmlActClusterLayout.Analysis,
        elements: List<KumlElement>,
        useGroups: Boolean,
        snapFlow: LayoutDirection?,
    ): FitGrouped {
        val bands =
            UmlActClusterLayout.bands(
                analysis = clusters,
                elements = elements,
                layout = fitted.layout,
                useGroups = useGroups,
                snapFlow = snapFlow,
            )
        val only = fitted.plans.size == 1
        val owner = if (only) emptyMap() else ownership(elements).nodeOwner
        val regionActivity = clusters.regions.associate { it.id to it.activityId }
        val edgeRegion = clusters.regions.flatMap { r -> r.interruptingEdgeIds.map { it to r.id } }.toMap()
        val plans =
            fitted.plans.mapIndexed { i, plan ->
                fun mine(activityId: String?): Boolean = only || activityId == plan.activity.id || (activityId == null && i == 0)
                plan.copy(
                    regions = bands.regions.filter { mine(regionActivity[it.id]) },
                    structured = bands.structured.filter { mine(owner[it.id]) },
                    interrupts = bands.interrupts.filter { mine(edgeRegion[it.edgeId]?.let { r -> regionActivity[r] }) },
                )
            }
        return FitGrouped(layout = bands.layout, plans = plans)
    }

    private fun withClusterWarnings(
        fitted0: FitGrouped,
        elements: List<KumlElement>,
    ): FitGrouped? {
        // Wave D7: the ordering edges only exist for the layout; no renderer may see them.
        val fitted =
            if (fitted0.layout.edges.keys
                    .any { it.value.startsWith(UmlStructuredControlGeometry.ORDER_EDGE_PREFIX) }
            ) {
                FitGrouped(
                    layout =
                        fitted0.layout.copy(
                            edges =
                                fitted0.layout.edges.filterKeys {
                                    !it.value.startsWith(
                                        UmlStructuredControlGeometry.ORDER_EDGE_PREFIX,
                                    )
                                },
                        ),
                    plans = fitted0.plans,
                )
            } else {
                fitted0
            }
        val drawn = fitted.plans.any { it.lanes.isNotEmpty() }
        return if (!drawn && UmlActLaneLayout.hasPartitionMembers(elements) && !UmlActLaneLayout.singleFrame(elements)) {
            val warning =
                LayoutWarning(
                    code = LayoutCodes.ACTIVITY_PARTITIONS_NOT_DRAWN,
                    message =
                        "activity partitions are not drawn: swimlanes need activity frames side by side " +
                            "(nested frames, flows between frames or other elements in the diagram are not supported)",
                    affectedNodes = emptyList(),
                )
            FitGrouped(layout = fitted.layout.copy(warnings = fitted.layout.warnings + warning), plans = fitted.plans)
        } else {
            fitted
        }
    }

    /** Several plans, outer before inner (depth ascending, then declaration order); UML-0077. */
    public class FitGrouped(
        public val layout: LayoutResult,
        public val plans: List<Plan>,
    )

    /**
     * Who owns what in a grouped diagram (UML-0077), made safe against hostile input: an owner that is unknown, that
     * lies on a cycle or that is nested deeper than [UmlActivity.MAX_NESTING_DEPTH] is ignored (the activity or node
     * then has no parent / no frame).
     */
    public class Ownership(
        /** Activities, outer before inner, then in declaration order. */
        public val activities: List<UmlActivity>,
        /** Activity ID to the ID of its parent frame (absent for a top-level frame). */
        public val parentOf: Map<String, String>,
        /** Node ID to the ID of the activity whose frame holds it (absent: no frame). */
        public val nodeOwner: Map<String, String>,
        public val depthOf: Map<String, Int>,
    )

    public fun ownership(elements: List<KumlElement>): Ownership {
        val all = elements.filterIsInstance<UmlActivity>().take(UmlActivity.MAX_PER_DIAGRAM)
        val byId = LinkedHashMap<String, UmlActivity>()
        for (a in all) if (a.id !in byId) byId[a.id] = a
        val parentOf = HashMap<String, String>()
        val depthOf = HashMap<String, Int>()
        for (a in byId.values) {
            val owner = a.ownerActivityId
            val depth = ActivityFrames.depth(activity = a, byId = byId)
            if (owner != null && owner in byId && depth <= UmlActivity.MAX_NESTING_DEPTH && owner != a.id) parentOf[a.id] = owner
        }
        for (a in byId.values) {
            var d = 1
            var cur = a.id
            while (d <= UmlActivity.MAX_NESTING_DEPTH + 1) {
                cur = parentOf[cur] ?: break
                d++
            }
            depthOf[a.id] = d
        }
        val ordered =
            byId.values
                .withIndex()
                .sortedWith(compareBy({ depthOf.getValue(it.value.id) }, { it.index }))
                .map { it.value }
        val paramOwners = ActivityFrames.parameterOwners(byId.values.toList())
        val nodeOwner = HashMap<String, String>()
        for (n in elements.filterIsInstance<UmlActivityNode>()) {
            val owner = ActivityFrames.effectiveOwner(node = n, parameterOwners = paramOwners)
            if (owner != null && owner in byId) {
                if (n.id !in nodeOwner) {
                    nodeOwner[n.id] = owner
                }
            }
        }
        return Ownership(activities = ordered, parentOf = parentOf, nodeOwner = nodeOwner, depthOf = depthOf)
    }

    /** Header height of the frame of [activity] (one or two lines), UML-0077. */
    public fun headerPadding(
        activity: UmlActivity,
        elements: List<KumlElement>,
    ): Float = headerTop(extraLine = extraLineOf(activity = activity, elements = elements), variablesLine = variablesLineOf(activity))

    private fun headerTop(
        extraLine: String?,
        variablesLine: String?,
    ): Float =
        when ((if (extraLine == null) 0 else 1) + (if (variablesLine == null) 0 else 1)) {
            0 -> HEADER_ONE_LINE
            1 -> HEADER_TWO_LINES
            else -> HEADER_THREE_LINES
        }

    private fun headerRoomOf(
        extraLine: String?,
        variablesLine: String?,
    ): Float =
        when ((if (extraLine == null) 0 else 1) + (if (variablesLine == null) 0 else 1)) {
            0 -> HEADER_ROOM
            1 -> HEADER_ROOM_TWO
            else -> HEADER_ROOM_THREE
        }

    /**
     * The variables header line of [activity] (wave D4): `variables: name : Type [mult] {ordered, nonunique}, ...`,
     * shortened like the parameter line; `null` without variables. A kUML presentation extension, not UML notation.
     */
    public fun variablesLineOf(activity: UmlActivity): String? {
        if (activity.variables.isEmpty()) return null
        val text = "variables: " + activity.variables.take(UmlActivity.MAX_VARIABLES).joinToString(", ") { it.labelText() }
        return if (text.length > MAX_EXTRA_HEADER_CHARS) text.take(MAX_EXTRA_HEADER_CHARS - 1) + "…" else text
    }

    private fun extraLineOf(
        activity: UmlActivity,
        elements: List<KumlElement>,
    ): String? {
        val shownIds = elements.filterIsInstance<UmlActivityNode>().mapNotNull { it.parameterId }.toSet()
        val extra =
            activity.parameters
                .take(UmlActivity.MAX_PARAMETERS)
                .filter { it.id !in shownIds }
                .joinToString(", ") { it.displayLabel() }
        return extra.takeIf { it.isNotEmpty() }?.let {
            if (it.length >
                MAX_EXTRA_HEADER_CHARS
            ) {
                it.take(MAX_EXTRA_HEADER_CHARS - 1) + "…"
            } else {
                it
            }
        }
    }

    /**
     * ELK padding of the group of [activity]: header on top, margins at the sides plus the half width of the widest
     * parameter node (it sticks out over the frame edge), so neighbouring frames keep their distance.
     */
    public fun groupPadding(
        activity: UmlActivity,
        elements: List<KumlElement>,
        paramWidthOf: (UmlActivityNode) -> Float,
    ): Insets {
        val parametersById = activity.parameters.associateBy { it.id }
        val own =
            elements
                .filterIsInstance<UmlActivityNode>()
                .filter { it.kind == UmlActivityNodeKind.ACTIVITY_PARAMETER && parametersById[it.parameterId] != null }
                .take(UmlActivity.MAX_PARAMETERS)
        val wLeft = own.filter { isLeft(node = it, parameter = parametersById[it.parameterId]) }.maxOfOrNull(paramWidthOf) ?: 0f
        val wRight = own.filterNot { isLeft(node = it, parameter = parametersById[it.parameterId]) }.maxOfOrNull(paramWidthOf) ?: 0f
        return Insets(
            top = headerPadding(activity = activity, elements = elements),
            right = maxOf(SIDE_MARGIN, wRight / 2f + NODE_CLEARANCE) + wRight / 2f,
            bottom = BOTTOM_MARGIN,
            left = maxOf(SIDE_MARGIN, wLeft / 2f + NODE_CLEARANCE) + wLeft / 2f,
        )
    }

    /** Smallest frame width for [activity] (title and second header line); UML-0077. */
    public fun minFrameWidth(
        activity: UmlActivity,
        elements: List<KumlElement>,
    ): Float =
        maxOf(
            MIN_FRAME_WIDTH,
            activity.name.length * TITLE_CHAR_PX + 16f,
            (extraLineOf(activity = activity, elements = elements)?.length ?: 0) * SMALL_CHAR_PX + 16f,
            (variablesLineOf(activity)?.length ?: 0) * SMALL_CHAR_PX + 16f,
        )

    /**
     * Fit for a diagram that uses several or nested frames (UML-0077). Frames are computed from the inside out: a frame
     * is the box of the nodes it owns plus its inner frames, with the margins of [fit]; its parameter nodes move onto
     * its edge. The activity groups are removed from the result (the frames replace them). `null` without activities.
     */
    public fun fitGrouped(
        layout: LayoutResult,
        elements: List<KumlElement>,
        padding: Float,
        frameInsetPx: Float,
        pinCentreY: (node: UmlActivityNode?, bounds: Rect, pinId: String?, expected: UmlPinDirection) -> Float? = { _, _, _, _ -> null },
        /** Rectangles of regions and structured nodes per activity ID that the activity frame must enclose. */
        clusterRects: Map<String, List<Rect>> = emptyMap(),
    ): FitGrouped? {
        val own = ownership(elements)
        if (own.activities.isEmpty()) return null
        val activityNodes = elements.filterIsInstance<UmlActivityNode>()
        val nodeById = activityNodes.associateBy { it.id }
        val edges = elements.filterIsInstance<UmlActivityEdge>()
        val edgeIndex = edges.associateBy { it.id }
        val paramNodeIds = HashSet<String>()
        val activityIds = own.activities.map { it.id }.toSet()
        val ownedBy = HashMap<String, MutableList<UmlActivityNode>>()
        for (n in activityNodes) {
            val owner = own.nodeOwner[n.id] ?: continue
            if (NodeId(n.id) !in layout.nodes) continue
            ownedBy.getOrPut(owner) { mutableListOf() } += n
        }
        val childrenOf = HashMap<String, MutableList<String>>()
        for ((child, parent) in own.parentOf) childrenOf.getOrPut(parent) { mutableListOf() } += child

        var nodes = layout.nodes
        val frames = HashMap<String, Rect>()
        val extraLines = HashMap<String, String?>()
        val variablesLines = HashMap<String, String?>()
        val leftSide = HashSet<String>()
        val allParamIds = HashSet<String>()
        val placedAll = HashMap<String, Rect>()
        val innerCover = HashMap<String, MutableList<Rect>>()

        for (activity in own.activities.asReversed()) {
            val parametersById = activity.parameters.associateBy { it.id }
            val mine = ownedBy[activity.id].orEmpty()
            val paramNodes =
                mine
                    .filter { it.kind == UmlActivityNodeKind.ACTIVITY_PARAMETER && parametersById[it.parameterId] != null }
                    .take(UmlActivity.MAX_PARAMETERS)
            val paramIds = paramNodes.map { it.id }.toSet()
            allParamIds += paramIds
            val contentRects =
                mine.filter { it.id !in paramIds }.map { nodes.getValue(NodeId(it.id)).bounds } +
                    innerCover[activity.id].orEmpty()
            val groupBounds = layout.groups[dev.kuml.layout.GroupId(activity.id)]?.bounds
            val cl = clusterRects[activity.id].orEmpty()
            // The node box stays node based; only a frame without any node takes the cluster hull instead.
            val boxSource = contentRects.ifEmpty { cl }
            val box =
                if (boxSource.isNotEmpty()) {
                    val l = boxSource.minOf { it.origin.x }
                    val t = boxSource.minOf { it.origin.y }
                    val r = boxSource.maxOf { it.origin.x + it.size.width }
                    val b = boxSource.maxOf { it.origin.y + it.size.height }
                    Rect(origin = Point(x = l, y = t), size = Size(width = r - l, height = b - t))
                } else {
                    val o = groupBounds?.origin ?: Point(x = 0f, y = 0f)
                    Rect(origin = Point(x = o.x + SIDE_MARGIN, y = o.y + HEADER_TWO_LINES), size = Size(width = 0f, height = 0f))
                }
            val extraLine = extraLineOf(activity = activity, elements = elements)
            extraLines[activity.id] = extraLine
            val variablesLine = variablesLineOf(activity)
            variablesLines[activity.id] = variablesLine
            val topPad = headerTop(extraLine = extraLine, variablesLine = variablesLine)
            val headerRoom = headerRoomOf(extraLine = extraLine, variablesLine = variablesLine)
            val minWidth = minFrameWidth(activity = activity, elements = elements)
            val paramInfo =
                paramNodes.map { node ->
                    Triple(node, nodes.getValue(NodeId(node.id)).bounds, isLeft(node = node, parameter = parametersById[node.parameterId]))
                }
            val leftMargin =
                maxOf(SIDE_MARGIN, (paramInfo.filter { it.third }.maxOfOrNull { it.second.size.width } ?: 0f) / 2f + NODE_CLEARANCE)
            val rightMargin =
                maxOf(SIDE_MARGIN, (paramInfo.filterNot { it.third }.maxOfOrNull { it.second.size.width } ?: 0f) / 2f + NODE_CLEARANCE)
            val left: Float
            val top: Float
            val width: Float
            val boxBottom = box.origin.y + box.size.height
            var clusterBottom = Float.NEGATIVE_INFINITY
            if (cl.isEmpty()) {
                // Unchanged float expressions: diagrams without clusters stay byte identical.
                left = box.origin.x - leftMargin
                top = box.origin.y - topPad
                width = maxOf(box.size.width + leftMargin + rightMargin, minWidth)
            } else {
                // A cluster is a frame of its own: it keeps NODE_EDGE_PAD, on a parameter side the parameter margin.
                val leftPad = if (paramInfo.any { it.third }) leftMargin else NODE_EDGE_PAD
                val rightPad = if (paramInfo.any { !it.third }) rightMargin else NODE_EDGE_PAD
                val clusterLeft = cl.minOf { it.origin.x } - leftPad
                val clusterRight = cl.maxOf { it.origin.x + it.size.width } + rightPad
                val clusterTop = cl.minOf { it.origin.y } - (headerRoom + NODE_EDGE_PAD)
                clusterBottom = cl.maxOf { it.origin.y + it.size.height } + NODE_EDGE_PAD
                val hasNodes = contentRects.isNotEmpty()
                left = if (hasNodes) minOf(box.origin.x - leftMargin, clusterLeft) else clusterLeft
                top = if (hasNodes) minOf(box.origin.y - topPad, clusterTop) else clusterTop
                val wantedRight =
                    if (hasNodes) maxOf(box.origin.x + box.size.width + rightMargin, clusterRight) else clusterRight
                width = maxOf(wantedRight - left, minWidth)
            }
            val right = left + width
            // Parameter placement stays node based.
            val lo = (if (cl.isEmpty() || contentRects.isEmpty()) top else box.origin.y - topPad) + headerRoom + NODE_EDGE_PAD
            val boundsOfOthers =
                mine
                    .filter { it.id !in paramIds }
                    .associate { it.id to nodes.getValue(NodeId(it.id)).bounds }

            fun desiredY(
                id: String,
                engineCentre: Float,
            ): Float {
                for (e in edges) {
                    val otherIsTarget = e.sourceId == id && e.targetId !in paramIds
                    val otherIsSource = e.targetId == id && e.sourceId !in paramIds
                    if (!otherIsTarget && !otherIsSource) continue
                    val otherId = if (otherIsTarget) e.targetId else e.sourceId
                    val otherBounds = boundsOfOthers[otherId] ?: continue
                    val pinY =
                        pinCentreY(
                            nodeById[otherId],
                            otherBounds,
                            if (otherIsTarget) e.targetPinId else e.sourcePinId,
                            if (otherIsTarget) UmlPinDirection.IN else UmlPinDirection.OUT,
                        )
                    return pinY ?: (otherBounds.origin.y + otherBounds.size.height / 2f)
                }
                return engineCentre
            }

            val placed = mutableMapOf<String, Rect>()
            var bottom =
                when {
                    cl.isEmpty() -> boxBottom + BOTTOM_MARGIN
                    contentRects.isEmpty() -> clusterBottom
                    else -> maxOf(boxBottom + BOTTOM_MARGIN, clusterBottom)
                }
            for (side in listOf(true, false)) {
                val onSide =
                    paramInfo
                        .filter { it.third == side }
                        .map { (node, b, _) ->
                            Triple(
                                node,
                                b,
                                partnerCentreY(node = node, paramNodes = paramNodes, edges = edges, placed = placed)
                                    ?: desiredY(node.id, b.origin.y + b.size.height / 2f),
                            )
                        }.sortedWith(compareBy({ it.third }, { it.first.id }))
                var prev = Float.NEGATIVE_INFINITY
                for ((node, b, wanted) in onSide) {
                    val cy = maxOf(wanted.coerceIn(lo, maxOf(lo, boxBottom)), prev + MIN_NODE_PITCH)
                    prev = cy
                    val cx = if (side) left else right
                    placed[node.id] = Rect(origin = Point(x = cx - b.size.width / 2f, y = cy - b.size.height / 2f), size = b.size)
                    if (side) leftSide += node.id
                    bottom = maxOf(bottom, cy + b.size.height / 2f + NODE_EDGE_PAD)
                }
            }
            val frame = Rect(origin = Point(x = left, y = top), size = Size(width = width, height = bottom - top))
            frames[activity.id] = frame
            placedAll += placed
            nodes = nodes.mapValues { (id, nl) -> placed[id.value]?.let { nl.copy(bounds = it) } ?: nl }
            val parent = own.parentOf[activity.id]
            if (parent != null) {
                val cover = innerCover.getOrPut(parent) { mutableListOf() }
                cover += frame
                cover += placed.values
            }
        }

        val finalNodes = nodes
        val newEdges =
            layout.edges.mapValues { (id, route) ->
                val edge = edgeIndex[id.value]
                if (edge == null || (edge.sourceId !in allParamIds && edge.targetId !in allParamIds)) {
                    route
                } else {
                    paramRoute(
                        edge = edge,
                        boundsOf = { finalNodes[NodeId(it)]?.bounds },
                        leftSide = leftSide,
                        paramIds = allParamIds,
                    ) ?: route
                }
            }
        val keptGroups = layout.groups.filterKeys { it.value !in activityIds }

        var minX = Float.POSITIVE_INFINITY
        var maxX = Float.NEGATIVE_INFINITY
        var minY = Float.POSITIVE_INFINITY
        var maxY = Float.NEGATIVE_INFINITY

        fun cover(r: Rect) {
            minX = minOf(minX, r.origin.x)
            maxX = maxOf(maxX, r.origin.x + r.size.width)
            minY = minOf(minY, r.origin.y)
            maxY = maxOf(maxY, r.origin.y + r.size.height)
        }
        frames.values.forEach(::cover)
        placedAll.values.forEach(::cover)
        finalNodes.values.forEach { cover(it.bounds) }
        keptGroups.values.forEach { cover(it.bounds) }
        for ((id, route) in newEdges) {
            val e = edgeIndex[id.value]
            if (e != null && (e.sourceId in allParamIds || e.targetId in allParamIds)) continue
            for (p in listOf(route.source, route.target) + routePoints(route)) {
                minY = minOf(minY, p.y)
                maxY = maxOf(maxY, p.y)
            }
        }
        val targetX = maxOf(0f, EDGE_CLEAR_LEFT + frameInsetPx - padding)
        val targetY = maxOf(0f, EDGE_CLEAR_TOP - padding)
        val dx = maxOf(0f, targetX - minX)
        val dy = targetY - minY
        val canvasW = maxOf(layout.canvas.width + dx, maxX + dx + maxOf(0f, EDGE_CLEAR_OTHER + frameInsetPx - padding))
        val canvasH = maxY + dy + maxOf(0f, EDGE_CLEAR_OTHER - padding)
        val fitted =
            layout.copy(
                canvas = Size(width = canvasW, height = canvasH),
                nodes = finalNodes,
                edges = newEdges,
                groups = keptGroups,
            )
        val shifted = if (dx == 0f && dy == 0f) fitted else shift(layout = fitted, dx = dx, dy = dy)
        val plans =
            own.activities.map { a ->
                val f = frames.getValue(a.id)
                Plan(
                    activity = a,
                    frame = f.copy(origin = Point(x = f.origin.x + dx, y = f.origin.y + dy)),
                    extraLine = extraLines[a.id],
                    variablesLine = variablesLines[a.id],
                )
            }
        return FitGrouped(layout = shifted, plans = plans)
    }

    private fun routePoints(route: EdgeRoute): List<Point> =
        when (route) {
            is EdgeRoute.Direct -> emptyList()
            is EdgeRoute.OrthogonalRounded -> route.waypoints
            is EdgeRoute.TreeRounded -> route.waypoints
            is EdgeRoute.Bezier -> route.controlPoints
        }

    /** UML-0078: input nodes sit on the left frame edge, output nodes on the right; one rule for all renderers. */
    private fun isLeft(
        node: UmlActivityNode,
        parameter: UmlParameter?,
    ): Boolean = node.effectiveParameterRole(parameter) == UmlParameterNodeRole.INPUT

    /** Centre height of the already placed partner node (same parameter, other role) of an edgeless [node], else `null`. */
    private fun partnerCentreY(
        node: UmlActivityNode,
        paramNodes: List<UmlActivityNode>,
        edges: List<UmlActivityEdge>,
        placed: Map<String, Rect>,
    ): Float? {
        if (node.parameterId == null || edges.any { it.sourceId == node.id || it.targetId == node.id }) return null
        val partner = paramNodes.firstOrNull { it.id != node.id && it.parameterId == node.parameterId } ?: return null
        return placed[partner.id]?.let { it.origin.y + it.size.height / 2f }
    }

    /** Three orthogonal segments between the inner side of a parameter node and the facing side of the other node. */
    private fun paramRoute(
        edge: UmlActivityEdge,
        boundsOf: (String) -> Rect?,
        leftSide: Set<String>,
        paramIds: Set<String>,
    ): EdgeRoute? {
        val sb = boundsOf(edge.sourceId) ?: return null
        val tb = boundsOf(edge.targetId) ?: return null
        val sParam = edge.sourceId in paramIds
        val tParam = edge.targetId in paramIds

        fun inner(
            b: Rect,
            id: String,
        ): Point = Point(x = if (id in leftSide) b.origin.x + b.size.width else b.origin.x, y = b.origin.y + b.size.height / 2f)

        fun facing(
            b: Rect,
            paramOnLeft: Boolean,
            refY: Float,
        ): Point =
            Point(
                x = if (paramOnLeft) b.origin.x else b.origin.x + b.size.width,
                y = refY.coerceIn(b.origin.y + CORNER_RADIUS, b.origin.y + b.size.height - CORNER_RADIUS),
            )
        val start: Point
        val end: Point
        if (sParam && tParam) {
            start = inner(sb, edge.sourceId)
            end = inner(tb, edge.targetId)
        } else if (sParam) {
            start = inner(sb, edge.sourceId)
            end = facing(tb, paramOnLeft = edge.sourceId in leftSide, refY = start.y)
        } else {
            end = inner(tb, edge.targetId)
            start = facing(sb, paramOnLeft = edge.targetId in leftSide, refY = end.y)
        }
        val midX = (start.x + end.x) / 2f
        val waypoints =
            if (abs(start.y - end.y) < 0.5f) {
                emptyList()
            } else {
                listOf(Point(x = midX, y = start.y), Point(x = midX, y = end.y))
            }
        return EdgeRoute.OrthogonalRounded(source = start, target = end, waypoints = waypoints, cornerRadiusPx = CORNER_RADIUS)
    }

    private fun shift(
        layout: LayoutResult,
        dx: Float,
        dy: Float,
    ): LayoutResult {
        fun Point.s() = Point(x = x + dx, y = y + dy)
        val nodes =
            layout.nodes.mapValues { (_, nl) ->
                nl.copy(
                    bounds = nl.bounds.copy(origin = nl.bounds.origin.s()),
                    ports = nl.ports.mapValues { (_, p) -> p.s() },
                )
            }
        val edges =
            layout.edges.mapValues { (_, r) ->
                when (r) {
                    is EdgeRoute.Direct -> r.copy(source = r.source.s(), target = r.target.s())
                    is EdgeRoute.OrthogonalRounded ->
                        r.copy(
                            source = r.source.s(),
                            target = r.target.s(),
                            waypoints = r.waypoints.map { it.s() },
                        )
                    is EdgeRoute.TreeRounded -> r.copy(source = r.source.s(), target = r.target.s(), waypoints = r.waypoints.map { it.s() })
                    is EdgeRoute.Bezier ->
                        r.copy(
                            source = r.source.s(),
                            target = r.target.s(),
                            controlPoints = r.controlPoints.map { it.s() },
                        )
                }
            }
        val groups =
            layout.groups.mapValues { (_, g) -> g.copy(bounds = g.bounds.copy(origin = g.bounds.origin.s())) }
        return layout.copy(nodes = nodes, edges = edges, groups = groups)
    }
}
