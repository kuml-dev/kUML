package dev.kuml.io.svg.uml

import dev.kuml.io.svg.ArrowStyle
import dev.kuml.io.svg.DIAMOND_LEN
import dev.kuml.io.svg.EdgeLabelGeometry
import dev.kuml.io.svg.EdgePathBuilder
import dev.kuml.io.svg.SvgBuilder
import dev.kuml.io.svg.arrowDirection
import dev.kuml.io.svg.arrowInset
import dev.kuml.io.svg.fmt2
import dev.kuml.io.svg.insetTip
import dev.kuml.io.svg.ownedDotCenter
import dev.kuml.io.svg.renderEdgeLabelWithHalo
import dev.kuml.io.svg.renderInlineArrow
import dev.kuml.io.svg.renderOwnedDot
import dev.kuml.io.svg.sourceArrowDirection
import dev.kuml.layout.EdgeRoute
import dev.kuml.layout.Point
import dev.kuml.layout.Rect
import dev.kuml.layout.Size
import dev.kuml.layout.bridge.UmlQualifierGeometry
import dev.kuml.layout.bridge.label.PlacedLabel
import dev.kuml.layout.bridge.port.PortEdgeClamp
import dev.kuml.renderer.theme.core.KumlTheme
import dev.kuml.uml.AggregationKind
import dev.kuml.uml.Stereotypable
import dev.kuml.uml.UmlActivityEdge
import dev.kuml.uml.UmlAssociation
import dev.kuml.uml.UmlAssociationClass
import dev.kuml.uml.UmlAssociationEnd
import dev.kuml.uml.UmlConnector
import dev.kuml.uml.UmlDependency
import dev.kuml.uml.UmlExtend
import dev.kuml.uml.UmlGeneralization
import dev.kuml.uml.UmlInclude
import dev.kuml.uml.UmlInterfaceRealization
import dev.kuml.uml.UmlLink
import dev.kuml.uml.UmlNavigability
import dev.kuml.uml.UmlSubstitution
import dev.kuml.uml.UmlTemplateBinding
import dev.kuml.uml.labelLines
import dev.kuml.uml.multiplicityLabel
import dev.kuml.uml.navigability
import kotlin.math.abs

// ── UML Edge Renderer ─────────────────────────────────────────────────────────

/** Baseline of the first line of a placed centre-label block, measured from the top of its rectangle. */
private const val CENTER_FIRST_BASELINE: Float = 11f

/** Line step of a placed centre-label block. */
private const val CENTER_LINE_STEP: Float = 15f

/** Line step of the template binding label when it was not placed. */
private const val UNPLACED_BINDING_LINE_STEP: Float = 13f

/** Baseline offset of a placed small label from the centre of its rectangle. */
private const val SMALL_BASELINE_SHIFT: Float = 3.5f

/**
 * Which end of a [UmlAssociation] / [UmlLink] a role/multiplicity label
 * belongs to. Used only for the converging-label fan-out grouping computed
 * once per diagram in `KumlSvgRenderer` — rendering itself still resolves
 * source/target directly from the [EdgeRoute].
 */
internal enum class UmlEndpointSide { SOURCE, TARGET }

/**
 * Per-sibling along-edge step (px) added on top of the fixed multiplicity/
 * role margins when several association/link ends converge on the same
 * node face (`stackIndex > 0`). Mirrors
 * `ErmChenSizing.CARDINALITY_LABEL_STACK_PX` — the identical fix already
 * applied to ERM/Chen cardinality labels (fix/erm-chen-label-collisions).
 */
internal const val UML_ENDPOINT_LABEL_STACK_PX: Float = 14f

/**
 * Caps the along-edge stacking so a very dense hub doesn't fling labels far
 * from their node. One index higher than ERM/Chen's
 * `CHEN_CARDINALITY_MAX_STACK_INDEX` (`2`) because the real-world repro
 * case (four associations converging on one class, e.g. `Mitglied` in a
 * PdV-statutes diagram) needs four distinct positions (`0..3`); beyond
 * that, extra siblings share the last slot — bounded degradation rather
 * than unbounded drift.
 */
internal const val UML_ENDPOINT_LABEL_MAX_STACK_INDEX: Int = 3

/**
 * Quantizes a segment tangent to one coarse border face (N/S/E/W) so labels
 * docking on genuinely different sides of a large node are grouped into
 * separate fan-out sequences instead of being stacked together as if they
 * converged on the same spot.
 */
internal fun umlEndpointFaceBucket(tangent: Pair<Float, Float>): String {
    val (tx, ty) = tangent
    return if (abs(tx) >= abs(ty)) {
        if (tx >= 0f) "E" else "W"
    } else {
        if (ty >= 0f) "S" else "N"
    }
}

/**
 * UML Association — durchgezogene Linie mit offenem Pfeilkopf.
 *
 * In V1.1: Wenn [UmlAssociation.appliedStereotypes] gesetzt sind, wird ein
 * `«stereotype»`-Label am Mittelpunkt der Kante gerendert.
 *
 * Shared kernel for both [UmlAssociation] and [UmlAssociationClass] — the two
 * association-shaped relationships draw an **identical** line (navigability
 * arrowheads, aggregation diamond, stereotype/name label, endpoint role/
 * multiplicity labels). [renderUmlAssociation] (both overloads below)
 * delegates here so an association class inherits Welle-C's full navigability
 * logic, diamonds, and label fan-out without any duplicated drawing code.
 */
private fun renderAssociationLine(
    ends: List<UmlAssociationEnd>,
    aggregation: AggregationKind,
    name: String?,
    navigability: UmlNavigability,
    stereotypable: Stereotypable,
    fullRoute: EdgeRoute,
    theme: KumlTheme,
    builder: SvgBuilder,
    sourceStackIndex: Int = 0,
    targetStackIndex: Int = 0,
    placed: Map<String, PlacedLabel>? = null,
) {
    // UML-0051: the route is shortened by the qualifier boxes, exactly as the label plan assumes.
    val qualified = UmlQualifierGeometry.apply(route = fullRoute, ends = ends)
    val route = qualified.route
    val (tag, attrs) = EdgePathBuilder.build(route)
    builder.tag(name = tag, attrs = attrs + mapOf("class" to "kuml-edge"))
    qualified.boxes.forEach { renderQualifierBox(box = it, theme = theme, builder = builder) }

    // Open arrowhead: only drawn at a navigable-only end (fix/uml-association-
    // navigable-arrows). Standard associations (both ends navigable, the DSL
    // default) and the degenerate "neither end navigable" case draw no
    // arrowhead — an arrowhead expresses a *restriction*, and neither case
    // restricts navigation to one direction. See [UmlNavigability]'s KDoc.
    val nav = navigability
    val hasDiamond = aggregation != AggregationKind.NONE
    val sourceOwned = ends.getOrNull(0)?.ownedByClassifier == true
    val targetOwned = ends.getOrNull(1)?.ownedByClassifier == true
    when (nav) {
        UmlNavigability.TARGET_ONLY -> {
            val (arrowFrom, arrowTip) = route.arrowDirection()
            val tip = insetTip(from = arrowFrom, tip = arrowTip, by = arrowInset(hasDiamond = false, hasDot = targetOwned))
            renderInlineArrow(from = arrowFrom, tip = tip, style = ArrowStyle.OPEN, theme = theme, builder = builder)
        }
        UmlNavigability.SOURCE_ONLY -> {
            // The arrowhead lands at the same end as an aggregation/composition
            // diamond and/or ownership dot, if drawn below — inset the tip so the
            // decorations don't collide (all anchor at the node border).
            val (arrowFrom, arrowTip) = route.sourceArrowDirection()
            val tip = insetTip(from = arrowFrom, tip = arrowTip, by = arrowInset(hasDiamond = hasDiamond, hasDot = sourceOwned))
            renderInlineArrow(from = arrowFrom, tip = tip, style = ArrowStyle.OPEN, theme = theme, builder = builder)
        }
        UmlNavigability.BOTH, UmlNavigability.NEITHER -> {
            // No arrowhead — see class KDoc on [UmlNavigability].
        }
    }

    // Aggregation/composition diamond at the SOURCE end (the "whole"). UML places
    // the rhombus on the aggregating classifier: SHARED → hollow, COMPOSITE →
    // filled. NONE leaves the source end undecorated.
    val diamondStyle =
        when (aggregation) {
            AggregationKind.SHARED -> ArrowStyle.DIAMOND
            AggregationKind.COMPOSITE -> ArrowStyle.DIAMOND_FILLED
            AggregationKind.NONE -> null
        }
    diamondStyle?.let { style ->
        val (diaFrom, diaTip) = route.sourceArrowDirection()
        renderInlineArrow(from = diaFrom, tip = diaTip, style = style, theme = theme, builder = builder)
    }

    // Ownership dots (UML 2.5.1): drawn at the end whose property the opposite classifier owns,
    // behind the diamond at the source end. Also drawn without any arrowhead.
    if (sourceOwned) {
        val (from, tip) = route.sourceArrowDirection()
        ownedDotCenter(
            from = from,
            tip = tip,
            behindDiamond = hasDiamond,
        )?.let { renderOwnedDot(center = it, theme = theme, builder = builder) }
    }
    if (targetOwned) {
        val (from, tip) = route.arrowDirection()
        ownedDotCenter(from = from, tip = tip, behindDiamond = false)?.let { renderOwnedDot(center = it, theme = theme, builder = builder) }
    }

    // Stereotype label takes precedence over association name; name is appended below it
    val centerPlaced = placed?.get(UmlLabelKeys.CENTER)
    if (centerPlaced != null) {
        // Placed by the shared LabelPlacer: the stereotype and the name are lines of one block.
        val r = centerPlaced.rect
        val cx = r.origin.x + r.size.width / 2f
        var y = r.origin.y + CENTER_FIRST_BASELINE
        val hadStereo =
            StereotypeHelper.renderEdgeStereotype(
                element = stereotypable,
                theme = theme,
                builder = builder,
                midX = cx,
                midY = y,
            )
        if (hadStereo) y += CENTER_LINE_STEP
        name?.let { builder.renderEdgeLabelWithHalo(label = it, x = cx, y = y, textAnchor = "middle") }
    } else {
        val (mx, my) = routeLabelMid(route)
        val hadStereo =
            StereotypeHelper.renderEdgeStereotype(
                element = stereotypable,
                theme = theme,
                builder = builder,
                midX = mx,
                midY = my,
            )
        val labelY = if (hadStereo) my + (theme.stereotypes.headerFontSize + 3f) else my
        name?.let { label ->
            renderEdgeLabel(label = label, route = route, theme = theme, builder = builder, overrideY = if (hadStereo) labelY else null)
        }
    }

    // V2.0.44 / V3.0.11 — Multiplicity labels on source and target ends (UML 2.x).
    // Only rendered when the multiplicity is non-trivial (i.e. not exactly "1").
    //
    // V3.0.11 fix: previously both labels used the straight `source→target`
    // tangent, which for orthogonal-rounded routes with a vertical final
    // segment placed the target-end label *below* the arrowhead and inside the
    // target node (Order → OrderItem composition, `1..*` overlapping the
    // OrderItem border). We now use the **first segment tangent** for the
    // source label and the **last segment tangent** for the target label, so
    // labels always offset along their actual edge tail.
    //
    // 16 px along-edge margin keeps the label clear of the arrowhead / node
    // border; 10 px perpendicular offset keeps it off the line itself.
    //
    // V0.17 — role names are rendered alongside the multiplicity at each end.
    // Two-axis separation so the pair never collides regardless of edge
    // orientation: the multiplicity sits on the `+perp` side close to the node
    // (mulMargin); the role name on the `−perp` side a bit further along the
    // edge (roleMargin). For a vertical edge they end up diagonally apart, for a
    // horizontal edge they straddle the line at different along-edge offsets.
    //
    // Bug-fix (fix/uml-association-label-overlap): when several associations
    // from different source classes converge on the same target class close
    // together on its border, their role-name / multiplicity labels used to
    // pile on top of each other (identical bug class as the ERM/Chen
    // cardinality-label hub collision, already fixed there). [sourceStackIndex]
    // / [targetStackIndex] are 0-based sibling indices — assigned once per
    // diagram in `KumlSvgRenderer` by grouping every label-bearing end by
    // `(nodeId, borderFace)` — that add `UML_ENDPOINT_LABEL_STACK_PX` per
    // step to that end's along-edge margins, so converging siblings fan apart
    // instead of stacking. `stackIndex == 0` (the default) reproduces the
    // pre-fix geometry byte-for-byte.
    if (ends.size >= 2 && placed != null) {
        val labels =
            listOf(
                UmlLabelKeys.SOURCE_MULT to ends[0].multiplicityLabel(),
                UmlLabelKeys.SOURCE_ROLE to ends[0].role,
                UmlLabelKeys.TARGET_MULT to ends[1].multiplicityLabel(),
                UmlLabelKeys.TARGET_ROLE to ends[1].role,
            )
        for ((key, text) in labels) {
            val p = placed[key] ?: continue
            if (text == null) continue
            val r = p.rect
            endpointLabel(
                builder = builder,
                x = r.origin.x + r.size.width / 2f,
                y = r.origin.y + r.size.height / 2f + SMALL_BASELINE_SHIFT,
                label = text,
            )
        }
    } else if (ends.size >= 2) {
        val sourceEnd = ends[0]
        val targetEnd = ends[1]
        val mulMargin = 14f
        val roleMargin = 30f
        val perpOff = 10f
        val srcStep = sourceStackIndex.coerceIn(0, UML_ENDPOINT_LABEL_MAX_STACK_INDEX) * UML_ENDPOINT_LABEL_STACK_PX
        val tgtStep = targetStackIndex.coerceIn(0, UML_ENDPOINT_LABEL_MAX_STACK_INDEX) * UML_ENDPOINT_LABEL_STACK_PX

        val (stx, sty) = EdgeLabelGeometry.sourceSegmentTangent(route)
        // A dot behind a diamond reaches 24 px from the border: move the source labels past it.
        val dotShift = if (hasDiamond && sourceOwned) DIAMOND_LEN else 0f
        sourceEnd.multiplicityLabel()?.let { label ->
            val m = mulMargin + srcStep + dotShift
            endpointLabel(
                builder = builder,
                x = route.source.x + stx * m - sty * perpOff,
                y = route.source.y + sty * m + stx * perpOff,
                label = label,
            )
        }
        sourceEnd.role?.let { label ->
            val m = roleMargin + srcStep + dotShift
            endpointLabel(
                builder = builder,
                x = route.source.x + stx * m + sty * perpOff,
                y = route.source.y + sty * m - stx * perpOff,
                label = label,
            )
        }

        val (ttx, tty) = EdgeLabelGeometry.targetSegmentTangent(route)
        targetEnd.multiplicityLabel()?.let { label ->
            val m = mulMargin + tgtStep
            endpointLabel(
                builder = builder,
                x = route.target.x - ttx * m - tty * perpOff,
                y = route.target.y - tty * m + ttx * perpOff,
                label = label,
            )
        }
        targetEnd.role?.let { label ->
            val m = roleMargin + tgtStep
            endpointLabel(
                builder = builder,
                x = route.target.x - ttx * m + tty * perpOff,
                y = route.target.y - tty * m - ttx * perpOff,
                label = label,
            )
        }
    }
}

internal fun renderUmlAssociation(
    rel: UmlAssociation,
    route: EdgeRoute,
    theme: KumlTheme,
    builder: SvgBuilder,
    sourceStackIndex: Int = 0,
    targetStackIndex: Int = 0,
    placed: Map<String, PlacedLabel>? = null,
) = renderAssociationLine(
    ends = rel.ends,
    aggregation = rel.aggregation,
    name = rel.name,
    navigability = rel.navigability(),
    stereotypable = rel,
    fullRoute = route,
    theme = theme,
    builder = builder,
    sourceStackIndex = sourceStackIndex,
    targetStackIndex = targetStackIndex,
    placed = placed,
)

/**
 * Renders a [UmlAssociationClass]'s association line — identical drawing
 * logic to [UmlAssociation] (see [renderAssociationLine] KDoc): the class's
 * own [UmlAssociationClass.navigability] (shared derivation with
 * [UmlAssociation.navigability]), aggregation diamond, name/stereotype
 * label, and endpoint role/multiplicity labels. The dashed tether from this
 * line to the association class's box is a separate draw pass — see
 * [renderUmlAssociationClassTether].
 */
internal fun renderUmlAssociation(
    rel: UmlAssociationClass,
    route: EdgeRoute,
    theme: KumlTheme,
    builder: SvgBuilder,
    sourceStackIndex: Int = 0,
    targetStackIndex: Int = 0,
    placed: Map<String, PlacedLabel>? = null,
) = renderAssociationLine(
    ends = rel.ends,
    aggregation = rel.aggregation,
    name = rel.name,
    navigability = rel.navigability(),
    stereotypable = rel,
    fullRoute = route,
    theme = theme,
    builder = builder,
    sourceStackIndex = sourceStackIndex,
    targetStackIndex = targetStackIndex,
    placed = placed,
)

/**
 * Tether of a [UmlAssociationClass]: a dashed line from the arc-length
 * midpoint of the association line ([from]) to the border of the class box
 * ([to]). UML 2.5 draws this — like a comment anchor — as a plain dashed
 * line: NO arrowhead, NO label, NO new CSS class or theme constant. The
 * visual distinction from [renderUmlCommentLink] is carried by the shape of
 * the two endpoints (a dog-eared note vs. a compartmented class box), not by
 * the line itself — hence reusing the existing `kuml-edge-dashed` class.
 *
 * **fix/edge-svg-element-ids — deliberately no `<g id="…">` wrapper here.**
 * Unlike every other edge renderer, this one draws a second, purely visual
 * decoration of an association *already* rendered (and already wrapped in
 * `<g id="element.id">`) by [dev.kuml.io.svg.EdgeRendererDispatcher] via
 * [renderUmlAssociation] earlier in the same render pass. Wrapping the
 * tether in its own `<g id="element.id">` would duplicate that id on a
 * second `<g>` in the same document — an invalid SVG document. The tether
 * therefore stays unaddressed by its own id; selecting the association
 * class's id already selects the association line it belongs to.
 */
internal fun renderUmlAssociationClassTether(
    from: Point,
    to: Point,
    builder: SvgBuilder,
) {
    builder.tag(
        name = "line",
        attrs =
            mapOf(
                "x1" to fmt(from.x),
                "y1" to fmt(from.y),
                "x2" to fmt(to.x),
                "y2" to fmt(to.y),
                "class" to "kuml-edge-dashed",
            ),
    )
}

/** Draws one qualifier box (UML-0051): a rectangle flush on the classifier, one `name : Type` line per qualifier. */
private fun renderQualifierBox(
    box: UmlQualifierGeometry.Box,
    theme: KumlTheme,
    builder: SvgBuilder,
) {
    val r = box.rect
    builder.tag(
        name = "rect",
        attrs =
            mapOf(
                "class" to "kuml-qualifier",
                "x" to fmt(r.origin.x),
                "y" to fmt(r.origin.y),
                "width" to fmt(r.size.width),
                "height" to fmt(r.size.height),
                "style" to
                    "fill:${(theme.colors.nodeFill ?: theme.colors.background).toHex()};stroke:${theme.colors.border.toHex()};stroke-width:1;",
            ),
    )
    box.lines.forEachIndexed { i, line ->
        val y = r.origin.y + UmlQualifierGeometry.PAD_Y + UmlQualifierGeometry.LINE_H * (i + 1) - 3f
        builder.tag(
            name = "text",
            attrs =
                mapOf(
                    "class" to "kuml-small kuml-qualifier-text",
                    "x" to fmt(r.origin.x + r.size.width / 2f),
                    "y" to fmt(y),
                    "text-anchor" to "middle",
                ),
        ) { text(line) }
    }
}

/**
 * Renders a small endpoint label (multiplicity or role) centred at [x], [y].
 *
 * V0.23.2 — two-pass halo rendering: a `kuml-small-halo` element (background-
 * coloured stroke) is drawn first, then the visible `kuml-small` fill text.
 * This keeps role names ("orders", "items") and multiplicity labels ("0..*",
 * "1..*") readable when the association/link polyline passes directly through
 * or near the label position.
 */

private fun endpointLabel(
    builder: SvgBuilder,
    x: Float,
    y: Float,
    label: String,
) {
    val attrs = mapOf("x" to fmt(x), "y" to fmt(y), "text-anchor" to "middle")
    builder.tag(name = "text", attrs = mapOf("class" to "kuml-small-halo") + attrs) { text(label) }
    builder.tag(name = "text", attrs = mapOf("class" to "kuml-small") + attrs) { text(label) }
}

/**
 * UML Generalization — durchgezogene Linie mit hohlem Dreieck-Pfeilkopf.
 *
 * In V1.1: Wenn [UmlGeneralization.appliedStereotypes] gesetzt sind, wird ein
 * `«stereotype»`-Label am Mittelpunkt gerendert.
 */
internal fun renderUmlGeneralization(
    rel: UmlGeneralization,
    route: EdgeRoute,
    theme: KumlTheme,
    builder: SvgBuilder,
    placed: Map<String, PlacedLabel>? = null,
    drawArrowhead: Boolean = true,
) {
    val (tag, attrs) = EdgePathBuilder.build(route)
    builder.tag(name = tag, attrs = attrs + mapOf("class" to "kuml-edge"))
    val (arrowFrom, arrowTip) = route.arrowDirection()
    if (drawArrowhead) {
        renderInlineArrow(from = arrowFrom, tip = arrowTip, style = ArrowStyle.TRIANGLE, theme = theme, builder = builder)
    }
    if (renderPlacedCenter(placed = placed, stereotypable = rel, fixedLabel = null, name = null, theme = theme, builder = builder)) return
    val (mx, my) = routeLabelMid(route)
    StereotypeHelper.renderEdgeStereotype(element = rel, theme = theme, builder = builder, midX = mx, midY = my)
}

/**
 * UML InterfaceRealization — gestrichelte Linie mit hohlem Dreieck-Pfeilkopf.
 *
 * In V1.1: Wenn [UmlInterfaceRealization.appliedStereotypes] gesetzt sind, wird ein
 * `«stereotype»`-Label am Mittelpunkt gerendert.
 */
internal fun renderUmlInterfaceRealization(
    rel: UmlInterfaceRealization,
    route: EdgeRoute,
    theme: KumlTheme,
    builder: SvgBuilder,
    placed: Map<String, PlacedLabel>? = null,
) {
    val (tag, attrs) = EdgePathBuilder.build(route)
    builder.tag(name = tag, attrs = attrs + mapOf("class" to "kuml-edge-dashed"))
    val (arrowFrom, arrowTip) = route.arrowDirection()
    renderInlineArrow(from = arrowFrom, tip = arrowTip, style = ArrowStyle.TRIANGLE_MUTED, theme = theme, builder = builder)
    if (renderPlacedCenter(placed = placed, stereotypable = rel, fixedLabel = null, name = null, theme = theme, builder = builder)) return
    val (mx, my) = routeLabelMid(route)
    StereotypeHelper.renderEdgeStereotype(element = rel, theme = theme, builder = builder, midX = mx, midY = my)
}

/** UML-0046: a general realization looks exactly like an interface realization (dashed, hollow triangle, no label). */
internal fun renderUmlRealization(
    rel: dev.kuml.uml.UmlRealization,
    route: EdgeRoute,
    theme: KumlTheme,
    builder: SvgBuilder,
    placed: Map<String, PlacedLabel>? = null,
) {
    val (tag, attrs) = EdgePathBuilder.build(route)
    builder.tag(name = tag, attrs = attrs + mapOf("class" to "kuml-edge-dashed"))
    val (arrowFrom, arrowTip) = route.arrowDirection()
    renderInlineArrow(from = arrowFrom, tip = arrowTip, style = ArrowStyle.TRIANGLE_MUTED, theme = theme, builder = builder)
    if (renderPlacedCenter(placed = placed, stereotypable = rel, fixedLabel = null, name = null, theme = theme, builder = builder)) return
    val (mx, my) = routeLabelMid(route)
    StereotypeHelper.renderEdgeStereotype(element = rel, theme = theme, builder = builder, midX = mx, midY = my)
}

/**
 * UML Dependency — gestrichelte Linie mit offenem Pfeilkopf.
 *
 * In V1.1: Wenn [UmlDependency.appliedStereotypes] gesetzt sind, wird ein
 * `«stereotype»`-Label am Mittelpunkt gerendert (über dem Namen, falls vorhanden).
 */
internal fun renderUmlDependency(
    rel: UmlDependency,
    route: EdgeRoute,
    theme: KumlTheme,
    builder: SvgBuilder,
    placed: Map<String, PlacedLabel>? = null,
) {
    val (tag, attrs) = EdgePathBuilder.build(route)
    builder.tag(name = tag, attrs = attrs + mapOf("class" to "kuml-edge-dashed"))
    val (arrowFrom, arrowTip) = route.arrowDirection()
    renderInlineArrow(from = arrowFrom, tip = arrowTip, style = ArrowStyle.OPEN_MUTED, theme = theme, builder = builder)
    if (renderPlacedCenter(
            placed = placed,
            stereotypable = rel,
            fixedLabel = null,
            name = rel.name,
            theme = theme,
            builder = builder,
        )
    ) {
        return
    }
    val (mx, my) = routeLabelMid(route)
    val hadStereo = StereotypeHelper.renderEdgeStereotype(element = rel, theme = theme, builder = builder, midX = mx, midY = my)
    val labelY = if (hadStereo) my + (theme.stereotypes.headerFontSize + 3f) else null
    rel.name?.let { label ->
        renderEdgeLabel(label = label, route = route, theme = theme, builder = builder, overrideY = labelY)
    }
}

/**
 * UML Substitution (UML-0017): dashed line with open arrowhead from the substituting classifier to the contract,
 * labelled `«substitute»`; applied stereotypes are shown above it.
 */
internal fun renderUmlSubstitution(
    rel: UmlSubstitution,
    route: EdgeRoute,
    theme: KumlTheme,
    builder: SvgBuilder,
    placed: Map<String, PlacedLabel>? = null,
) {
    val (tag, attrs) = EdgePathBuilder.build(route)
    builder.tag(name = tag, attrs = attrs + mapOf("class" to "kuml-edge-dashed"))
    val (arrowFrom, arrowTip) = route.arrowDirection()
    renderInlineArrow(from = arrowFrom, tip = arrowTip, style = ArrowStyle.OPEN_MUTED, theme = theme, builder = builder)
    if (renderPlacedCenter(
            placed = placed,
            stereotypable = rel,
            fixedLabel = "«substitute»",
            name = null,
            theme = theme,
            builder = builder,
        )
    ) {
        return
    }
    val (mx, my) = routeLabelMid(route)
    val hadStereo = StereotypeHelper.renderEdgeStereotype(element = rel, theme = theme, builder = builder, midX = mx, midY = my)
    val labelY = if (hadStereo) my + (theme.stereotypes.headerFontSize + 3f) else null
    renderEdgeLabel(label = "«substitute»", route = route, theme = theme, builder = builder, overrideY = labelY)
}

/**
 * UML Manifestation (wave 80): dashed line with open arrowhead from the artifact to the manifested element,
 * labelled `«manifest»` (followed by the name when set); applied stereotypes are shown above it.
 */
internal fun renderUmlManifestation(
    rel: dev.kuml.uml.UmlManifestation,
    route: EdgeRoute,
    theme: KumlTheme,
    builder: SvgBuilder,
    placed: Map<String, PlacedLabel>? = null,
) {
    val (tag, attrs) = EdgePathBuilder.build(route)
    builder.tag(name = tag, attrs = attrs + mapOf("class" to "kuml-edge-dashed"))
    val (arrowFrom, arrowTip) = route.arrowDirection()
    renderInlineArrow(from = arrowFrom, tip = arrowTip, style = ArrowStyle.OPEN_MUTED, theme = theme, builder = builder)
    val label = manifestationLabel(rel)
    if (renderPlacedCenter(
            placed = placed,
            stereotypable = rel,
            fixedLabel = label,
            name = null,
            theme = theme,
            builder = builder,
        )
    ) {
        return
    }
    val (mx, my) = routeLabelMid(route)
    val hadStereo = StereotypeHelper.renderEdgeStereotype(element = rel, theme = theme, builder = builder, midX = mx, midY = my)
    val labelY = if (hadStereo) my + (theme.stereotypes.headerFontSize + 3f) else null
    renderEdgeLabel(label = label, route = route, theme = theme, builder = builder, overrideY = labelY)
}

/**
 * The line from a deployment specification to the artifact it configures (wave D2): dashed, open arrowhead at the
 * artifact, labelled with the specification keyword.
 */
internal fun renderUmlDeploymentSpecLink(
    rel: dev.kuml.uml.UmlDeploymentSpecLink,
    route: EdgeRoute,
    theme: KumlTheme,
    builder: SvgBuilder,
    placed: Map<String, PlacedLabel>? = null,
) {
    val (tag, attrs) = EdgePathBuilder.build(route)
    builder.tag(name = tag, attrs = attrs + mapOf("class" to "kuml-edge-dashed"))
    val (arrowFrom, arrowTip) = route.arrowDirection()
    renderInlineArrow(from = arrowFrom, tip = arrowTip, style = ArrowStyle.OPEN_MUTED, theme = theme, builder = builder)
    val label = dev.kuml.uml.UmlDeploymentSpecification.KEYWORD
    if (renderPlacedCenter(
            placed = placed,
            stereotypable = rel,
            fixedLabel = label,
            name = null,
            theme = theme,
            builder = builder,
        )
    ) {
        return
    }
    val (mx, my) = routeLabelMid(route)
    val hadStereo = StereotypeHelper.renderEdgeStereotype(element = rel, theme = theme, builder = builder, midX = mx, midY = my)
    val labelY = if (hadStereo) my + (theme.stereotypes.headerFontSize + 3f) else null
    renderEdgeLabel(label = label, route = route, theme = theme, builder = builder, overrideY = labelY)
}

/** The label of a manifestation: `«manifest»`, followed by the name when one is set. */
internal fun manifestationLabel(rel: dev.kuml.uml.UmlManifestation): String =
    rel.name?.takeIf { it.isNotBlank() }?.let { "«manifest» $it" } ?: "«manifest»"

/**
 * UML TemplateBinding (UML-0003): dashed line with open arrowhead from the bound element to the template, labelled
 * `«bind»` and, in a second line, the substitutions.
 */
internal fun renderUmlTemplateBinding(
    rel: UmlTemplateBinding,
    route: EdgeRoute,
    theme: KumlTheme,
    builder: SvgBuilder,
    placed: Map<String, PlacedLabel>? = null,
) {
    val (tag, attrs) = EdgePathBuilder.build(route)
    builder.tag(name = tag, attrs = attrs + mapOf("class" to "kuml-edge-dashed"))
    val (arrowFrom, arrowTip) = route.arrowDirection()
    renderInlineArrow(from = arrowFrom, tip = arrowTip, style = ArrowStyle.OPEN_MUTED, theme = theme, builder = builder)
    val rect = placed?.get(UmlLabelKeys.CENTER)?.rect
    val x: Float
    var y: Float
    val step: Float
    if (rect != null) {
        x = rect.origin.x + rect.size.width / 2f
        y = rect.origin.y + CENTER_FIRST_BASELINE
        step = CENTER_LINE_STEP
    } else {
        val (mx, my) = routeLabelMid(route)
        x = mx
        y = my
        step = UNPLACED_BINDING_LINE_STEP
    }
    rel.labelLines().forEach { line ->
        builder.renderEdgeLabelWithHalo(label = line, x = x, y = y, textAnchor = "middle")
        y += step
    }
}

/**
 * UML Connector — durchgezogene Linie ohne Pfeilkopf.
 *
 * In V1.1: Wenn [UmlConnector.appliedStereotypes] gesetzt sind, wird ein
 * `«stereotype»`-Label am Mittelpunkt gerendert.
 */
internal fun renderUmlConnector(
    rel: UmlConnector,
    route: EdgeRoute,
    theme: KumlTheme,
    builder: SvgBuilder,
    placed: Map<String, PlacedLabel>? = null,
) {
    val (tag, attrs) = EdgePathBuilder.build(route)
    builder.tag(name = tag, attrs = attrs + mapOf("class" to "kuml-edge"))
    if (renderPlacedCenter(
            placed = placed,
            stereotypable = rel,
            fixedLabel = null,
            name = rel.name,
            theme = theme,
            builder = builder,
        )
    ) {
        return
    }
    val (mx, my) = routeLabelMid(route)
    val hadStereo = StereotypeHelper.renderEdgeStereotype(element = rel, theme = theme, builder = builder, midX = mx, midY = my)
    val labelY = if (hadStereo) my + (theme.stereotypes.headerFontSize + 3f) else null
    rel.name?.let { label ->
        renderEdgeLabel(label = label, route = route, theme = theme, builder = builder, overrideY = labelY)
    }
}

/**
 * UML Communication Path — durchgezogene Linie ohne Pfeilkopf, wie ein [UmlConnector],
 * aber ohne Stereotyp-Klammern; ein Label erscheint nur bei gesetztem `name`.
 * Delegiert an [renderUmlConnector] (gleiche Linie, gleiche Label-Platzierung).
 */
internal fun renderUmlCommunicationPath(
    rel: dev.kuml.uml.UmlCommunicationPath,
    route: EdgeRoute,
    theme: KumlTheme,
    builder: SvgBuilder,
    placed: Map<String, PlacedLabel>? = null,
) = renderUmlConnector(
    rel =
        UmlConnector(
            id = rel.id,
            end1Id = rel.end1Id,
            end2Id = rel.end2Id,
            name = rel.name,
            metadata = rel.metadata,
            appliedStereotypes = rel.appliedStereotypes,
        ),
    route = route,
    theme = theme,
    builder = builder,
    placed = placed,
)

/**
 * UML Comment anchor link — plain dashed line, no arrowhead, no label.
 *
 * Per the UML spec, the attachment between a [dev.kuml.uml.UmlComment] (note)
 * and the element it annotates carries no semantics beyond "this note
 * describes that element" — so unlike [renderUmlDependency] there is no
 * arrowhead and no room for a name/stereotype label.
 */
internal fun renderUmlCommentLink(
    route: EdgeRoute,
    builder: SvgBuilder,
) {
    val (tag, attrs) = EdgePathBuilder.build(route)
    builder.tag(name = tag, attrs = attrs + mapOf("class" to "kuml-edge-dashed"))
}

/**
 * UML Include — gestrichelte Linie mit offenem Pfeilkopf + festes `«include»`-Label.
 */
internal fun renderUmlInclude(
    rel: UmlInclude,
    route: EdgeRoute,
    theme: KumlTheme,
    builder: SvgBuilder,
    placed: Map<String, PlacedLabel>? = null,
) {
    val (tag, attrs) = EdgePathBuilder.build(route)
    builder.tag(name = tag, attrs = attrs + mapOf("class" to "kuml-edge-dashed"))
    val (arrowFrom, arrowTip) = route.arrowDirection()
    renderInlineArrow(from = arrowFrom, tip = arrowTip, style = ArrowStyle.OPEN_MUTED, theme = theme, builder = builder)
    if (renderPlacedCenter(
            placed = placed,
            stereotypable = null,
            fixedLabel = "«include»",
            name = null,
            theme = theme,
            builder = builder,
        )
    ) {
        return
    }
    renderEdgeLabel(label = "«include»", route = route, theme = theme, builder = builder)
}

/**
 * UML Extend — gestrichelte Linie mit offenem Pfeilkopf + festes `«extend»`-Label.
 */
internal fun renderUmlExtend(
    rel: UmlExtend,
    route: EdgeRoute,
    theme: KumlTheme,
    builder: SvgBuilder,
    placed: Map<String, PlacedLabel>? = null,
) {
    val (tag, attrs) = EdgePathBuilder.build(route)
    builder.tag(name = tag, attrs = attrs + mapOf("class" to "kuml-edge-dashed"))
    val (arrowFrom, arrowTip) = route.arrowDirection()
    renderInlineArrow(from = arrowFrom, tip = arrowTip, style = ArrowStyle.OPEN_MUTED, theme = theme, builder = builder)
    if (renderPlacedCenter(
            placed = placed,
            stereotypable = null,
            fixedLabel = "«extend»",
            name = null,
            theme = theme,
            builder = builder,
        )
    ) {
        return
    }
    renderEdgeLabel(label = "«extend»", route = route, theme = theme, builder = builder)
}

// ── Helpers ───────────────────────────────────────────────────────────────────

/**
 * Draws the centre label block (stereotype line, then name) of an edge at the rectangle the shared LabelPlacer chose.
 * Returns `false` (nothing drawn) when [placed] holds no centre label, so the caller keeps its fixed-offset fallback.
 */
private fun renderPlacedCenter(
    placed: Map<String, PlacedLabel>?,
    stereotypable: Stereotypable?,
    fixedLabel: String?,
    name: String?,
    theme: KumlTheme,
    builder: SvgBuilder,
): Boolean {
    val r = placed?.get(UmlLabelKeys.CENTER)?.rect ?: return false
    val cx = r.origin.x + r.size.width / 2f
    var y = r.origin.y + CENTER_FIRST_BASELINE
    if (stereotypable != null &&
        StereotypeHelper.renderEdgeStereotype(element = stereotypable, theme = theme, builder = builder, midX = cx, midY = y)
    ) {
        y += CENTER_LINE_STEP
    }
    (fixedLabel ?: name)?.let { builder.renderEdgeLabelWithHalo(label = it, x = cx, y = y, textAnchor = "middle") }
    return true
}

/**
 * Returns the polyline midpoint of [route] — `x` and `y - 4 px` (the standard
 * "above the line" offset used for UML edge labels).
 *
 * V2.0.46 — replaces the previous `(source + target) / 2` shortcut, which
 * ignored waypoints on `OrthogonalRounded` / `TreeRounded` routes and dropped
 * labels in empty L-bend whitespace.
 */
internal fun routeLabelMid(route: EdgeRoute): Pair<Float, Float> {
    val a = EdgeLabelGeometry.midAnchor(route)
    return a.x to (a.y - 4f)
}

/**
 * Rendert ein Edge-Label am Mittelpunkt der Kante.
 *
 * [overrideY] erlaubt es dem Aufrufer, die Y-Position zu überschreiben — z.B.
 * wenn ein Stereotyp-Label bereits direkt über dem Namen gerendert wurde.
 *
 * V2.0.46 — Label sitzt auf der echten Polyline-Mitte.
 * V0.23.2 — nutzt [renderEdgeLabelWithHalo] (zwei `<text>`-Elemente) statt
 * eines einzelnen `<text class="kuml-edge-label">`. Damit werden Assoziations-
 * namen ("notifies"), Abhängigkeitsnamen und UC-Stereotypen ("«include»",
 * "«extend»") lesbar, wenn der Kantenstrich genau durch die Label-Mitte läuft.
 */
private fun renderEdgeLabel(
    label: String,
    route: EdgeRoute,
    @Suppress("UNUSED_PARAMETER") theme: KumlTheme,
    builder: SvgBuilder,
    overrideY: Float? = null,
) {
    val (mx, defaultMy) = routeLabelMid(route)
    val my = overrideY ?: defaultMy
    builder.renderEdgeLabelWithHalo(label = label, x = mx, y = my, textAnchor = "middle")
}

/**
 * UML Link — solid line, without an arrowhead unless navigable. Object-diagram instances of an
 * association. Optional `sourceRole` / `targetRole` labels appear near the
 * respective endpoints. If neither role is set, the link is unlabelled.
 *
 * Bug-fix (fix/uml-association-label-overlap): shares the exact single-edge
 * fixed-margin math and converging-hub overlap as [renderUmlAssociation] —
 * several links can converge on one instance box (e.g. one order instance
 * linked from multiple line-item instances). [sourceStackIndex] /
 * [targetStackIndex] apply the identical along-edge fan-out; see
 * [renderUmlAssociation]'s KDoc for the full rationale.
 *
 * A [UmlLink.navigable] link has an open arrowhead at its target end; its target role label is moved along
 * the edge past the arrowhead.
 */
internal fun renderUmlLink(
    rel: UmlLink,
    route: EdgeRoute,
    theme: KumlTheme,
    builder: SvgBuilder,
    sourceStackIndex: Int = 0,
    targetStackIndex: Int = 0,
) {
    val (tag, attrs) = EdgePathBuilder.build(route)
    builder.tag(name = tag, attrs = attrs + mapOf("class" to "kuml-edge"))
    if (rel.navigable) {
        val (arrowFrom, arrowTip) = route.arrowDirection()
        renderInlineArrow(from = arrowFrom, tip = arrowTip, style = ArrowStyle.OPEN, theme = theme, builder = builder)
    }

    val labels =
        umlLinkRoleLabels(rel = rel, route = route, sourceStackIndex = sourceStackIndex, targetStackIndex = targetStackIndex)
    for (label in labels) {
        endpointLabel(builder = builder, x = label.x, y = label.y, label = label.text)
    }
}

/** A role name of an object diagram link at the position it is drawn: [x] is the text centre, [y] its baseline. */
internal class UmlLinkRoleLabel(
    val text: String,
    val x: Float,
    val y: Float,
) {
    /** Font-independent estimate of the area the text covers, matching the sizes of the association label planner. */
    fun estimatedRect(): Rect {
        val width = linkLabelWidth(text)
        return Rect(
            origin = Point(x = x - width / 2f, y = y - LINK_LABEL_ASCENT_PX),
            size = Size(width = width, height = LINK_LABEL_HEIGHT_PX),
        )
    }
}

private const val LINK_LABEL_CHAR_PX = 6f
private const val LINK_LABEL_PAD_PX = 6f
private const val LINK_LABEL_ASCENT_PX = 10f
private const val LINK_LABEL_HEIGHT_PX = 13f

private fun linkLabelWidth(text: String): Float = text.length * LINK_LABEL_CHAR_PX + LINK_LABEL_PAD_PX

/** Positions of the role names of [rel]; shared by [renderUmlLink] and the canvas fit of the renderer (UML-0004). */
internal fun umlLinkRoleLabels(
    rel: UmlLink,
    route: EdgeRoute,
    sourceStackIndex: Int,
    targetStackIndex: Int,
): List<UmlLinkRoleLabel> {
    // Role-Labels werden an die jeweilige Endpoint angesetzt — dieselbe Konvention
    // wie für Multiplizitäts-Labels in [renderUmlAssociation] (V3.0.11): 16 px
    // entlang des ersten/letzten Segments, 10 px perpendikulär. Das hält das
    // Label nah am Klassifikator, dessen Rolle es benennt — die alte 25%/75%-
    // Linearinterpolation legte beide Labels in die Mitte der Edge, sodass z.B.
    // `targetRole = "purchase"` auf einem 60-px-Link erkennbar weit von der
    // Zielinstanz weg saß.
    val margin = 16f
    val perpOff = 10f
    val srcStep = sourceStackIndex.coerceIn(0, UML_ENDPOINT_LABEL_MAX_STACK_INDEX) * UML_ENDPOINT_LABEL_STACK_PX
    val tgtStep = targetStackIndex.coerceIn(0, UML_ENDPOINT_LABEL_MAX_STACK_INDEX) * UML_ENDPOINT_LABEL_STACK_PX
    val labels = ArrayList<UmlLinkRoleLabel>(2)

    rel.sourceRoleName?.let { label ->
        val (tx, ty) = EdgeLabelGeometry.sourceSegmentTangent(route)
        val m = margin + srcStep
        labels +=
            UmlLinkRoleLabel(
                text = label,
                x = route.source.x + tx * m - ty * perpOff,
                y = route.source.y + ty * m + tx * perpOff,
            )
    }

    rel.targetRoleName?.let { label ->
        val (tx, ty) = EdgeLabelGeometry.targetSegmentTangent(route)
        // The label is centred on its x position: past the arrowhead it also needs half its width along the edge.
        val base =
            if (rel.navigable) {
                val head = PortEdgeClamp.ARROW_LEN_PX
                maxOf(margin + head, head + abs(tx) * linkLabelWidth(label) / 2f)
            } else {
                margin
            }
        val m = base + tgtStep
        labels +=
            UmlLinkRoleLabel(
                text = label,
                x = route.target.x - tx * m - ty * perpOff,
                y = route.target.y - ty * m + tx * perpOff,
            )
    }
    return labels
}

/**
 * UML Activity edge — solid line with optional `[guard]` label (V1.1).
 * Dashed for object flow.
 */
internal fun renderUmlActivityEdge(
    rel: UmlActivityEdge,
    route: EdgeRoute,
    theme: KumlTheme,
    builder: SvgBuilder,
    placed: Map<String, PlacedLabel>? = null,
) {
    val (tag, attrs) = EdgePathBuilder.build(route)
    val cls = if (rel.isObjectFlow) "kuml-edge kuml-edge-dashed" else "kuml-edge"
    // UML-0075: the bound pin IDs are written only when set (SvgBuilder escapes the values itself)
    val pinAttrs =
        buildMap {
            rel.sourcePinId?.let { put("data-source-pin", it) }
            rel.targetPinId?.let { put("data-target-pin", it) }
        }
    builder.tag(name = tag, attrs = attrs + mapOf("class" to cls) + pinAttrs)
    val (arrowFrom, arrowTip) = route.arrowDirection()
    renderInlineArrow(from = arrowFrom, tip = arrowTip, style = ArrowStyle.OPEN, theme = theme, builder = builder)
    // UML-0091: `[guard]`, `{weight = n}` or both; the old text for an edge without a weight.
    dev.kuml.uml.activityEdgeLabel(guard = rel.guard, weight = rel.weight)?.let { label ->
        val spot = placed?.get(UmlLabelKeys.CENTER)
        if (spot == null) {
            renderEdgeLabel(label = label, route = route, theme = theme, builder = builder)
        } else {
            // Wave 78: the usual spot was blocked; the text sits in the planned rectangle (wrapped when it is taller than a line).
            val r = spot.rect
            val lines = if (r.size.height > CENTER_LINE_STEP + 1f) UmlAssociationLabelPlan.wrapGuard(label) else listOf(label)
            lines.forEachIndexed { i, line ->
                builder.renderEdgeLabelWithHalo(
                    label = line,
                    x = r.origin.x + r.size.width / 2f,
                    y = r.origin.y + CENTER_FIRST_BASELINE + i * CENTER_LINE_STEP,
                    textAnchor = "middle",
                )
            }
        }
    }
}

private fun fmt(v: Float): String = fmt2(v)
