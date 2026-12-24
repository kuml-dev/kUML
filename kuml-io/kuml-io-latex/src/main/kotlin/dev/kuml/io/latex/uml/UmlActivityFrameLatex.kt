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
        // Wave D4: the variables line (kUML presentation extension), below the parameter line if there is one.
        plan.variablesLine?.let { line ->
            val dy = if (plan.extraLine == null) UmlActivityFrameGeometry.EXTRA_DY else UmlActivityFrameGeometry.VARIABLES_DY_AFTER_EXTRA
            out.appendLine(
                "$i\\node[anchor=base west, font=\\sffamily\\small, inner sep=0pt] at " +
                    "(${fmtCoord(x0 + UmlActivityFrameGeometry.EXTRA_DX)}pt, ${fmtCoord(-(y0 + dy))}pt) " +
                    "{${escapeNoteText(line)}};",
            )
        }
    }

    /**
     * UML-0091: the swimlanes of the activity partitions, under the nodes and over the frame: an outline, a light header
     * band and the lane name centred in the header, wrapped to the lane width (never shortened). The name is escaped like
     * every user text. Writes nothing for a plan without lanes. UML-0090: an external partition has `«external»` above
     * its name, the name of a dimension is italic, and a dimension with sub-partitions has no outline. UML-0092: a row
     * has its header strip at the left side, with the name turned by 90 degrees and wrapped to the row height.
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
            val row = lane.orientation == UmlActivityFrameGeometry.LaneOrientation.ROW
            // The length of the header the title runs along.
            val along = if (row) r.size.height else r.size.width
            val bandX = if (row) x0 + lane.headerHeight else x0 + r.size.width
            val bandY = if (row) y0 + r.size.height else y0 + lane.headerHeight
            out.appendLine(
                "$i\\fill[black!6] (${fmtCoord(x0)}pt, ${fmtCoord(-y0)}pt) rectangle " +
                    "(${fmtCoord(bandX)}pt, ${fmtCoord(-bandY)}pt);",
            )
            if (!(lane.isDimension && lane.hasSubPartitions)) {
                out.appendLine(
                    "$i\\draw[line width=0.4pt] (${fmtCoord(x0)}pt, ${fmtCoord(-y0)}pt) rectangle " +
                        "(${fmtCoord(x0 + r.size.width)}pt, ${fmtCoord(-(y0 + r.size.height))}pt);",
                )
            }
            val names =
                UmlActivityFrameGeometry.laneTitleLines(title = lane.title, laneWidthPx = along).map {
                    val escaped = escapeLatex(stripControl(it))
                    // Per line: `\textit{}` must not span a `\\`.
                    if (lane.isDimension) "\\textit{$escaped}" else escaped
                }
            val keyword =
                if (lane.isExternal) {
                    listOf("{\\normalfont\\sffamily\\small\\itshape\\guillemotleft{}external\\guillemotright{}}")
                } else {
                    emptyList()
                }
            val text = (keyword + names).joinToString("\\\\")
            val rotate = if (row) "rotate=90, " else ""
            val at =
                if (row) {
                    "(${fmtCoord(x0 + 6f)}pt, ${fmtCoord(-(y0 + r.size.height / 2f))}pt)"
                } else {
                    "(${fmtCoord(x0 + r.size.width / 2f)}pt, ${fmtCoord(-(y0 + 6f))}pt)"
                }
            out.appendLine(
                "$i\\node[${rotate}font=\\sffamily\\small\\bfseries, align=center, inner sep=0pt, text width=${fmtCoord(along - 16f)}pt, " +
                    "anchor=north] at $at {$text};",
            )
        }
    }

    private const val REGION_STYLE = "kuml-activity-region"
    private const val STRUCT_STYLE = "kuml-structured-node"
    private const val BOLT_STYLE = "kuml-interrupt-bolt"

    private fun gray(v: Int) = "{rgb,255:red,$v;green,$v;blue,$v}"

    /** `true` if some plan has a region, a structured node or a bolt (UML-0093): only then the styles below are written. */
    fun hasClusters(plans: List<UmlActivityFrameGeometry.Plan>): Boolean =
        plans.any { it.regions.isNotEmpty() || it.structured.isNotEmpty() || it.interrupts.isNotEmpty() }

    /** UML-0093: styles of regions, structured nodes and bolts; written only for a diagram that has them. */
    fun appendClusterStyles(
        out: StringBuilder,
        indent: String,
    ) {
        out.appendLine("$indent% kUML interruptible region / structured node styles")
        out.appendLine("$indent\\tikzset{")
        out.appendLine(
            "$indent  $REGION_STYLE/.style={draw=${gray(102)}, fill=none, line width=${fmtCoord(
                UmlActivityFrameGeometry.REGION_STROKE * 0.75f,
            )}pt, " +
                "dash pattern=on 4.5pt off 3pt, rounded corners=${fmtCoord(UmlActivityFrameGeometry.REGION_RADIUS)}pt},",
        )
        out.appendLine(
            "$indent  $STRUCT_STYLE/.style={draw=${gray(85)}, fill=none, line width=${fmtCoord(
                UmlActivityFrameGeometry.STRUCT_STROKE * 0.75f,
            )}pt, " +
                "rounded corners=${fmtCoord(UmlActivityFrameGeometry.STRUCT_RADIUS)}pt},",
        )
        out.appendLine("$indent  $BOLT_STYLE/.style={fill=${gray(51)}, draw=white, line width=0.4pt},")
        out.appendLine("$indent}")
    }

    /** UML-0093: dashed rounded rectangles of the regions; below the nodes. */
    fun appendRegions(
        plan: UmlActivityFrameGeometry.Plan,
        options: LatexRenderOptions,
        out: StringBuilder,
    ) {
        for (region in plan.regions) {
            val r = region.rect
            out.appendLine(
                "${options.indent}\\draw[$REGION_STYLE] (${fmtCoord(r.origin.x)}pt, ${fmtCoord(-r.origin.y)}pt) rectangle " +
                    "(${fmtCoord(r.origin.x + r.size.width)}pt, ${fmtCoord(-(r.origin.y + r.size.height))}pt);",
            )
        }
    }

    /** UML-0093: header band, outline and separator of the structured nodes, outer before inner; below the child nodes. */
    fun appendStructured(
        plan: UmlActivityFrameGeometry.Plan,
        options: LatexRenderOptions,
        out: StringBuilder,
    ) {
        val i = options.indent
        for (s in plan.structured) {
            val r = s.rect
            val x0 = r.origin.x
            val y0 = r.origin.y
            out.appendLine(
                "$i\\fill[black!3] (${fmtCoord(x0)}pt, ${fmtCoord(-y0)}pt) rectangle " +
                    "(${fmtCoord(x0 + r.size.width)}pt, ${fmtCoord(-(y0 + s.headerHeight))}pt);",
            )
            out.appendLine(
                "$i\\draw[$STRUCT_STYLE] (${fmtCoord(x0)}pt, ${fmtCoord(-y0)}pt) rectangle " +
                    "(${fmtCoord(x0 + r.size.width)}pt, ${fmtCoord(-(y0 + r.size.height))}pt);",
            )
            out.appendLine(
                "$i\\draw[draw=${gray(85)}, line width=0.4pt] (${fmtCoord(x0)}pt, ${fmtCoord(-(y0 + s.headerHeight))}pt) -- " +
                    "(${fmtCoord(x0 + r.size.width)}pt, ${fmtCoord(-(y0 + s.headerHeight))}pt);",
            )
        }
    }

    /** UML-0093: bolt polygons of the interrupting edges (never rotated); over the edges. */
    fun appendBolts(
        plan: UmlActivityFrameGeometry.Plan,
        options: LatexRenderOptions,
        out: StringBuilder,
    ) {
        val pts = UmlActivityFrameGeometry.boltPoints()
        for (mark in plan.interrupts) {
            val ox = mark.center.x - UmlActivityFrameGeometry.BOLT_W / 2f
            val oy = mark.center.y - UmlActivityFrameGeometry.BOLT_H / 2f
            val path = pts.joinToString(" -- ") { "(${fmtCoord(ox + it.x)}pt, ${fmtCoord(-(oy + it.y))}pt)" }
            out.appendLine("${options.indent}\\fill[$BOLT_STYLE] $path -- cycle;")
        }
    }

    /** UML-0093: region names and the headers of structured nodes (`<<structured>>` and name); over the edges. */
    fun appendClusterHeaders(
        plan: UmlActivityFrameGeometry.Plan,
        options: LatexRenderOptions,
        out: StringBuilder,
    ) {
        val i = options.indent
        for (region in plan.regions) {
            if (region.labelLines.isEmpty()) continue
            val text = region.labelLines.joinToString("\\\\") { escapeLatex(stripControl(it)) }
            if (region.labelKnockout) {
                for (box in UmlActivityFrameGeometry.regionLabelLineRects(region)) {
                    out.appendLine(
                        "$i\\fill[white] (${fmtCoord(box.origin.x)}pt, ${fmtCoord(-box.origin.y)}pt) rectangle " +
                            "(${fmtCoord(box.origin.x + box.size.width)}pt, ${fmtCoord(-(box.origin.y + box.size.height))}pt);",
                    )
                }
            }
            val atEnd = region.labelAlign == UmlActivityFrameGeometry.HeaderAlign.END
            val anchor = if (atEnd) "north east" else "north west"
            val align = if (atEnd) "right" else "left"
            out.appendLine(
                "$i\\node[anchor=$anchor, align=$align, inner sep=0pt, font=\\sffamily\\scriptsize\\itshape, text=${gray(102)}] at " +
                    "(${fmtCoord(
                        UmlActivityFrameGeometry.regionLabelX(region),
                    )}pt, ${fmtCoord(-(region.rect.origin.y + 4f))}pt) {$text};",
            )
        }
        for (s in plan.structured) {
            // CENTER keeps the exact output before UML-0094 (byte-identical).
            val (anchor, align, cx) =
                when (s.labelAlign) {
                    UmlActivityFrameGeometry.HeaderAlign.CENTER ->
                        Triple("north", "center", s.rect.origin.x + s.rect.size.width / 2f)
                    UmlActivityFrameGeometry.HeaderAlign.START ->
                        Triple("north west", "left", UmlActivityFrameGeometry.structLabelX(s))
                    UmlActivityFrameGeometry.HeaderAlign.END ->
                        Triple("north east", "right", UmlActivityFrameGeometry.structLabelX(s))
                }
            if (s.labelKnockout) {
                for (box in UmlActivityFrameGeometry.structLabelLineRects(s)) {
                    out.appendLine(
                        "$i\\fill[fill=${gray(250)}] (${fmtCoord(box.origin.x)}pt, ${fmtCoord(-box.origin.y)}pt) rectangle " +
                            "(${fmtCoord(box.origin.x + box.size.width)}pt, ${fmtCoord(-(box.origin.y + box.size.height))}pt);",
                    )
                }
            }
            out.appendLine(
                "$i\\node[anchor=$anchor, align=$align, inner sep=0pt, font=\\sffamily\\scriptsize] at " +
                    "(${fmtCoord(
                        cx,
                    )}pt, ${fmtCoord(-(s.rect.origin.y + 3f))}pt) {\$\\ll\$ ${s.keyword.removeSurrounding("\u00AB", "\u00BB")} \$\\gg\$};",
            )
            out.appendLine(
                "$i\\node[anchor=$anchor, align=$align, inner sep=0pt, font=\\sffamily\\small\\bfseries] at " +
                    "(${fmtCoord(cx)}pt, ${fmtCoord(-(s.rect.origin.y + 16f))}pt) {${escapeLatex(stripControl(s.name))}};",
            )
        }
    }

    /**
     * Wave D7: section dividers (solid hairlines), section labels, sequence badges, frame pins and the loop-variable line of
     * the conditional, loop and sequence nodes; over the edges. Nothing is written for a diagram without such nodes.
     */
    fun appendControlDetails(
        plan: UmlActivityFrameGeometry.Plan,
        options: LatexRenderOptions,
        out: StringBuilder,
    ) {
        val i = options.indent
        for (s in plan.structured) {
            val c = s.control ?: continue
            if (c.varsLine.isNotEmpty()) {
                out.appendLine(
                    "$i\\node[anchor=north west, inner sep=0pt, font=\\sffamily\\tiny, text=${gray(85)}] at " +
                        "(${fmtCoord(s.rect.origin.x + UmlActivityFrameGeometry.STRUCT_LABEL_INSET)}pt, " +
                        "${fmtCoord(-(s.rect.origin.y + s.headerHeight - 11f))}pt) {${escapeLatex(stripControl(c.varsLine))}};",
                )
            }
            for (line in c.lines) {
                out.appendLine(
                    "$i\\draw[draw=${gray(85)}, line width=${fmtCoord(line.strokeWidth * 0.75f)}pt] " +
                        "(${fmtCoord(
                            line.from.x,
                        )}pt, ${fmtCoord(-line.from.y)}pt) -- (${fmtCoord(line.to.x)}pt, ${fmtCoord(-line.to.y)}pt);",
                )
            }
            for (label in c.labels) {
                out.appendLine(
                    "$i\\node[anchor=base west, inner sep=0pt, font=\\sffamily\\tiny\\itshape, text=${gray(85)}] at " +
                        "(${fmtCoord(label.origin.x)}pt, ${fmtCoord(-label.origin.y)}pt) {${escapeLatex(stripControl(label.text))}};",
                )
            }
            for (badge in c.badges) {
                out.appendLine(
                    "$i\\node[circle, draw=${gray(85)}, fill=white, inner sep=0pt, minimum size=" +
                        "${fmtCoord(2f * UmlActivityFrameGeometry.CONTROL_BADGE_RADIUS)}pt, font=\\sffamily\\tiny] at " +
                        "(${fmtCoord(badge.center.x)}pt, ${fmtCoord(-badge.center.y)}pt) {${badge.ordinal}};",
                )
            }
            for (pin in c.pins) {
                val r = pin.rect
                out.appendLine(
                    "$i\\draw[draw=${gray(85)}, fill=white, line width=0.4pt] (${fmtCoord(r.origin.x)}pt, ${fmtCoord(-r.origin.y)}pt) " +
                        "rectangle (${fmtCoord(r.origin.x + r.size.width)}pt, ${fmtCoord(-(r.origin.y + r.size.height))}pt);",
                )
            }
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
        partitionLine: String? = null,
    ) {
        if (partitionLine == null) {
            UmlClassLatexRenderer.renderFallback(
                nodeId = nodeId,
                layout = layout,
                options = options,
                out = out,
                label = stripControl(label),
            )
        } else {
            UmlClassLatexRenderer.renderActivityBox(
                nodeId = nodeId,
                layout = layout,
                options = options,
                out = out,
                label = label,
                partitionLine = partitionLine,
            )
        }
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
