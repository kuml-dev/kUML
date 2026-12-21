package dev.kuml.io.latex.uml

import dev.kuml.io.latex.LatexRenderOptions
import dev.kuml.io.latex.escapeLatex
import dev.kuml.io.latex.fmtCoord
import dev.kuml.io.latex.stripControl
import dev.kuml.io.latex.tikzId
import dev.kuml.layout.EdgeRoute
import dev.kuml.layout.NodeId
import dev.kuml.layout.NodeLayout
import dev.kuml.layout.Point
import dev.kuml.layout.bridge.uml.UmlDataStoreGeometry
import dev.kuml.layout.bridge.uml.UmlExceptionHandlerGeometry
import dev.kuml.uml.UmlActivityNode
import dev.kuml.uml.UmlExceptionHandler

/**
 * Wave D1: data store nodes and exception handlers in the LaTeX output, with the geometry of the SVG output
 * ([UmlDataStoreGeometry], [UmlExceptionHandlerGeometry]). Every text is control-stripped and escaped.
 * The handler runs along the layout route (it ends at the border of the handler body; the exception input pin is not
 * drawn in LaTeX).
 */
internal object UmlDataStoreHandlerLatex {
    private const val LINE_STYLE = "draw=black, line width=0.6pt"

    fun renderDataStore(
        node: UmlActivityNode,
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
        val text =
            "{\\sffamily\\scriptsize\\itshape ${UmlDataStoreGeometry.STEREOTYPE}}\\\\[2pt]" +
                "\\textbf{${escapeLatex(stripControl(node.name))}}"
        out.appendLine(
            "$i\\node[draw=black, fill=white, line width=0.6pt, anchor=north west, inner sep=0pt, align=center, " +
                "font=\\sffamily\\small, minimum width=${fmtCoord(w)}pt, minimum height=${fmtCoord(h)}pt] " +
                "(${tikzId(nodeId)}) at (${fmtCoord(x)}pt, ${fmtCoord(-y)}pt) {$text};",
        )
    }

    /** Draws [handler] along [route]: zigzag on the longest segment, open arrowhead at the end, label next to the line. */
    fun renderHandler(
        handler: UmlExceptionHandler,
        route: EdgeRoute,
        options: LatexRenderOptions,
        out: StringBuilder,
    ) {
        val i = options.indent
        val base =
            when (route) {
                is EdgeRoute.Direct -> listOf(route.source, route.target)
                is EdgeRoute.OrthogonalRounded -> listOf(route.source) + route.waypoints + listOf(route.target)
                is EdgeRoute.TreeRounded -> listOf(route.source) + route.waypoints + listOf(route.target)
                is EdgeRoute.Bezier -> listOf(route.source, route.target)
            }
        if (base.size < 2) return

        fun pt(p: Point): String = "(${fmtCoord(p.x)}pt, ${fmtCoord(-p.y)}pt)"
        val pts = UmlExceptionHandlerGeometry.zigzag(base)
        out.appendLine("$i\\draw[$LINE_STYLE] ${pts.joinToString(" -- ") { pt(it) }};")
        UmlExceptionHandlerGeometry.arrowArms(from = pts[pts.size - 2], tip = pts.last())?.let { (a, b) ->
            out.appendLine("$i\\draw[$LINE_STYLE] ${pt(a)} -- ${pt(pts.last())} -- ${pt(b)};")
        }
        UmlExceptionHandlerGeometry.labelAnchor(base)?.let { anchor ->
            val where = if (anchor.horizontal) "anchor=south" else "anchor=west"
            out.appendLine(
                "$i\\node[$where, font=\\sffamily\\scriptsize, inner sep=0pt] at ${pt(anchor.point)} " +
                    "{${escapeLatex(stripControl(UmlExceptionHandlerGeometry.label(handler)))}};",
            )
        }
    }
}
