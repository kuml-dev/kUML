package dev.kuml.io.svg

import dev.kuml.layout.EdgeRoute
import dev.kuml.layout.Point
import dev.kuml.layout.bridge.port.PortEdgeClamp
import dev.kuml.renderer.theme.core.KumlTheme
import kotlin.math.sqrt

/*
 * Renders arrowheads as inline SVG geometry (polygon or path elements)
 * directly adjacent to the edge line/path in the SVG output.
 *
 * WHY NOT <marker>: SVG `url(#id)` marker references require the marker
 * element to be resolvable in the rendering document's ID namespace. When
 * SVGs are injected into Obsidian (or similar apps) via DOMParser +
 * appendChild, the `<defs>/<marker>` IDs may not be registered in the host
 * HTML document's ID table (Electron adoption bug), causing arrowheads to
 * silently disappear in reading/preview mode while they remain visible in
 * live-preview/edit mode (which uses a different rendering path).
 *
 * Inline geometry has no such dependency: it is plain SVG output that works
 * in every SVG rendering context.
 */

/**
 * Arrow style — maps 1-to-1 to the six former `<marker>` IDs.
 *
 * - [OPEN] / [OPEN_MUTED]: open chevron (two lines, no fill).
 * - [TRIANGLE] / [TRIANGLE_MUTED]: hollow triangle (closed, background fill).
 * - [FILLED] / [FILLED_MUTED]: solid filled triangle.
 * - [DIAMOND]: hollow diamond (background fill) — UML shared aggregation.
 * - [DIAMOND_FILLED]: solid filled diamond — UML composition.
 * - [CROSSHAIR]: circled plus (⊕) tangent to the node border — SysML requirement containment (wave 2E-a).
 */
internal enum class ArrowStyle {
    OPEN,
    OPEN_MUTED,
    TRIANGLE,
    TRIANGLE_MUTED,
    FILLED,
    FILLED_MUTED,
    DIAMOND,
    DIAMOND_FILLED,
    CROSSHAIR,
}

/** Length from arrowhead tip to its base, in pixels; single source is [PortEdgeClamp.ARROW_LEN_PX]. */
private const val ARROW_LEN = PortEdgeClamp.ARROW_LEN_PX

/** Half-width of the arrowhead at its base, in pixels. */
private const val ARROW_WING = 5f

/** Tip-to-back length of an aggregation/composition diamond, in pixels. */
internal const val DIAMOND_LEN = 16f

/** Radius of the circled plus of a requirement containment, in pixels (diameter 10). */
internal const val CROSSHAIR_RADIUS = 5f

/** Half-width of the diamond at its widest (mid) point, in pixels. */
private const val DIAMOND_WING = 5f

/** Radius of the association-end ownership dot, in pixels. */
internal const val OWNED_DOT_RADIUS = 3f

/** Space between the ownership dot and the next decoration on the same end, in pixels. */
internal const val OWNED_DOT_GAP = 2f

/** Distance from the node border to the centre of the ownership dot, along the edge. */
internal fun ownedDotCenterOffset(behindDiamond: Boolean): Float =
    if (behindDiamond) DIAMOND_LEN + OWNED_DOT_GAP + OWNED_DOT_RADIUS else OWNED_DOT_RADIUS

/** How far a navigation arrowhead is moved back from the node border to clear a diamond and/or an ownership dot. */
internal fun arrowInset(
    hasDiamond: Boolean,
    hasDot: Boolean,
): Float =
    (if (hasDiamond) DIAMOND_LEN else 0f) +
        (if (hasDot) 2f * OWNED_DOT_RADIUS + OWNED_DOT_GAP else 0f)

/**
 * Centre of the ownership dot on the `from -> tip` segment, or `null` for a degenerate segment. Shared by the
 * edge renderer and the label planner so that both see the same geometry.
 */
internal fun ownedDotCenter(
    from: Point,
    tip: Point,
    behindDiamond: Boolean,
): Point? {
    val dx = tip.x - from.x
    val dy = tip.y - from.y
    if (sqrt((dx * dx + dy * dy).toDouble()) < 0.001) return null
    return insetTip(from = from, tip = tip, by = ownedDotCenterOffset(behindDiamond))
}

/** Appends the filled ownership dot centred at [center]. */
internal fun renderOwnedDot(
    center: Point,
    theme: KumlTheme,
    builder: SvgBuilder,
) {
    builder.tag(
        name = "circle",
        attrs =
            mapOf(
                "class" to "kuml-assoc-owned-end",
                "cx" to fa(center.x),
                "cy" to fa(center.y),
                "r" to fa(OWNED_DOT_RADIUS),
                "style" to "fill:${theme.colors.edge.toHex()};stroke:none;",
            ),
    )
}

/**
 * Returns the two points that define the direction of the last edge segment:
 * `(prevPoint, endPoint)`. The arrowhead tip is placed at `endPoint`,
 * oriented along `prevPoint → endPoint`.
 */
internal fun EdgeRoute.arrowDirection(): Pair<Point, Point> =
    when (this) {
        is EdgeRoute.Direct ->
            source to target
        is EdgeRoute.OrthogonalRounded ->
            (waypoints.lastOrNull() ?: source) to target
        is EdgeRoute.TreeRounded ->
            (waypoints.lastOrNull() ?: source) to target
        is EdgeRoute.Bezier ->
            (controlPoints.lastOrNull() ?: source) to target
    }

/**
 * Moves [tip] back toward [from] by [by] pixels along the `from → tip`
 * direction — used to avoid an arrowhead tip colliding with an aggregation/
 * composition diamond drawn at the same node-border point (both decorations
 * anchor at the association's source end).
 */
internal fun insetTip(
    from: Point,
    tip: Point,
    by: Float,
): Point {
    val dx = tip.x - from.x
    val dy = tip.y - from.y
    val len = sqrt((dx * dx + dy * dy).toDouble()).toFloat()
    if (len < 0.001f) return tip
    val nx = dx / len
    val ny = dy / len
    return Point(x = tip.x - nx * by, y = tip.y - ny * by)
}

/**
 * Mirror of [arrowDirection] for the **source** end: returns `(from, tip)` with
 * the tip placed at [EdgeRoute.source], oriented along the first edge segment so
 * an endpoint decoration (e.g. an aggregation/composition diamond) points into
 * the source node.
 */
internal fun EdgeRoute.sourceArrowDirection(): Pair<Point, Point> =
    when (this) {
        is EdgeRoute.Direct ->
            target to source
        is EdgeRoute.OrthogonalRounded ->
            (waypoints.firstOrNull() ?: target) to source
        is EdgeRoute.TreeRounded ->
            (waypoints.firstOrNull() ?: target) to source
        is EdgeRoute.Bezier ->
            (controlPoints.firstOrNull() ?: target) to source
    }

/**
 * Appends an inline arrowhead element (polygon or path) to [builder].
 *
 * The tip of the arrowhead is at [tip]; the direction is computed from the
 * [from] → [tip] vector. Styles use inline `style="..."` attributes (not
 * presentation attributes) so they survive any CSS cascade from the host
 * document.
 *
 * @param from Second-to-last point on the route — determines direction.
 * @param tip  End point of the route — where the arrowhead tip is placed.
 * @param style Which arrow shape / colour to draw.
 * @param theme Theme for colour lookup.
 * @param builder SVG builder for the edges group.
 * @param strokeColor Optional CSS colour overriding the theme edge colour of the head.
 */
internal fun renderInlineArrow(
    from: Point,
    tip: Point,
    style: ArrowStyle,
    theme: KumlTheme,
    builder: SvgBuilder,
    strokeColor: String? = null,
) {
    val dx = tip.x - from.x
    val dy = tip.y - from.y
    val len = sqrt((dx * dx + dy * dy).toDouble()).toFloat()
    if (len < 0.001f) return

    // Unit direction vector (tip direction) and its perpendicular.
    val nx = dx / len
    val ny = dy / len
    val px = -ny
    val py = nx

    // Arrowhead base corners (left and right wing at the base of the triangle).
    val lx = tip.x - nx * ARROW_LEN + px * ARROW_WING
    val ly = tip.y - ny * ARROW_LEN + py * ARROW_WING
    val rx = tip.x - nx * ARROW_LEN - px * ARROW_WING
    val ry = tip.y - ny * ARROW_LEN - py * ARROW_WING

    // An edge with its own line colour (IBD connectionDef colour) draws its head in that colour.
    val edgeColor = strokeColor ?: theme.colors.edge.toHex()
    val mutedColor = theme.colors.edgeMuted.toHex()
    val bgColor = theme.colors.background.toHex()

    when (style) {
        ArrowStyle.OPEN -> {
            // Open chevron: two stroked lines meeting at the tip.
            builder.tag(
                name = "path",
                attrs =
                    mapOf(
                        "d" to "M ${fa(lx)},${fa(ly)} L ${fa(tip.x)},${fa(tip.y)} L ${fa(rx)},${fa(ry)}",
                        "style" to "stroke:$edgeColor;stroke-width:1.5;fill:none;stroke-linejoin:round;",
                    ),
            )
        }
        ArrowStyle.OPEN_MUTED -> {
            builder.tag(
                name = "path",
                attrs =
                    mapOf(
                        "d" to "M ${fa(lx)},${fa(ly)} L ${fa(tip.x)},${fa(tip.y)} L ${fa(rx)},${fa(ry)}",
                        "style" to "stroke:$mutedColor;stroke-width:1.5;fill:none;stroke-linejoin:round;",
                    ),
            )
        }
        ArrowStyle.TRIANGLE -> {
            // Hollow triangle: background fill to "erase" the line, border stroke.
            builder.tag(
                name = "polygon",
                attrs =
                    mapOf(
                        "points" to "${fa(tip.x)},${fa(tip.y)} ${fa(lx)},${fa(ly)} ${fa(rx)},${fa(ry)}",
                        "style" to "stroke:$edgeColor;stroke-width:1.5;fill:$bgColor;stroke-linejoin:round;",
                    ),
            )
        }
        ArrowStyle.TRIANGLE_MUTED -> {
            builder.tag(
                name = "polygon",
                attrs =
                    mapOf(
                        "points" to "${fa(tip.x)},${fa(tip.y)} ${fa(lx)},${fa(ly)} ${fa(rx)},${fa(ry)}",
                        "style" to "stroke:$mutedColor;stroke-width:1.5;fill:$bgColor;stroke-linejoin:round;",
                    ),
            )
        }
        ArrowStyle.FILLED -> {
            builder.tag(
                name = "polygon",
                attrs =
                    mapOf(
                        "points" to "${fa(tip.x)},${fa(tip.y)} ${fa(lx)},${fa(ly)} ${fa(rx)},${fa(ry)}",
                        "style" to "stroke:$edgeColor;stroke-width:1;fill:$edgeColor;stroke-linejoin:round;",
                    ),
            )
        }
        ArrowStyle.FILLED_MUTED -> {
            builder.tag(
                name = "polygon",
                attrs =
                    mapOf(
                        "points" to "${fa(tip.x)},${fa(tip.y)} ${fa(lx)},${fa(ly)} ${fa(rx)},${fa(ry)}",
                        "style" to "stroke:$mutedColor;stroke-width:1;fill:$mutedColor;stroke-linejoin:round;",
                    ),
            )
        }
        ArrowStyle.CROSSHAIR -> {
            // Circle tangent to the node border (the line starts at its far side), background fill hides the line
            // underneath, a plus inside. The circle sits outside the node: centre = tip moved back along the line.
            val r = CROSSHAIR_RADIUS
            val cx = tip.x - nx * r
            val cy = tip.y - ny * r
            builder.tag(
                name = "circle",
                attrs =
                    mapOf(
                        "cx" to fa(cx),
                        "cy" to fa(cy),
                        "r" to fa(r),
                        "class" to "kuml-containment-crosshair",
                        "style" to "stroke:$edgeColor;stroke-width:1.5;fill:$bgColor;",
                    ),
            )
            builder.tag(
                name = "path",
                attrs =
                    mapOf(
                        "d" to "M ${fa(cx - r)},${fa(cy)} L ${fa(cx + r)},${fa(cy)} M ${fa(cx)},${fa(cy - r)} L ${fa(cx)},${fa(cy + r)}",
                        "style" to "stroke:$edgeColor;stroke-width:1.5;fill:none;",
                    ),
            )
        }
        ArrowStyle.DIAMOND, ArrowStyle.DIAMOND_FILLED -> {
            // Four-point rhombus: tip at the node border, back point along the
            // edge, two side wings at the mid-length. SHARED → hollow (background
            // fill); COMPOSITE → solid edge-colour fill.
            val bx = tip.x - nx * DIAMOND_LEN
            val by = tip.y - ny * DIAMOND_LEN
            val mlx = tip.x - nx * (DIAMOND_LEN / 2f) + px * DIAMOND_WING
            val mly = tip.y - ny * (DIAMOND_LEN / 2f) + py * DIAMOND_WING
            val mrx = tip.x - nx * (DIAMOND_LEN / 2f) - px * DIAMOND_WING
            val mry = tip.y - ny * (DIAMOND_LEN / 2f) - py * DIAMOND_WING
            val fill = if (style == ArrowStyle.DIAMOND_FILLED) edgeColor else bgColor
            builder.tag(
                name = "polygon",
                attrs =
                    mapOf(
                        "points" to
                            "${fa(tip.x)},${fa(tip.y)} ${fa(mlx)},${fa(mly)} " +
                            "${fa(bx)},${fa(by)} ${fa(mrx)},${fa(mry)}",
                        "style" to "stroke:$edgeColor;stroke-width:1.5;fill:$fill;stroke-linejoin:round;",
                    ),
            )
        }
    }
}

private fun fa(v: Float): String = fmt2(v)
