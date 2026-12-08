package dev.kuml.io.latex.uml

import dev.kuml.core.model.DiagramType
import dev.kuml.core.model.KumlDiagram
import dev.kuml.core.model.KumlElement
import dev.kuml.core.model.KumlMetaValue
import dev.kuml.core.model.layout.LayoutMetaKeys
import dev.kuml.io.latex.LatexRenderOptions
import dev.kuml.io.latex.fmtCoord
import dev.kuml.layout.LayoutResult
import dev.kuml.layout.Point
import dev.kuml.layout.Rect
import dev.kuml.layout.Size
import dev.kuml.layout.bridge.GeneralizationSetGeometry
import dev.kuml.layout.bridge.GeneralizationSetGeometry.SetMark
import dev.kuml.layout.bridge.GeneralizationSetGeometry.TextAnchor
import dev.kuml.uml.GeneralizationSets
import dev.kuml.uml.UmlGeneralization
import dev.kuml.uml.UmlPackage

/**
 * The generalization sets of a class diagram in TikZ (UML-0068): the dashed line across the members, the shared
 * triangle and the labels (name, constraint, powertype, own labels of generalizations).
 *
 * Planning and placing are [GeneralizationSetGeometry], the same code the SVG renderer uses, run on the routes
 * exactly as this renderer draws them. Known limit: the text width is estimated as in SVG (5.4 px per character),
 * a LaTeX sans-serif font is narrower, so a label can stand a few pt further from its line than in SVG.
 */
internal object UmlGeneralizationSetLatexRenderer {
    /** Room around the layout canvas that labels may use (the SVG renderer's default padding). */
    private const val CANVAS_PADDING_PT = 16f

    /** A prepared set plan: the plan itself and the generalizations whose own arrowhead is not drawn. */
    class Prepared(
        val plan: GeneralizationSetGeometry.SetRenderPlan,
        val suppressed: Set<String>,
    )

    /** `null` for everything but a class diagram with at least one set or one generalization label. */
    fun prepare(
        diagram: KumlDiagram,
        layoutResult: LayoutResult,
    ): Prepared? {
        if (diagram.type != DiagramType.CLASS) return null
        val sets = GeneralizationSets.setsOf(diagram.elements)
        val elements = flatten(diagram.elements)
        val hasLabel = elements.values.any { it is UmlGeneralization && GeneralizationSets.memberLabel(it) != null }
        if (sets.isEmpty() && !hasLabel) return null
        val plan =
            GeneralizationSetGeometry.plan(
                sets = sets,
                elements = elements,
                routes = layoutResult.edges.entries.associate { (id, route) -> id.value to route },
                diagramMergeEdges = (diagram.metadata[LayoutMetaKeys.MERGE_EDGES] as? KumlMetaValue.Flag)?.value ?: false,
            )
        return Prepared(plan = plan, suppressed = GeneralizationSetGeometry.suppressedArrowheads(plan))
    }

    /** Writes the marks of [prepared], after the edges (the shared triangle goes over the member lines). */
    fun emit(
        prepared: Prepared,
        layoutResult: LayoutResult,
        options: LatexRenderOptions,
        out: StringBuilder,
    ) {
        val canvas =
            Rect(
                origin = Point(x = -CANVAS_PADDING_PT, y = -CANVAS_PADDING_PT),
                size =
                    Size(
                        width = layoutResult.canvas.width + 2 * CANVAS_PADDING_PT,
                        height = layoutResult.canvas.height + 2 * CANVAS_PADDING_PT,
                    ),
            )
        val layout =
            GeneralizationSetGeometry.layout(
                plan = prepared.plan,
                nodeRects = layoutResult.nodes.values.map { it.bounds },
                placedLabelRects = emptyList(),
                canvas = canvas,
            )
        // The comment names the set by its number: the ID is user text and has no place in the TeX source.
        for ((index, block) in layout.sets.withIndex()) {
            if (block.marks.isEmpty()) continue
            out.appendLine("${options.indent}% generalization-set ${index + 1}")
            for (mark in block.marks) emit(mark = mark, options = options, out = out)
        }
        if (layout.standalone.isNotEmpty()) {
            out.appendLine("${options.indent}% generalization labels")
            for (label in layout.standalone) emit(mark = label, options = options, out = out)
        }
    }

    private fun emit(
        mark: SetMark,
        options: LatexRenderOptions,
        out: StringBuilder,
    ) {
        when (mark) {
            is SetMark.Label -> {
                val rect = mark.rect
                val (x, anchor, align) =
                    when (mark.anchor) {
                        TextAnchor.START -> Triple(rect.origin.x, "west", "left")
                        TextAnchor.MIDDLE -> Triple(rect.origin.x + rect.size.width / 2f, "center", "center")
                        TextAnchor.END -> Triple(rect.origin.x + rect.size.width, "east", "right")
                    }
                val y = rect.origin.y + rect.size.height / 2f
                val text = mark.lines.joinToString(separator = "\\\\") { UmlEdgeLabelLatexRenderer.esc(it) }
                out.appendLine(
                    "${options.indent}\\node[anchor=$anchor, align=$align, font=\\sffamily\\footnotesize, " +
                        "${UmlEdgeLabelLatexRenderer.EDGE_LABEL_BACKDROP}] at (${fmtCoord(x)}pt, ${fmtCoord(-y)}pt) {$text};",
                )
            }
            is SetMark.CrossLine ->
                out.appendLine(
                    "${options.indent}\\draw[kuml-genset-crossline] " + mark.points.joinToString(" -- ") { pt(it) } + ";",
                )
            is SetMark.SharedHead ->
                out.appendLine("${options.indent}\\draw[kuml-generalization] ${pt(mark.base)} -- ${pt(mark.tip)};")
        }
    }

    private fun pt(p: Point): String = "(${fmtCoord(p.x)}pt, ${fmtCoord(-p.y)}pt)"

    /** The elements of the diagram by ID, including the members of packages. */
    private fun flatten(elements: List<KumlElement>): Map<String, KumlElement> {
        val result = linkedMapOf<String, KumlElement>()
        val pending = ArrayDeque(elements)
        while (pending.isNotEmpty()) {
            val element = pending.removeFirst()
            if (element.id !in result) result[element.id] = element
            if (element is UmlPackage) pending.addAll(element.members)
        }
        return result
    }
}
