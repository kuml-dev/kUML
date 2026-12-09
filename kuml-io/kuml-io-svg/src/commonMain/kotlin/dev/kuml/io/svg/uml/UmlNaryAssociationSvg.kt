package dev.kuml.io.svg.uml

import dev.kuml.core.model.KumlElement
import dev.kuml.io.svg.EdgeLabelGeometry
import dev.kuml.io.svg.EdgePathBuilder
import dev.kuml.io.svg.SvgBuilder
import dev.kuml.io.svg.fmt2
import dev.kuml.io.svg.renderEdgeLabelWithHalo
import dev.kuml.layout.EdgeRoute
import dev.kuml.layout.Point
import dev.kuml.layout.Rect
import dev.kuml.layout.bridge.UmlLayoutBridge
import dev.kuml.renderer.theme.core.KumlTheme
import dev.kuml.uml.UmlAssociation
import dev.kuml.uml.multiplicityLabel
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.round

/**
 * UML-0053: drawing of an n-ary association (three or more ends) as a hollow diamond with one plain line per end.
 *
 * The layout bridge registers the diamond as the node `{id}#nary` and one edge `{id}#end{i}` per visible end, `i` being
 * the index of the end in the model. This file draws them: no arrowheads, crosses, ownership dots or qualifiers; the
 * association name sits above the right corner, role and multiplicity at the classifier end.
 */
internal object UmlNaryAssociationSvg {
    private const val NAME_DX: Float = 4f
    private const val NAME_DY: Float = 4f
    private const val STEREOTYPE_STEP: Float = 14f
    private const val CHAR_PX: Float = 6.6f
    private const val MUL_MARGIN: Float = 14f
    private const val ROLE_MARGIN: Float = 30f
    private const val PERP_OFF: Float = 10f

    /** The association and the end index named by a layout edge ID `{id}#end{i}`, or `null` for any other edge. */
    fun endOf(
        edgeId: String,
        elements: Map<String, KumlElement>,
    ): Pair<UmlAssociation, Int>? {
        val cut = edgeId.lastIndexOf(UmlLayoutBridge.NARY_END_EDGE_INFIX)
        if (cut <= 0) return null
        val index = edgeId.substring(cut + UmlLayoutBridge.NARY_END_EDGE_INFIX.length).toIntOrNull() ?: return null
        val association = elements[edgeId.substring(0, cut)] as? UmlAssociation ?: return null
        if (association.ends.size < 3 || index !in association.ends.indices) return null
        return association to index
    }

    /**
     * Right edge of the association name above the diamond [diamond], for widening the canvas; `null` without a name.
     */
    fun nameRight(
        rel: UmlAssociation,
        diamond: Rect,
    ): Float? {
        val label = rel.name?.takeIf { it.isNotEmpty() } ?: return null
        return diamond.origin.x + diamond.size.width / 2f + diamond.size.width / 4f + NAME_DX + label.length * CHAR_PX
    }

    /**
     * Where the segment [from] to [toward] first enters the rhombus around [center] with half-diagonal [half]
     * (`|x - cx| + |y - cy| <= half`). When the segment misses the rhombus the point on the line [from] to [center] is
     * used; when [from] is inside the rhombus or the geometry is degenerate the [center] is returned.
     */
    fun clipToRhombus(
        from: Point,
        toward: Point,
        center: Point,
        half: Float,
    ): Point {
        val dx = toward.x - from.x
        val dy = toward.y - from.y
        var tMin = 0f
        var tMax = 1f
        var outside = false
        var hit = true
        for (sx in listOf(-1f, 1f)) {
            for (sy in listOf(-1f, 1f)) {
                val num = half - (sx * (from.x - center.x) + sy * (from.y - center.y))
                val den = sx * dx + sy * dy
                if (num < 0f) outside = true
                if (abs(den) < EPS) {
                    if (num < 0f) hit = false
                } else if (den > 0f) {
                    tMax = min(tMax, num / den)
                } else {
                    tMin = max(tMin, num / den)
                }
            }
        }
        if (!outside) return center
        if (hit && tMin <= tMax + EPS) {
            return Point(x = from.x + dx * tMin, y = from.y + dy * tMin)
        }
        val reach = abs(from.x - center.x) + abs(from.y - center.y)
        if (reach <= half || reach.isNaN() || reach.isInfinite()) return center
        val t = 1f - half / reach
        return Point(x = from.x + (center.x - from.x) * t, y = from.y + (center.y - from.y) * t)
    }

    /**
     * Draws [rel] into [builder] as one `<g id="…" class="uml-nary-association">`. [endRoutes] pairs the model index of
     * each visible end with its (already shifted) route from the classifier to the diamond [diamond]. Draws nothing for
     * fewer than two routes.
     */
    fun render(
        rel: UmlAssociation,
        diamond: Rect,
        endRoutes: List<Pair<Int, EdgeRoute>>,
        stackIndexOf: (Int) -> Int,
        theme: KumlTheme,
        builder: SvgBuilder,
    ) {
        if (endRoutes.size < 2) return
        val cx = diamond.origin.x + diamond.size.width / 2f
        val cy = diamond.origin.y + diamond.size.height / 2f
        val half = min(diamond.size.width, diamond.size.height) / 2f
        val center = Point(x = cx, y = cy)
        builder.tag(
            name = "g",
            attrs = mapOf("id" to rel.id, "class" to "uml-nary-association", "data-kuml-id" to rel.id),
        ) {
            for ((index, route) in endRoutes) {
                val end = rel.ends[index]
                val fanned = fanIn(route = route, center = center, half = half)
                val (pathTag, attrs) = EdgePathBuilder.build(fanned)
                tag(
                    name = pathTag,
                    attrs = attrs + mapOf("class" to "kuml-edge uml-nary-end", "data-end-index" to "$index", "data-end-type" to end.typeId),
                )
            }
            val fill = theme.colors.background.toHex()
            val stroke = theme.colors.border.toHex()
            val points =
                listOf(
                    Point(x = cx, y = cy - half),
                    Point(x = cx + half, y = cy),
                    Point(x = cx, y = cy + half),
                    Point(x = cx - half, y = cy),
                ).joinToString(" ") { "${fmt2(snap(it.x))},${fmt2(snap(it.y))}" }
            tag(
                name = "polygon",
                attrs =
                    mapOf(
                        "class" to "uml-nary-diamond",
                        "points" to points,
                        "style" to "fill:$fill;stroke:$stroke;stroke-width:1;",
                    ),
            )
            renderName(rel = rel, cx = cx, cy = cy, half = half, theme = theme, builder = this)
            for ((index, route) in endRoutes) {
                renderEndLabels(
                    end = rel.ends[index],
                    route = route,
                    stackIndex = stackIndexOf(index),
                    builder = this,
                )
            }
        }
    }

    private fun renderName(
        rel: UmlAssociation,
        cx: Float,
        cy: Float,
        half: Float,
        theme: KumlTheme,
        builder: SvgBuilder,
    ) {
        val x = cx + half / 2f + NAME_DX
        val y = cy - half / 2f - NAME_DY
        StereotypeHelper.renderEdgeStereotype(element = rel, theme = theme, builder = builder, midX = x, midY = y - STEREOTYPE_STEP)
        rel.name?.takeIf { it.isNotEmpty() }?.let {
            builder.tag(name = "g", attrs = mapOf("class" to "uml-nary-name")) {
                renderEdgeLabelWithHalo(label = it, x = x, y = y, textAnchor = "start")
            }
        }
    }

    private fun renderEndLabels(
        end: dev.kuml.uml.UmlAssociationEnd,
        route: EdgeRoute,
        stackIndex: Int,
        builder: SvgBuilder,
    ) {
        val step = stackIndex.coerceIn(0, UML_ENDPOINT_LABEL_MAX_STACK_INDEX) * UML_ENDPOINT_LABEL_STACK_PX
        val (tx, ty) = EdgeLabelGeometry.sourceSegmentTangent(route)
        end.multiplicityLabel()?.let { label ->
            val m = MUL_MARGIN + step
            smallLabel(
                builder = builder,
                cssClass = "uml-nary-multiplicity",
                x = route.source.x + tx * m - ty * PERP_OFF,
                y = route.source.y + ty * m + tx * PERP_OFF,
                label = label,
            )
        }
        end.role?.takeIf { it.isNotEmpty() }?.let { label ->
            val m = ROLE_MARGIN + step
            smallLabel(
                builder = builder,
                cssClass = "uml-nary-role",
                x = route.source.x + tx * m + ty * PERP_OFF,
                y = route.source.y + ty * m - tx * PERP_OFF,
                label = label,
            )
        }
    }

    private fun smallLabel(
        builder: SvgBuilder,
        cssClass: String,
        x: Float,
        y: Float,
        label: String,
    ) {
        val attrs = mapOf("x" to fmt2(x), "y" to fmt2(y), "text-anchor" to "middle")
        builder.tag(name = "text", attrs = mapOf("class" to "kuml-small-halo") + attrs) { text(label) }
        builder.tag(name = "text", attrs = mapOf("class" to "kuml-small $cssClass") + attrs) { text(label) }
    }

    private fun snap(v: Float): Float = round(v * 2f) / 2f

    /**
     * The engine routes every end to the same port of the diamond node. To make the ends fan in, the last bend is
     * dropped and the line from the bend before it runs towards the diamond centre, cut at the outline.
     */
    internal fun fanIn(
        route: EdgeRoute,
        center: Point,
        half: Float,
    ): EdgeRoute {
        val waypoints =
            when (route) {
                is EdgeRoute.OrthogonalRounded -> route.waypoints
                is EdgeRoute.TreeRounded -> route.waypoints
                is EdgeRoute.Direct, is EdgeRoute.Bezier -> emptyList()
            }
        val kept = if (waypoints.size >= 2) waypoints.dropLast(1) else waypoints
        val from = kept.lastOrNull() ?: route.source
        val target = clipToRhombus(from = from, toward = center, center = center, half = half)
        return when (route) {
            is EdgeRoute.Direct -> route.copy(target = target)
            is EdgeRoute.Bezier -> route.copy(target = target)
            is EdgeRoute.OrthogonalRounded -> route.copy(target = target, waypoints = kept)
            is EdgeRoute.TreeRounded -> route.copy(target = target, waypoints = kept)
        }
    }

    private const val EPS: Float = 1e-4f
}
