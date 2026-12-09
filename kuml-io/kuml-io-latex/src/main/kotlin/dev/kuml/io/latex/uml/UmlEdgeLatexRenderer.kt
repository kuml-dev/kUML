package dev.kuml.io.latex.uml

import dev.kuml.io.latex.LatexRenderOptions
import dev.kuml.io.latex.fmtCoord
import dev.kuml.io.latex.normalizePolyline
import dev.kuml.layout.EdgeRoute
import dev.kuml.layout.Point
import dev.kuml.uml.AggregationKind
import dev.kuml.uml.UmlNavigability

/**
 * Emits the TikZ source for a single edge route.
 *
 * The MVP supports all four [EdgeRoute] variants:
 *  - [EdgeRoute.Direct] → `\draw … -- (target);`
 *  - [EdgeRoute.OrthogonalRounded] / [EdgeRoute.TreeRounded]
 *    → `\draw … -- (wp1) -- (wp2) -- … -- (target);` with a `rounded
 *      corners=…` style applied at the picture level.
 *  - [EdgeRoute.Bezier] → `\draw … .. controls (c1) and (c2) .. (target);`
 *
 * Arrow heads come from the picked [Style] — pre-configured in the
 * picture-level `\tikzset{…}` block by [`KumlLatexRenderer`][dev.kuml.io.latex.KumlLatexRenderer].
 *
 * Coordinate flip: every Y is negated on emission so the layout's pixel-y-down
 * convention lines up with TikZ' y-up.
 */
internal object UmlEdgeLatexRenderer {
    enum class Style(
        internal val tikzStyle: String,
    ) {
        ASSOCIATION("kuml-association"),
        GENERALIZATION("kuml-generalization"),

        /** A generalization of a set whose shared triangle is drawn separately (UML-0068): a bare solid line. */
        GENERALIZATION_NOTIP("kuml-generalization-notip"),
        REALIZATION("kuml-realization"),
        DEPENDENCY("kuml-dependency"),

        /** Substitution (UML-0072): dashed with the open arrowhead, as in the SVG output. */
        SUBSTITUTION("kuml-substitution"),
        PLAIN("kuml-edge-plain"),

        /** A link of an object diagram (UML-0073): a bare solid line, as in the SVG output. */
        LINK("kuml-edge-link"),
        BIDIRECTIONAL("kuml-edge-bidi"),

        /** Anchor line of a note; the style is defined in the note `\tikzset` block only. */
        NOTE_ANCHOR("kuml-note-anchor"),
    }

    /** Width in pt of the open arrowhead and of the diamonds. */
    internal const val TIP_WIDTH_PT = 10

    /** Length in pt of the diamond tips. */
    internal const val DIAMOND_LENGTH_PT = 16

    /** Length in pt of the open arrowhead. */
    internal const val OPEN_HEAD_LENGTH_PT = 12

    /** Open (hollow) diamond for shared aggregation, drawn at the source end. */
    internal const val DIAMOND_OPEN = "Diamond[open, length=${DIAMOND_LENGTH_PT}pt, width=${TIP_WIDTH_PT}pt]"

    /** Filled diamond for composition, drawn at the source end. */
    internal const val DIAMOND_FILLED = "Diamond[length=${DIAMOND_LENGTH_PT}pt, width=${TIP_WIDTH_PT}pt]"

    /** Open arrowhead (chevron) marking the single navigable end. */
    internal const val OPEN_HEAD = "Straight Barb[length=${OPEN_HEAD_LENGTH_PT}pt, width=${TIP_WIDTH_PT}pt]"

    /** Diameter in pt of the association-end ownership dot. */
    internal const val OWNED_DOT_LENGTH_PT = 6

    /** Space in pt between the ownership dot and a neighbouring tip on the same end. */
    internal const val OWNED_DOT_GAP_PT = 2

    /** Filled ownership dot (UML 2.5.1), drawn at the end owned by the opposite classifier. */
    internal const val OWNED_DOT = "Circle[length=${OWNED_DOT_LENGTH_PT}pt, width=${OWNED_DOT_LENGTH_PT}pt]"

    /**
     * Half the width of what is drawn at [end] across the line: the open head and the diamonds are
     * [TIP_WIDTH_PT] wide, the ownership dot [OWNED_DOT_LENGTH_PT]; a bare end with the dot is only the dot.
     */
    internal fun endHalfWidth(
        end: UmlLineEnd,
        owned: Boolean,
    ): Float =
        when (end) {
            UmlLineEnd.NONE -> if (owned) OWNED_DOT_LENGTH_PT / 2f else 0f
            UmlLineEnd.OPEN_HEAD, UmlLineEnd.DIAMOND, UmlLineEnd.DIAMOND_AND_OPEN_HEAD -> TIP_WIDTH_PT / 2f
        }

    /** Length along the line of [end], including the ownership dot and its gap when [owned]. */
    fun endLength(
        end: UmlLineEnd,
        owned: Boolean,
    ): Float {
        if (!owned) return end.lengthPt
        val gaps =
            when (end) {
                UmlLineEnd.NONE -> 0
                UmlLineEnd.OPEN_HEAD, UmlLineEnd.DIAMOND -> 1
                UmlLineEnd.DIAMOND_AND_OPEN_HEAD -> 2
            }
        return end.lengthPt + OWNED_DOT_LENGTH_PT + gaps * OWNED_DOT_GAP_PT
    }

    /** What is drawn at one end of an association line, with the length it occupies along the line. */
    internal enum class UmlLineEnd(
        val lengthPt: Float,
    ) {
        NONE(0f),
        OPEN_HEAD(OPEN_HEAD_LENGTH_PT.toFloat()),
        DIAMOND(DIAMOND_LENGTH_PT.toFloat()),

        /** A diamond followed by an open head, both at the source end (`{diamond OPEN}-`). */
        DIAMOND_AND_OPEN_HEAD((DIAMOND_LENGTH_PT + OPEN_HEAD_LENGTH_PT).toFloat()),
    }

    /**
     * The tips at (source, target) for an association; mirrors [edgeEndsOverride] and is kept
     * consistent with it by a test.
     */
    fun lineEnds(
        aggregation: AggregationKind,
        navigability: UmlNavigability,
    ): Pair<UmlLineEnd, UmlLineEnd> {
        val diamond = aggregation != AggregationKind.NONE
        return when (navigability) {
            UmlNavigability.BOTH, UmlNavigability.NEITHER ->
                (if (diamond) UmlLineEnd.DIAMOND else UmlLineEnd.NONE) to UmlLineEnd.NONE
            UmlNavigability.TARGET_ONLY ->
                (if (diamond) UmlLineEnd.DIAMOND else UmlLineEnd.NONE) to UmlLineEnd.OPEN_HEAD
            UmlNavigability.SOURCE_ONLY ->
                (if (diamond) UmlLineEnd.DIAMOND_AND_OPEN_HEAD else UmlLineEnd.OPEN_HEAD) to UmlLineEnd.NONE
        }
    }

    /**
     * Arrow-option override for an association. The style `kuml-association` carries a
     * stealth head, so the plain association ([AggregationKind.NONE] with both or neither
     * end navigable) must override it with `-` to be a bare line, as in the SVG output.
     *
     * Diamonds sit at the source end (the aggregate or composite), matching the SVG renderer;
     * the open arrowhead sits at the one navigable end. An ownership dot ([sourceOwned] / [targetOwned])
     * sits between them: from the node border diamond, dot, arrowhead.
     */
    fun edgeEndsOverride(
        aggregation: AggregationKind,
        navigability: UmlNavigability,
        sourceOwned: Boolean = false,
        targetOwned: Boolean = false,
    ): String {
        val diamond =
            when (aggregation) {
                AggregationKind.NONE -> null
                AggregationKind.SHARED -> DIAMOND_OPEN
                AggregationKind.COMPOSITE -> DIAMOND_FILLED
            }
        // Both lists are in TikZ writing order: at the start the first tip is outermost, at the end the last one.
        val start =
            listOfNotNull(
                diamond,
                OWNED_DOT.takeIf { sourceOwned },
                OPEN_HEAD.takeIf { navigability == UmlNavigability.SOURCE_ONLY },
            )
        val end =
            listOfNotNull(
                OPEN_HEAD.takeIf { navigability == UmlNavigability.TARGET_ONLY },
                OWNED_DOT.takeIf { targetOwned },
            )
        return "${tips(start)}-${tips(end)}"
    }

    /** `{a b}`, with a gap on both sides of an ownership dot; empty for no tips. */
    private fun tips(parts: List<String>): String {
        if (parts.isEmpty()) return ""
        return parts
            .mapIndexed { i, tip ->
                val next = parts.getOrNull(i + 1)
                if (next != null && (tip == OWNED_DOT || next == OWNED_DOT)) {
                    tip.removeSuffix("]") + ", sep=${OWNED_DOT_GAP_PT}pt]"
                } else {
                    tip
                }
            }.joinToString(separator = " ", prefix = "{", postfix = "}")
    }

    fun render(
        route: EdgeRoute,
        style: Style,
        options: LatexRenderOptions,
        out: StringBuilder,
        arrowOverride: String? = null,
        startMarkLenPt: Float = 0f,
        endMarkLenPt: Float = 0f,
    ) {
        val styleAttr = if (arrowOverride == null) style.tikzStyle else "${style.tikzStyle}, $arrowOverride"
        when (route) {
            is EdgeRoute.Direct -> renderDirect(route = route, styleAttr = styleAttr, options = options, out = out)
            is EdgeRoute.OrthogonalRounded ->
                renderPolyline(
                    source = route.source,
                    target = route.target,
                    waypoints = route.waypoints,
                    cornerRadiusPx = route.cornerRadiusPx,
                    startMarkLenPt = startMarkLenPt,
                    endMarkLenPt = endMarkLenPt,
                    styleAttr = styleAttr,
                    options = options,
                    out = out,
                )
            is EdgeRoute.TreeRounded ->
                renderPolyline(
                    source = route.source,
                    target = route.target,
                    waypoints = route.waypoints,
                    cornerRadiusPx = route.cornerRadiusPx,
                    startMarkLenPt = startMarkLenPt,
                    endMarkLenPt = endMarkLenPt,
                    styleAttr = styleAttr,
                    options = options,
                    out = out,
                )
            is EdgeRoute.Bezier -> renderBezier(route = route, styleAttr = styleAttr, options = options, out = out)
        }
    }

    private fun renderDirect(
        route: EdgeRoute.Direct,
        styleAttr: String,
        options: LatexRenderOptions,
        out: StringBuilder,
    ) {
        out.appendLine(
            "${options.indent}\\draw[$styleAttr] ${pt(route.source)} -- ${pt(route.target)};",
        )
    }

    private fun renderPolyline(
        source: Point,
        target: Point,
        waypoints: List<Point>,
        cornerRadiusPx: Float,
        startMarkLenPt: Float,
        endMarkLenPt: Float,
        styleAttr: String,
        options: LatexRenderOptions,
        out: StringBuilder,
    ) {
        // UML-0071: duplicate and collinear points are removed; without them `rounded corners` bends the line and the tip.
        val pts = normalizePolyline(pts = listOf(source) + waypoints + target)
        if (pts.size <= 2) {
            renderDirect(
                route = EdgeRoute.Direct(source = pts.first(), target = pts.last()),
                styleAttr = styleAttr,
                options = options,
                out = out,
            )
            return
        }
        val radius =
            effectiveCornerRadius(pts = pts, requested = cornerRadiusPx, startMarkLenPt = startMarkLenPt, endMarkLenPt = endMarkLenPt)
        val cornerOpt = if (radius > 0f) ", rounded corners=${fmtCoord(radius)}pt" else ""
        val segments = pts.joinToString(separator = " -- ") { pt(it) }
        out.appendLine("${options.indent}\\draw[$styleAttr$cornerOpt] $segments;")
    }

    /**
     * The corner radius, limited so that the rounding never eats into a tip: at most half the shortest segment, and on
     * the first and last segment at most what is left behind the tip (minus 1 pt). Zero or less means no rounding.
     */
    internal fun effectiveCornerRadius(
        pts: List<Point>,
        requested: Float,
        startMarkLenPt: Float,
        endMarkLenPt: Float,
    ): Float {
        if (requested <= 0f || pts.size < 3) return 0f
        val lengths = pts.zipWithNext { a, b -> kotlin.math.hypot(b.x - a.x, b.y - a.y) }
        var r = minOf(requested, 0.5f * lengths.min())
        r = minOf(r, lengths.first() - startMarkLenPt - 1f)
        r = minOf(r, lengths.last() - endMarkLenPt - 1f)
        return maxOf(r, 0f)
    }

    private fun renderBezier(
        route: EdgeRoute.Bezier,
        styleAttr: String,
        options: LatexRenderOptions,
        out: StringBuilder,
    ) {
        // TikZ Bézier syntax: `(a) .. controls (c1) and (c2) .. (b)` — needs
        // exactly two control points. Pad with the endpoint if the layout
        // engine gave us only one (cubic-as-quadratic-degenerate), or truncate
        // to the first two if it gave us more.
        val c1 = route.controlPoints.getOrNull(0) ?: route.source
        val c2 = route.controlPoints.getOrNull(1) ?: route.target
        out.appendLine(
            "${options.indent}\\draw[$styleAttr] ${pt(route.source)} .. controls " +
                "${pt(c1)} and ${pt(c2)} .. ${pt(route.target)};",
        )
    }

    /** Emit a TikZ coordinate from a layout [Point]. Negates Y for the axis flip. */
    private fun pt(p: Point): String = "(${fmtCoord(p.x)}pt, ${fmtCoord(-p.y)}pt)"
}
