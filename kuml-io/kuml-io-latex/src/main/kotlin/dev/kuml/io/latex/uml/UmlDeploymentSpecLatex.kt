package dev.kuml.io.latex.uml

import dev.kuml.io.latex.LatexRenderOptions
import dev.kuml.io.latex.escapeLatex
import dev.kuml.io.latex.fmtCoord
import dev.kuml.io.latex.stripControl
import dev.kuml.io.latex.tikzId
import dev.kuml.layout.NodeId
import dev.kuml.layout.NodeLayout
import dev.kuml.layout.bridge.uml.UmlDeploymentSpecGeometry
import dev.kuml.uml.UmlDeploymentSpecification
import dev.kuml.uml.compartmentLines

/**
 * Wave D2: a deployment specification in the LaTeX output, with the geometry of the SVG output
 * ([UmlDeploymentSpecGeometry]): rectangle, keyword, name, divider and the property lines left aligned.
 * Every text is control-stripped and escaped.
 */
internal object UmlDeploymentSpecLatex {
    fun render(
        spec: UmlDeploymentSpecification,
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
        val id = tikzId(nodeId)
        out.appendLine(
            "$i\\node[draw=black, fill=white, line width=0.6pt, anchor=north west, inner sep=0pt, " +
                "minimum width=${fmtCoord(w)}pt, minimum height=${fmtCoord(h)}pt] ($id) at (${fmtCoord(x)}pt, ${fmtCoord(-y)}pt) {};",
        )

        fun at(
            dy: Float,
            dx: Float,
        ) = "(${fmtCoord(x + dx)}pt, ${fmtCoord(-(y + dy))}pt)"
        out.appendLine(
            "$i\\node[font=\\sffamily\\scriptsize\\itshape, anchor=base] at ${at(dy = UmlDeploymentSpecGeometry.KEYWORD_Y, dx = w / 2f)} " +
                "{${escapeLatex(stripControl(UmlDeploymentSpecification.KEYWORD))}};",
        )
        out.appendLine(
            "$i\\node[font=\\sffamily\\small\\bfseries, anchor=base] at ${at(dy = UmlDeploymentSpecGeometry.NAME_Y, dx = w / 2f)} " +
                "{${escapeLatex(stripControl(spec.name))}};",
        )
        val lines = spec.compartmentLines()
        if (lines.isEmpty()) return
        val dividerY = y + UmlDeploymentSpecGeometry.DIVIDER_Y
        out.appendLine(
            "$i\\draw[draw=black, line width=0.4pt] (${fmtCoord(
                x,
            )}pt, ${fmtCoord(-dividerY)}pt) -- (${fmtCoord(x + w)}pt, ${fmtCoord(-dividerY)}pt);",
        )
        lines.forEachIndexed { index, line ->
            out.appendLine(
                "$i\\node[font=\\sffamily\\scriptsize, anchor=base west] at " +
                    "${at(dy = UmlDeploymentSpecGeometry.lineY(index), dx = UmlDeploymentSpecGeometry.TEXT_INSET)} " +
                    "{${escapeLatex(stripControl(line))}};",
            )
        }
    }
}
