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

/**
 * UML-0079: the activity frame with its parameter nodes in the LaTeX output. The geometry is the one of the SVG output
 * ([UmlActivityFrameGeometry]); only the drawing differs. Pins are not drawn in LaTeX, so the frame fit does not look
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
        return UmlActivityFrameGeometry.fitAuto(layout = layout, elements = diagram.elements, padding = 0f, frameInsetPx = 0f)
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

    /** The style, written once and only when the diagram has a call behavior action (other output stays byte-identical). */
    fun appendStyle(
        out: StringBuilder,
        indent: String,
    ) {
        out.appendLine("$indent% kUML call behavior action style")
        out.appendLine("$indent\\tikzset{$RAKE_STYLE/.style={draw=black, line width=0.6pt}}")
    }

    fun render(
        label: String,
        nodeId: NodeId,
        layout: NodeLayout,
        options: LatexRenderOptions,
        out: StringBuilder,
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
    }
}
