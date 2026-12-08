package dev.kuml.io.latex.uml

import dev.kuml.core.model.DiagramType
import dev.kuml.core.model.KumlDiagram
import dev.kuml.io.latex.LatexRenderOptions
import dev.kuml.io.latex.escapeLatex
import dev.kuml.io.latex.fmtCoord
import dev.kuml.io.latex.stripControl
import dev.kuml.layout.EdgeRoute
import dev.kuml.layout.LayoutResult
import dev.kuml.layout.Point

/**
 * UML-0070: the diagram frame of a UML class or object diagram — a sharp-cornered rectangle around everything the
 * layout contains, with the name tab (a pentagon with the lower right corner cut) at the top left corner, inside the
 * frame. Only drawn on request ([LatexRenderOptions.frame]); other diagram types are left alone.
 *
 * The heading is the one of the SVG output, `<type>: <name>`, so both formats show the same text.
 */
internal object UmlDiagramFrameLatex {
    internal const val MARGIN_PT = 16f
    internal const val TAB_HEIGHT_PT = 18f
    internal const val TAB_CUT_PT = 6f
    private const val TAB_CHAR_PT = 6.6f
    private const val TAB_TEXT_PAD_PT = 10f

    /** The heading in the SVG output (`class: Name`), or null for a diagram type that gets no frame here. */
    fun heading(diagram: KumlDiagram): String? {
        val type =
            when (diagram.type) {
                DiagramType.CLASS -> "class"
                DiagramType.OBJECT -> "object"
                else -> return null
            }
        if (diagram.name.isBlank()) return null
        return "$type: ${diagram.name}"
    }

    fun append(
        diagram: KumlDiagram,
        layoutResult: LayoutResult,
        options: LatexRenderOptions,
        out: StringBuilder,
    ) {
        if (!options.frame) return
        val heading = heading(diagram) ?: return
        val box = boundingBox(layoutResult) ?: return
        val left = box[0] - MARGIN_PT
        val right = box[2] + MARGIN_PT
        val bottom = box[3] + MARGIN_PT
        val top = box[1] - MARGIN_PT - TAB_HEIGHT_PT
        val tabW = heading.length * TAB_CHAR_PT + TAB_TEXT_PAD_PT
        val i = options.indent
        out.appendLine(
            "$i\\draw[line width=0.6pt] (${fmtCoord(left)}pt, ${fmtCoord(-top)}pt) rectangle " +
                "(${fmtCoord(maxOf(right, left + tabW + TAB_CUT_PT))}pt, ${fmtCoord(-bottom)}pt);",
        )
        val tabBottom = top + TAB_HEIGHT_PT
        out.appendLine(
            "$i\\draw[line width=0.6pt] (${fmtCoord(left)}pt, ${fmtCoord(-tabBottom)}pt) -- " +
                "(${fmtCoord(left + tabW - TAB_CUT_PT)}pt, ${fmtCoord(-tabBottom)}pt) -- " +
                "(${fmtCoord(left + tabW)}pt, ${fmtCoord(-(tabBottom - TAB_CUT_PT))}pt) -- " +
                "(${fmtCoord(left + tabW)}pt, ${fmtCoord(-top)}pt);",
        )
        out.appendLine(
            "$i\\node[anchor=west, font=\\sffamily\\small, inner sep=0pt] " +
                "at (${fmtCoord(left + TAB_TEXT_PAD_PT / 2f)}pt, ${fmtCoord(-(top + TAB_HEIGHT_PT / 2f))}pt) " +
                "{${escapeLatex(stripControl(heading))}};",
        )
    }

    /** (minX, minY, maxX, maxY) over nodes, groups and every point of every edge route, in layout coordinates. */
    internal fun boundingBox(layoutResult: LayoutResult): FloatArray? {
        val points = ArrayList<Point>()
        for (node in layoutResult.nodes.values) {
            addRect(
                into = points,
                origin = node.bounds.origin,
                w = node.bounds.size.width,
                h = node.bounds.size.height,
            )
        }
        for (group in layoutResult.groups.values) {
            addRect(
                into = points,
                origin = group.bounds.origin,
                w = group.bounds.size.width,
                h = group.bounds.size.height,
            )
        }
        for (route in layoutResult.edges.values) {
            points += route.source
            points += route.target
            when (route) {
                is EdgeRoute.OrthogonalRounded -> points += route.waypoints
                is EdgeRoute.TreeRounded -> points += route.waypoints
                is EdgeRoute.Bezier -> points += route.controlPoints
                is EdgeRoute.Direct -> Unit
            }
        }
        if (points.isEmpty()) return null
        return floatArrayOf(points.minOf { it.x }, points.minOf { it.y }, points.maxOf { it.x }, points.maxOf { it.y })
    }

    private fun addRect(
        into: MutableList<Point>,
        origin: Point,
        w: Float,
        h: Float,
    ) {
        into += origin
        into += Point(x = origin.x + w, y = origin.y + h)
    }
}
