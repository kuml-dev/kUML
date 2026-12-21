package dev.kuml.io.latex.uml

import dev.kuml.io.latex.LatexRenderOptions
import dev.kuml.io.latex.escapeLatex
import dev.kuml.io.latex.fmtCoord
import dev.kuml.io.latex.routeMidPoint
import dev.kuml.io.latex.stripControl
import dev.kuml.layout.EdgeRoute
import dev.kuml.layout.Point
import dev.kuml.uml.Multiplicity
import dev.kuml.uml.UmlAssociation
import dev.kuml.uml.UmlAssociationClass
import dev.kuml.uml.UmlAssociationEnd
import dev.kuml.uml.UmlCommunicationPath
import dev.kuml.uml.UmlConnector
import dev.kuml.uml.UmlDependency
import dev.kuml.uml.UmlExtend
import dev.kuml.uml.UmlGeneralization
import dev.kuml.uml.UmlInclude
import dev.kuml.uml.UmlInterfaceRealization
import dev.kuml.uml.UmlRelationship
import dev.kuml.uml.UmlSubstitution
import dev.kuml.uml.UmlTemplateBinding
import dev.kuml.uml.labelLines
import dev.kuml.uml.multiplicityLabel
import kotlin.math.abs
import kotlin.math.min
import kotlin.math.sqrt

/** Text labels of one UML edge. Blank strings count as absent (normalised in [of]). */
internal data class UmlEdgeLabels(
    val stereotypes: List<String> = emptyList(),
    val name: String? = null,
    val sourceRole: String? = null,
    val sourceMultiplicity: String? = null,
    val targetRole: String? = null,
    val targetMultiplicity: String? = null,
) {
    val isEmpty: Boolean
        get() =
            listOf(sourceRole, sourceMultiplicity, targetRole, targetMultiplicity, name).all { it == null } &&
                stereotypes.isEmpty()

    companion object {
        val NONE = UmlEdgeLabels()

        /** Builds the labels for [relationship]; [NONE] for null, comment links and kinds without labels. */
        fun of(relationship: UmlRelationship?): UmlEdgeLabels =
            when (relationship) {
                is UmlAssociation ->
                    build(
                        stereotypes = relationship.appliedStereotypes.map { it.stereotypeName } + relationship.stereotypes,
                        name = relationship.name,
                        ends = relationship.ends,
                    )
                // The class box already shows the name of an association class, so the line carries no name.
                is UmlAssociationClass ->
                    build(
                        stereotypes = relationship.appliedStereotypes.map { it.stereotypeName } + relationship.stereotypes,
                        name = null,
                        ends = relationship.ends,
                    )
                is UmlDependency ->
                    build(
                        stereotypes = relationship.appliedStereotypes.map { it.stereotypeName },
                        name = relationship.name,
                        ends = emptyList(),
                    )
                is UmlCommunicationPath ->
                    build(
                        stereotypes = relationship.appliedStereotypes.map { it.stereotypeName },
                        name = relationship.name,
                        ends = emptyList(),
                    )
                is UmlConnector ->
                    build(
                        stereotypes = relationship.appliedStereotypes.map { it.stereotypeName },
                        name = relationship.name,
                        ends = emptyList(),
                    )
                is UmlGeneralization ->
                    build(
                        stereotypes = relationship.appliedStereotypes.map { it.stereotypeName },
                        name = null,
                        ends = emptyList(),
                    )
                is UmlInterfaceRealization ->
                    build(
                        stereotypes = relationship.appliedStereotypes.map { it.stereotypeName },
                        name = null,
                        ends = emptyList(),
                    )
                is dev.kuml.uml.UmlRealization ->
                    build(
                        stereotypes = relationship.appliedStereotypes.map { it.stereotypeName },
                        name = null,
                        ends = emptyList(),
                    )
                is UmlSubstitution ->
                    build(
                        stereotypes = listOf("substitute") + relationship.appliedStereotypes.map { it.stereotypeName },
                        name = null,
                        ends = emptyList(),
                    )
                is dev.kuml.uml.UmlDeploymentSpecLink ->
                    build(
                        stereotypes = listOf("deployment spec") + relationship.appliedStereotypes.map { it.stereotypeName },
                        name = null,
                        ends = emptyList(),
                    )
                is dev.kuml.uml.UmlManifestation ->
                    build(
                        stereotypes = listOf("manifest") + relationship.appliedStereotypes.map { it.stereotypeName },
                        name = relationship.name,
                        ends = emptyList(),
                    )
                // UML-0073: a link of an object diagram carries only its two role names.
                is dev.kuml.uml.UmlLink ->
                    UmlEdgeLabels(
                        sourceRole = relationship.sourceRoleName?.takeIf { it.isNotBlank() },
                        targetRole = relationship.targetRoleName?.takeIf { it.isNotBlank() },
                    )
                // UML-0091 / wave 58: `[guard]`, `{weight = n}` or both, the same text as in SVG.
                is dev.kuml.uml.UmlActivityEdge ->
                    dev.kuml.uml
                        .activityEdgeLabel(guard = relationship.guard, weight = relationship.weight)
                        ?.let { UmlEdgeLabels(name = it) } ?: NONE
                is UmlInclude -> UmlEdgeLabels(stereotypes = listOf("include"))
                is UmlExtend -> UmlEdgeLabels(stereotypes = listOf("extend"))
                is UmlTemplateBinding -> UmlEdgeLabels(stereotypes = listOf("bind"), name = relationship.labelLines().getOrNull(1))
                else -> NONE
            }

        private fun build(
            stereotypes: List<String>,
            name: String?,
            ends: List<UmlAssociationEnd>,
        ): UmlEdgeLabels {
            val source = ends.getOrNull(0)
            val target = ends.getOrNull(1)
            return UmlEdgeLabels(
                stereotypes = stereotypes.filter { it.isNotBlank() }.distinct(),
                name = name?.takeIf { it.isNotBlank() },
                sourceRole = source?.role?.takeIf { it.isNotBlank() },
                sourceMultiplicity = source?.multiplicityLabel(),
                targetRole = target?.role?.takeIf { it.isNotBlank() },
                targetMultiplicity = target?.multiplicityLabel(),
            )
        }

        /** Same rule as the SVG output (shared helper): implicit "1" gives null, an explicit "1" gives "1". */
        internal fun multiplicityLabel(
            m: Multiplicity,
            explicit: Boolean = false,
        ): String? = dev.kuml.uml.multiplicityLabel(multiplicity = m, explicit = explicit)
    }
}

/**
 * Draws the text labels of a UML edge as absolute-positioned TikZ nodes: stereotype and name on a white
 * backdrop at the route mid-point, roles and multiplicities beside the line near each end.
 *
 * There is no label planner: placement is deterministic, so labels on dense diagrams may overlap.
 * End labels (UML-0071) sit beside the line, multiplicity above and role below (left/right on a vertical line, as in
 * the SVG output), at a distance from the line that clears half the width of the tip drawn at that end
 * ([endLabelPerp]) and a fixed [END_ALONG_PT] along it, so they never depend on the segment length. Only the first
 * and last non-degenerate segments are considered.
 * Every user-supplied string goes through [esc] exactly once; the node options are constants.
 */
internal object UmlEdgeLabelLatexRenderer {
    /** Opaque white backdrop behind the centre label; kept out of the shared preamble so only labelled UML output changes. */
    internal const val EDGE_LABEL_BACKDROP = "fill=white, inner sep=1.5pt"
    private const val CENTER_STYLE = "anchor=center, align=center, font=\\sffamily\\footnotesize, $EDGE_LABEL_BACKDROP"
    private const val END_STYLE_FONT = "font=\\sffamily\\footnotesize, inner sep=1.5pt"

    /** Free space kept between the side of the line end and the label text. */
    internal const val END_LABEL_GAP_PT = 3f

    /** Distance of an end label from the endpoint along the line (axis-parallel segments). */
    internal const val END_ALONG_PT = 4f

    /** Inner separation of an end label node (the `inner sep` of [END_STYLE_FONT]). */
    internal const val INNER_SEP_PT = 1.5f

    /** A segment counts as axis-parallel when its smaller direction component is at most this. */
    internal const val AXIS_TOLERANCE = 0.2f

    /** Component of a normal above which it counts for the compass direction of an anchor. */
    private const val ANCHOR_THRESHOLD = 0.38f
    private const val MIN_SEGMENT = 1e-3f

    fun render(
        labels: UmlEdgeLabels,
        route: EdgeRoute,
        options: LatexRenderOptions,
        out: StringBuilder,
        sourceEnd: UmlEdgeLatexRenderer.UmlLineEnd = UmlEdgeLatexRenderer.UmlLineEnd.NONE,
        targetEnd: UmlEdgeLatexRenderer.UmlLineEnd = UmlEdgeLatexRenderer.UmlLineEnd.NONE,
        sourceOwned: Boolean = false,
        targetOwned: Boolean = false,
    ) {
        if (labels.isEmpty) return
        renderCenter(labels = labels, route = route, options = options, out = out)
        endSegment(route = route, atSource = true)?.let { (p, q) ->
            renderEnd(
                p = p,
                q = q,
                role = labels.sourceRole,
                multiplicity = labels.sourceMultiplicity,
                end = sourceEnd,
                owned = sourceOwned,
                options = options,
                out = out,
            )
        }
        endSegment(route = route, atSource = false)?.let { (p, q) ->
            renderEnd(
                p = p,
                q = q,
                role = labels.targetRole,
                multiplicity = labels.targetMultiplicity,
                end = targetEnd,
                owned = targetOwned,
                options = options,
                out = out,
            )
        }
    }

    private fun renderCenter(
        labels: UmlEdgeLabels,
        route: EdgeRoute,
        options: LatexRenderOptions,
        out: StringBuilder,
    ) {
        if (labels.stereotypes.isEmpty() && labels.name == null) return
        val mid = routeMidPoint(route) ?: return
        val content =
            buildString {
                if (labels.stereotypes.isNotEmpty()) {
                    append("\\guillemotleft{}").append(esc(labels.stereotypes.joinToString(", "))).append("\\guillemotright{}")
                }
                if (labels.stereotypes.isNotEmpty() && labels.name != null) append("\\\\")
                labels.name?.let { append(esc(it)) }
            }
        out.appendLine(
            "${options.indent}\\node[$CENTER_STYLE] at (${fmtCoord(mid.first)}pt, ${fmtCoord(-mid.second)}pt) {$content};",
        )
    }

    /**
     * Distance from the line of the anchor point of an end label: half the width of the tip at that end plus
     * [END_LABEL_GAP_PT], less the node's own inner separation, so the text keeps the gap from the tip or the dot.
     */
    internal fun endLabelPerp(
        end: UmlEdgeLatexRenderer.UmlLineEnd,
        owned: Boolean,
    ): Float = UmlEdgeLatexRenderer.endHalfWidth(end = end, owned = owned) + END_LABEL_GAP_PT - INNER_SEP_PT

    /**
     * TikZ anchor of a label node that must lie in the direction of the unit normal ([nx], [ny]) (layout
     * coordinates, y pointing down) from its anchor point: the compass point on the opposite side of the node.
     */
    internal fun oppositeAnchor(
        nx: Float,
        ny: Float,
    ): String {
        val vertical =
            when {
                ny < -ANCHOR_THRESHOLD -> "south"
                ny > ANCHOR_THRESHOLD -> "north"
                else -> null
            }
        val horizontal =
            when {
                nx < -ANCHOR_THRESHOLD -> "east"
                nx > ANCHOR_THRESHOLD -> "west"
                else -> null
            }
        return listOfNotNull(vertical, horizontal).joinToString(separator = " ").ifEmpty { "center" }
    }

    /** Places role and multiplicity beside the end segment [p] (the endpoint) to [q] (the next point inwards). */
    private fun renderEnd(
        p: Point,
        q: Point,
        role: String?,
        multiplicity: String?,
        end: UmlEdgeLatexRenderer.UmlLineEnd,
        owned: Boolean,
        options: LatexRenderOptions,
        out: StringBuilder,
    ) {
        if (role == null && multiplicity == null) return
        val len = distance(a = p, b = q)
        if (len < MIN_SEGMENT) return
        val ux = (q.x - p.x) / len
        val uy = (q.y - p.y) / len
        val perp = endLabelPerp(end = end, owned = owned)
        val placement =
            if (min(abs(ux), abs(uy)) <= AXIS_TOLERANCE) {
                axisParallel(p = p, ux = ux, uy = uy, perp = perp)
            } else {
                oblique(p = p, ux = ux, uy = uy, perp = perp, tipLength = UmlEdgeLatexRenderer.endLength(end = end, owned = owned))
            }
        role?.let { emit(at = placement.role, text = it, options = options, out = out) }
        multiplicity?.let { emit(at = placement.multiplicity, text = it, options = options, out = out) }
    }

    /** Where and how one label node is put. */
    private data class LabelSpot(
        val x: Float,
        val y: Float,
        val anchor: String,
    )

    private data class EndPlacement(
        val multiplicity: LabelSpot,
        val role: LabelSpot,
    )

    /** Horizontal line: multiplicity above, role below; vertical line: multiplicity left, role right. */
    private fun axisParallel(
        p: Point,
        ux: Float,
        uy: Float,
        perp: Float,
    ): EndPlacement {
        val bx = p.x + ux * END_ALONG_PT
        val by = p.y + uy * END_ALONG_PT
        return if (abs(ux) >= abs(uy)) {
            val h = if (ux > 0f) "west" else "east"
            EndPlacement(
                multiplicity = LabelSpot(x = bx, y = by - perp, anchor = "south $h"),
                role = LabelSpot(x = bx, y = by + perp, anchor = "north $h"),
            )
        } else {
            val v = if (uy > 0f) "north" else "south"
            EndPlacement(
                multiplicity = LabelSpot(x = bx - perp, y = by, anchor = "$v east"),
                role = LabelSpot(x = bx + perp, y = by, anchor = "$v west"),
            )
        }
    }

    /** Slanted line: both labels beyond the tip, on either side of the line; multiplicity on the upper side. */
    private fun oblique(
        p: Point,
        ux: Float,
        uy: Float,
        perp: Float,
        tipLength: Float,
    ): EndPlacement {
        val bx = p.x + ux * (tipLength + END_LABEL_GAP_PT)
        val by = p.y + uy * (tipLength + END_LABEL_GAP_PT)
        // The normal pointing up on the page (layout y smaller); its y is never zero on a slanted line.
        val upX = if (ux > 0f) uy else -uy
        val upY = if (ux > 0f) -ux else ux
        return EndPlacement(
            multiplicity = LabelSpot(x = bx + upX * perp, y = by + upY * perp, anchor = oppositeAnchor(nx = upX, ny = upY)),
            role = LabelSpot(x = bx - upX * perp, y = by - upY * perp, anchor = oppositeAnchor(nx = -upX, ny = -upY)),
        )
    }

    private fun emit(
        at: LabelSpot,
        text: String,
        options: LatexRenderOptions,
        out: StringBuilder,
    ) {
        out.appendLine(
            "${options.indent}\\node[anchor=${at.anchor}, $END_STYLE_FONT] at (${fmtCoord(at.x)}pt, ${fmtCoord(-at.y)}pt) {${esc(text)}};",
        )
    }

    /**
     * The first (or last) non-degenerate segment of the route as (endpoint, next point inwards), or null when
     * the whole route has no length.
     */
    private fun endSegment(
        route: EdgeRoute,
        atSource: Boolean,
    ): Pair<Point, Point>? {
        val inner: List<Point> =
            when (route) {
                is EdgeRoute.Direct -> emptyList()
                is EdgeRoute.OrthogonalRounded -> route.waypoints
                is EdgeRoute.TreeRounded -> route.waypoints
                is EdgeRoute.Bezier -> route.controlPoints
            }
        val p = if (atSource) route.source else route.target
        val far = if (atSource) route.target else route.source
        val candidates = (if (atSource) inner else inner.asReversed()) + far
        val q = candidates.firstOrNull { distance(a = p, b = it) > MIN_SEGMENT } ?: return null
        return p to q
    }

    private fun distance(
        a: Point,
        b: Point,
    ): Float {
        val dx = b.x - a.x
        val dy = b.y - a.y
        return sqrt(dx * dx + dy * dy)
    }

    /** Control characters become spaces, then exactly one LaTeX escape. */
    internal fun esc(text: String): String = escapeLatex(stripControl(text))
}
