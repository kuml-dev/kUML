package dev.kuml.io.latex.uml

import dev.kuml.io.latex.LatexRenderOptions
import dev.kuml.io.latex.escapeLatex
import dev.kuml.io.latex.fmtCoord
import dev.kuml.io.latex.stripControl
import dev.kuml.io.latex.tikzId
import dev.kuml.layout.NodeId
import dev.kuml.layout.NodeLayout
import dev.kuml.layout.bridge.uml.UmlSimpleActionGeometry
import dev.kuml.uml.UmlActivity
import dev.kuml.uml.UmlActivityNode
import dev.kuml.uml.UmlPin
import dev.kuml.uml.UmlPinDirection

/**
 * Wave D3: the six simple actions in the LaTeX output, with the lines of the SVG output ([UmlSimpleActionGeometry]):
 * a rounded rectangle, the keyword (guillemets through [escapeLatex]) in the top band, the title, the body lines and
 * the pins as squares on the left (input) and right (output) edge. Every text is control-stripped and escaped, so a
 * payload such as `\input{x}` is printed, never executed.
 */
internal object UmlSimpleActionLatex {
    private const val SHAPE_STYLE = "draw=black, fill=white, line width=0.6pt"

    fun render(
        node: UmlActivityNode,
        activitiesById: Map<String, UmlActivity>,
        nodeId: NodeId,
        layout: NodeLayout,
        options: LatexRenderOptions,
        out: StringBuilder,
    ) {
        val i = options.indent
        val x = layout.bounds.origin.x
        val y = layout.bounds.origin.y
        val w = layout.bounds.size.width
        val h = layout.bounds.size.height
        val band = UmlSimpleActionGeometry.KEYWORD_BAND
        val titles = UmlSimpleActionGeometry.titleLines(node = node, activitiesById = activitiesById)
        val body = titles.drop(1) + listOfNotNull(UmlSimpleActionGeometry.flagLine(node))
        val centreX = x + w / 2f

        fun text(raw: String): String = escapeLatex(stripControl(raw))
        out.appendLine(
            "$i\\node[$SHAPE_STYLE, rounded corners=12pt, anchor=north west, inner sep=0pt, " +
                "minimum width=${fmtCoord(w)}pt, minimum height=${fmtCoord(h)}pt] " +
                "(${tikzId(nodeId)}) at (${fmtCoord(x)}pt, ${fmtCoord(-y)}pt) {};",
        )
        out.appendLine(
            "$i\\node[anchor=base, font=\\sffamily\\footnotesize\\itshape, inner sep=0pt] at " +
                "(${fmtCoord(centreX)}pt, ${fmtCoord(-(y + UmlSimpleActionGeometry.KEYWORD_BASELINE))}pt) " +
                "{${text(UmlSimpleActionGeometry.keyword(node.kind))}};",
        )
        val rows = 1 + body.size
        val line = UmlSimpleActionGeometry.EXTRA_LINE
        val first = y + band + (h - band) / 2f + 5f - (rows - 1) * line / 2f
        out.appendLine(
            "$i\\node[anchor=base, font=\\sffamily\\small\\bfseries, inner sep=0pt] at " +
                "(${fmtCoord(centreX)}pt, ${fmtCoord(-first)}pt) {${text(titles.first())}};",
        )
        body.forEachIndexed { index, s ->
            out.appendLine(
                "$i\\node[anchor=base, font=\\sffamily\\footnotesize, inner sep=0pt] at " +
                    "(${fmtCoord(centreX)}pt, ${fmtCoord(-(first + (index + 1) * line))}pt) {${text(s)}};",
            )
        }
        val half = UmlPin.SIZE / 2f
        val capped = node.pins.take(UmlPin.MAX_PER_ACTION)
        for (direction in UmlPinDirection.entries) {
            val side = capped.filter { it.direction == direction }
            val isInput = direction == UmlPinDirection.IN
            val pad = UmlPin.EDGE_PAD
            val step = if (side.size <= 1) 0f else (h - 2f * pad) / (side.size - 1)
            side.forEachIndexed { index, pin ->
                val cy = y + if (side.size == 1) h / 2f else pad + step * index
                val cx = if (isInput) x else x + w
                out.appendLine(
                    "$i\\draw[$SHAPE_STYLE] (${fmtCoord(cx - half)}pt, ${fmtCoord(-(cy - half))}pt) rectangle " +
                        "(${fmtCoord(cx + half)}pt, ${fmtCoord(-(cy + half))}pt);",
                )
                val labelX = if (isInput) cx + half + 3f else cx - half - 3f
                out.appendLine(
                    "$i\\node[anchor=${if (isInput) "west" else "east"}, inner sep=0pt, font=\\scriptsize] " +
                        "at (${fmtCoord(labelX)}pt, ${fmtCoord(-cy)}pt) {${text(pin.displayLabel())}};",
                )
            }
        }
    }
}
