package dev.kuml.io.latex.uml

import dev.kuml.core.model.DiagramType
import dev.kuml.core.model.KumlDiagram
import dev.kuml.io.latex.LatexRenderOptions
import dev.kuml.io.latex.escapeLatex
import dev.kuml.io.latex.escapeNoteText
import dev.kuml.io.latex.fmtCoord
import dev.kuml.io.latex.stripControl
import dev.kuml.io.latex.tikzId
import dev.kuml.layout.LayoutResult
import dev.kuml.layout.NodeId
import dev.kuml.layout.NodeLayout
import dev.kuml.layout.bridge.uml.UmlActivityFrameGeometry
import dev.kuml.layout.bridge.uml.UmlCallBehaviorGeometry
import dev.kuml.uml.UmlPin
import dev.kuml.uml.UmlPinDirection

/**
 * UML-0079: the activity frame with its parameter nodes in the LaTeX output. The geometry is the one of the SVG output
 * ([UmlActivityFrameGeometry]); only the drawing differs. Pins are not drawn in LaTeX (except on call behavior actions, UML-0089), so the frame fit does not look
 * at them. A diagram without a [dev.kuml.uml.UmlActivity] is not touched at all (the output stays byte-identical).
 *
 * Known limit: the geometry estimates the text width in SVG units; with the LaTeX font a very long activity name can
 * reach past the frame. The guard overhang widening of the SVG output is not applied here.
 */
internal object UmlActivityFrameLatex {
    internal const val FRAME_STYLE = "kuml-activity-frame"
    internal const val PARAM_STYLE = "kuml-activity-param"

    /** The fitted layout and frame plan, or `null` when this is no activity diagram with an activity. */
    fun fitOrNull(
        diagram: KumlDiagram,
        layout: LayoutResult,
    ): UmlActivityFrameGeometry.FitGrouped? {
        if (diagram.type != DiagramType.ACTIVITY) return null
        // Inset 0: the TikZ frame is a free drawing, there is no canvas clip; padding 0: coordinates go out as they are.
        return UmlActivityFrameGeometry.fitAuto(
            layout = layout,
            elements = diagram.elements,
            padding = 0f,
            frameInsetPx = 0f,
            layoutSpec = diagram.layout,
        )
    }

    fun appendStyles(
        out: StringBuilder,
        indent: String,
    ) {
        out.appendLine("$indent% kUML activity frame styles")
        out.appendLine("$indent\\tikzset{")
        out.appendLine(
            "$indent  $FRAME_STYLE/.style={draw=black, fill=none, line width=0.6pt, " +
                "rounded corners=${fmtCoord(UmlActivityFrameGeometry.FRAME_CORNER_RADIUS)}pt},",
        )
        out.appendLine(
            "$indent  $PARAM_STYLE/.style={draw=black, fill=white, line width=0.6pt, rectangle, inner sep=0pt, font=\\sffamily\\small},",
        )
        out.appendLine("$indent}")
    }

    fun appendFrame(
        plan: UmlActivityFrameGeometry.Plan,
        options: LatexRenderOptions,
        out: StringBuilder,
    ) {
        val f = plan.frame
        val i = options.indent
        val x0 = f.origin.x
        val y0 = f.origin.y
        out.appendLine(
            "$i\\draw[$FRAME_STYLE] (${fmtCoord(x0)}pt, ${fmtCoord(-y0)}pt) rectangle " +
                "(${fmtCoord(x0 + f.size.width)}pt, ${fmtCoord(-(y0 + f.size.height))}pt);",
        )
        out.appendLine(
            "$i\\node[anchor=base west, font=\\sffamily\\bfseries, inner sep=0pt] at " +
                "(${fmtCoord(x0 + UmlActivityFrameGeometry.TITLE_DX)}pt, ${fmtCoord(-(y0 + UmlActivityFrameGeometry.TITLE_DY))}pt) " +
                "{${escapeLatex(stripControl(plan.activity.name))}};",
        )
        plan.extraLine?.let { line ->
            out.appendLine(
                "$i\\node[anchor=base west, font=\\sffamily\\small, inner sep=0pt] at " +
                    "(${fmtCoord(x0 + UmlActivityFrameGeometry.EXTRA_DX)}pt, ${fmtCoord(-(y0 + UmlActivityFrameGeometry.EXTRA_DY))}pt) " +
                    "{${escapeNoteText(line)}};",
            )
        }
    }

    /**
     * UML-0091: the swimlanes of the activity partitions, under the nodes and over the frame: an outline, a light header
     * band and the lane name centred in the header, wrapped to the lane width (never shortened). The name is escaped like
     * every user text. Writes nothing for a plan without lanes.
     */
    fun appendLanes(
        plan: UmlActivityFrameGeometry.Plan,
        options: LatexRenderOptions,
        out: StringBuilder,
    ) {
        val i = options.indent
        for (lane in plan.lanes) {
            val r = lane.rect
            val x0 = r.origin.x
            val y0 = r.origin.y
            out.appendLine(
                "$i\\fill[black!6] (${fmtCoord(x0)}pt, ${fmtCoord(-y0)}pt) rectangle " +
                    "(${fmtCoord(x0 + r.size.width)}pt, ${fmtCoord(-(y0 + lane.headerHeight))}pt);",
            )
            out.appendLine(
                "$i\\draw[line width=0.4pt] (${fmtCoord(x0)}pt, ${fmtCoord(-y0)}pt) rectangle " +
                    "(${fmtCoord(x0 + r.size.width)}pt, ${fmtCoord(-(y0 + r.size.height))}pt);",
            )
            val lines = UmlActivityFrameGeometry.laneTitleLines(title = lane.title, laneWidthPx = r.size.width)
            val text = lines.joinToString("\\\\") { escapeLatex(stripControl(it)) }
            out.appendLine(
                "$i\\node[font=\\sffamily\\small\\bfseries, align=center, inner sep=0pt, text width=${fmtCoord(r.size.width - 16f)}pt, " +
                    "anchor=north] at (${fmtCoord(x0 + r.size.width / 2f)}pt, ${fmtCoord(-(y0 + 6f))}pt) {$text};",
            )
        }
    }

    fun renderParameterNode(
        label: String,
        nodeId: NodeId,
        layout: NodeLayout,
        options: LatexRenderOptions,
        out: StringBuilder,
    ) {
        val x = layout.bounds.origin.x
        val y = layout.bounds.origin.y
        out.appendLine(
            "${options.indent}\\node[$PARAM_STYLE, anchor=north west, " +
                "minimum width=${fmtCoord(layout.bounds.size.width)}pt, minimum height=${fmtCoord(layout.bounds.size.height)}pt] " +
                "(${tikzId(nodeId)}) at (${fmtCoord(x)}pt, ${fmtCoord(-y)}pt) {${escapeLatex(stripControl(label))}};",
        )
    }
}

/**
 * UML-0083: a call behavior action in the LaTeX output. Activity nodes have no shapes of their own in LaTeX: like an
 * action it is a plain rectangle (not rounded) with the name, plus the rake of [UmlCallBehaviorGeometry] as four lines.
 */
internal object UmlCallBehaviorLatex {
    internal const val RAKE_STYLE = "kuml-call-rake"
    internal const val PIN_STYLE = "kuml-call-pin"

    /** The style, written once and only when the diagram has a call behavior action (other output stays byte-identical). */
    fun appendStyle(
        out: StringBuilder,
        indent: String,
        withPins: Boolean = false,
    ) {
        out.appendLine("$indent% kUML call behavior action style")
        out.appendLine("$indent\\tikzset{$RAKE_STYLE/.style={draw=black, line width=0.6pt}}")
        // UML-0089: only when a pin is drawn, so every other output stays byte-identical.
        if (withPins) out.appendLine("$indent\\tikzset{$PIN_STYLE/.style={draw=black, fill=white, line width=0.6pt}}")
    }

    fun render(
        label: String,
        nodeId: NodeId,
        layout: NodeLayout,
        options: LatexRenderOptions,
        out: StringBuilder,
        pins: List<UmlPin> = emptyList(),
    ) {
        UmlClassLatexRenderer.renderFallback(
            nodeId = nodeId,
            layout = layout,
            options = options,
            out = out,
            label = stripControl(label),
        )
        val ox = layout.bounds.origin.x
        val oy = layout.bounds.origin.y
        for ((a, b) in UmlCallBehaviorGeometry.rakeSegments(w = layout.bounds.size.width, h = layout.bounds.size.height)) {
            out.appendLine(
                "${options.indent}\\draw[$RAKE_STYLE] (${fmtCoord(ox + a.x)}pt, ${fmtCoord(-(oy + a.y))}pt) -- " +
                    "(${fmtCoord(ox + b.x)}pt, ${fmtCoord(-(oy + b.y))}pt);",
            )
        }
        renderPins(pins = pins, layout = layout, options = options, out = out)
    }

    /**
     * UML-0089: the pins of a call behavior action as squares on the left (input) and right (output) edge with the
     * label inside the box, at the centres of [UmlCallBehaviorGeometry.pinCentres]; they sit above the strip of the
     * rake. An exception pin gets a filled triangle between square and label. Pins on plain actions are still not drawn.
     */
    private fun renderPins(
        pins: List<UmlPin>,
        layout: NodeLayout,
        options: LatexRenderOptions,
        out: StringBuilder,
    ) {
        if (pins.isEmpty()) return
        val ox = layout.bounds.origin.x
        val oy = layout.bounds.origin.y
        val half = UmlPin.SIZE / 2f
        val capped = pins.take(UmlPin.MAX_PER_ACTION)
        for (direction in UmlPinDirection.entries) {
            val onSide = capped.filter { it.direction == direction }
            val isInput = direction == UmlPinDirection.IN
            val centres =
                UmlCallBehaviorGeometry.pinCentres(
                    count = onSide.size,
                    isInput = isInput,
                    w = layout.bounds.size.width,
                    h = layout.bounds.size.height,
                )
            onSide.zip(centres).forEach { (pin, c) ->
                val x = ox + c.first
                val y = -(oy + c.second)
                out.appendLine(
                    "${options.indent}\\draw[$PIN_STYLE] (${fmtCoord(x - half)}pt, ${fmtCoord(y - half)}pt) rectangle " +
                        "(${fmtCoord(x + half)}pt, ${fmtCoord(y + half)}pt);",
                )
                var labelX = if (isInput) x + half + 3f else x - half - 3f
                if (pin.isException) {
                    val tx = if (isInput) x + half + 5f else x - half - 5f
                    out.appendLine(
                        "${options.indent}\\fill (${fmtCoord(tx - 3f)}pt, ${fmtCoord(y - 3f)}pt) -- " +
                            "(${fmtCoord(tx + 3f)}pt, ${fmtCoord(y - 3f)}pt) -- (${fmtCoord(tx)}pt, ${fmtCoord(y + 3f)}pt) -- cycle;",
                    )
                    labelX += if (isInput) 9f else -9f
                }
                out.appendLine(
                    "${options.indent}\\node[anchor=${if (isInput) "west" else "east"}, inner sep=0pt, font=\\scriptsize] " +
                        "at (${fmtCoord(labelX)}pt, ${fmtCoord(y)}pt) {${escapeLatex(stripControl(pin.displayLabel()))}};",
                )
            }
        }
    }
}
