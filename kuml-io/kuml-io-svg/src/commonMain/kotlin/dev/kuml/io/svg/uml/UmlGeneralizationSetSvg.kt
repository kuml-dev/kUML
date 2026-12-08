package dev.kuml.io.svg.uml

import dev.kuml.core.model.KumlElement
import dev.kuml.io.svg.ArrowStyle
import dev.kuml.io.svg.SvgBuilder
import dev.kuml.io.svg.fmt2
import dev.kuml.io.svg.renderInlineArrow
import dev.kuml.layout.EdgeRoute
import dev.kuml.layout.Rect
import dev.kuml.layout.bridge.GeneralizationSetGeometry
import dev.kuml.layout.bridge.GeneralizationSetGeometry.SetMark
import dev.kuml.layout.bridge.GeneralizationSetGeometry.TextAnchor
import dev.kuml.renderer.theme.core.KumlTheme
import dev.kuml.uml.UmlGeneralizationSet

/**
 * Draws the generalization sets of a class diagram (UML-0001, UML-0002) on top of the already drawn edges.
 *
 * The planning and placing (which set gets a shared head or a dashed line across its members, where every label
 * stands) is [GeneralizationSetGeometry], shared with the LaTeX renderer; this object only turns its marks into SVG.
 */
internal object UmlGeneralizationSetSvg {
    internal typealias SetRenderPlan = GeneralizationSetGeometry.SetRenderPlan

    /** Members whose own triangle is not drawn, because their shared set draws one for all of them. */
    fun suppressedArrowheads(plan: SetRenderPlan): Set<String> = GeneralizationSetGeometry.suppressedArrowheads(plan)

    /** @param routes the routes as drawn (canvas padding applied), by edge ID. */
    fun plan(
        sets: List<UmlGeneralizationSet>,
        elements: Map<String, KumlElement>,
        routes: Map<String, EdgeRoute>,
        diagramMergeEdges: Boolean,
    ): SetRenderPlan =
        GeneralizationSetGeometry.plan(
            sets = sets,
            elements = elements,
            routes = routes,
            diagramMergeEdges = diagramMergeEdges,
        )

    fun render(
        plan: SetRenderPlan,
        nodeRects: List<Rect>,
        placedLabelRects: List<Rect>,
        canvas: Rect,
        theme: KumlTheme,
        builder: SvgBuilder,
    ) {
        val layout =
            GeneralizationSetGeometry.layout(
                plan = plan,
                nodeRects = nodeRects,
                placedLabelRects = placedLabelRects,
                canvas = canvas,
            )
        for (block in layout.sets) {
            builder.tag(name = "g", attrs = mapOf("id" to block.setId, "class" to "kuml-generalization-set")) {
                for (mark in block.marks) draw(mark = mark, theme = theme, builder = this)
            }
        }
        if (layout.standalone.isNotEmpty()) {
            builder.tag(name = "g", attrs = mapOf("class" to "kuml-generalization-labels")) {
                for (label in layout.standalone) draw(mark = label, theme = theme, builder = this)
            }
        }
    }

    private fun draw(
        mark: SetMark,
        theme: KumlTheme,
        builder: SvgBuilder,
    ) {
        when (mark) {
            is SetMark.Label -> drawLabel(mark = mark, theme = theme, builder = builder)
            is SetMark.CrossLine ->
                builder.tag(
                    name = "polyline",
                    attrs =
                        mapOf(
                            "points" to mark.points.joinToString(" ") { "${fmt2(it.x)},${fmt2(it.y)}" },
                            "class" to "kuml-edge",
                            "stroke-dasharray" to "6 4",
                        ),
                )
            is SetMark.SharedHead ->
                renderInlineArrow(from = mark.from, tip = mark.tip, style = ArrowStyle.TRIANGLE, theme = theme, builder = builder)
        }
    }

    private fun drawLabel(
        mark: SetMark.Label,
        theme: KumlTheme,
        builder: SvgBuilder,
    ) {
        val rect = mark.rect
        val halo = GeneralizationSetGeometry.HALO_PX
        val (textX, textAnchor) =
            when (mark.anchor) {
                TextAnchor.START -> rect.origin.x to "start"
                TextAnchor.MIDDLE -> rect.origin.x + rect.size.width / 2f to "middle"
                TextAnchor.END -> rect.origin.x + rect.size.width to "end"
            }
        builder.tag(
            name = "rect",
            attrs =
                mapOf(
                    "class" to "kuml-generalization-set-label",
                    "x" to fmt2(rect.origin.x - halo),
                    "y" to fmt2(rect.origin.y - halo),
                    "width" to fmt2(rect.size.width + 2 * halo),
                    "height" to fmt2(rect.size.height + 2 * halo),
                    "style" to "fill:${theme.colors.background.toHex()};stroke:none;",
                ),
        )
        mark.lines.forEachIndexed { i, line ->
            builder.tag(
                name = "text",
                attrs =
                    mapOf(
                        "class" to "kuml-edge-label",
                        "x" to fmt2(textX),
                        "y" to fmt2(rect.origin.y + GeneralizationSetGeometry.BASELINE_PX + i * GeneralizationSetGeometry.LINE_PX),
                        "text-anchor" to textAnchor,
                    ),
            ) { text(line) }
        }
    }
}
