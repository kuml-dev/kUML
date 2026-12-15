package dev.kuml.io.latex.uml

import dev.kuml.io.latex.LatexRenderOptions
import dev.kuml.io.latex.escapeLatex
import dev.kuml.io.latex.fmtCoord
import dev.kuml.io.latex.stripControl
import dev.kuml.io.latex.tikzId
import dev.kuml.layout.NodeId
import dev.kuml.layout.NodeLayout
import dev.kuml.layout.Point
import dev.kuml.layout.bridge.uml.UmlEventActionGeometry
import dev.kuml.uml.UmlActivityNode
import dev.kuml.uml.UmlActivityNodeKind

/**
 * UML conformance wave 79: the event actions in the LaTeX output, with the geometry of the SVG output
 * ([UmlEventActionGeometry]). A named, undrawn node spans the layout box so edges attach as before; the outline is
 * drawn over it: send signal as a convex pentagon, accept event with a notch on the left, accept time event as an
 * hourglass with the label below. Every text is control-stripped and escaped.
 */
internal object UmlEventActionLatex {
    private const val SHAPE_STYLE = "draw=black, fill=white, line width=0.6pt"

    fun render(
        node: UmlActivityNode,
        displayName: String,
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

        fun pt(p: Point): String = "(${fmtCoord(x + p.x)}pt, ${fmtCoord(-(y + p.y))}pt)"

        fun polygon(points: List<Point>) {
            out.appendLine("$i\\draw[$SHAPE_STYLE] ${points.joinToString(" -- ") { pt(it) }} -- cycle;")
        }
        out.appendLine(
            "$i\\node[draw=none, fill=none, anchor=north west, inner sep=0pt, " +
                "minimum width=${fmtCoord(w)}pt, minimum height=${fmtCoord(h)}pt] " +
                "(${tikzId(nodeId)}) at (${fmtCoord(x)}pt, ${fmtCoord(-y)}pt) {};",
        )
        if (node.kind == UmlActivityNodeKind.ACCEPT_TIME_EVENT) {
            val (upper, lower) = UmlEventActionGeometry.hourglass(w)
            polygon(upper)
            polygon(lower)
            UmlEventActionGeometry.timeLines(node).forEachIndexed { index, line ->
                out.appendLine(
                    "$i\\node[anchor=base, font=\\sffamily\\footnotesize, inner sep=0pt] at " +
                        "${pt(Point(x = w / 2f, y = UmlEventActionGeometry.timeBaseline(index)))} {${escapeLatex(stripControl(line))}};",
                )
            }
            return
        }
        val send = UmlEventActionGeometry.isSend(node.kind)
        polygon(UmlEventActionGeometry.signalOutline(w = w, h = h, send = send))
        val lines = UmlEventActionGeometry.signalLines(node = node, displayName = displayName)
        val nameCount = UmlEventActionGeometry.nameLineCount(displayName)
        val text =
            lines
                .mapIndexed { index, line ->
                    val escaped = escapeLatex(stripControl(line))
                    if (index < nameCount) "\\textbf{$escaped}" else escaped
                }.joinToString("\\\\")
        out.appendLine(
            "$i\\node[align=center, font=\\sffamily\\small, inner sep=0pt] at " +
                "${pt(Point(x = UmlEventActionGeometry.signalTextCentre(w = w, send = send), y = h / 2f))} {$text};",
        )
    }
}
