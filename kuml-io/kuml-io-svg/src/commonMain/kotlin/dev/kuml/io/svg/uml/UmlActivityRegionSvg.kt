package dev.kuml.io.svg.uml

import dev.kuml.io.svg.SvgBuilder
import dev.kuml.io.svg.fmt2
import dev.kuml.layout.bridge.uml.UmlActivityFrameGeometry as Geo

// Interruptible regions and structured activity nodes (UML-0093). The shapes come from the [Geo.Plan]; every function
// writes nothing for a plan without regions, structured nodes or bolts, so a diagram without them stays byte-identical.
// All text goes through [SvgBuilder.text] (it escapes), all attribute values through [SvgBuilder.tag] (it escapes too).

/** Dashed rounded rectangles of the regions, below the nodes (no fill, so what lies below stays visible). */
internal fun renderUmlActivityRegions(
    builder: SvgBuilder,
    plan: Geo.Plan,
    padding: Float,
) {
    for (region in plan.regions) {
        val r = region.rect
        builder.tag(
            name = "g",
            attrs = mapOf("id" to "umlActivityRegion:${region.id}", "class" to "kuml-activity-region"),
        ) {
            tag(
                name = "rect",
                attrs =
                    mapOf(
                        "x" to fmt2(r.origin.x + padding),
                        "y" to fmt2(r.origin.y + padding),
                        "width" to fmt2(r.size.width),
                        "height" to fmt2(r.size.height),
                        "rx" to fmt2(Geo.REGION_RADIUS),
                        "ry" to fmt2(Geo.REGION_RADIUS),
                        "fill" to "none",
                        "stroke" to Geo.REGION_COLOR,
                        "stroke-width" to fmt2(Geo.REGION_STROKE),
                        "stroke-dasharray" to Geo.REGION_DASH,
                        "class" to "kuml-activity-region-box",
                    ),
            )
        }
    }
}

/** Outline and header band of the structured nodes, outer before inner, below the child nodes. */
internal fun renderUmlStructuredNodes(
    builder: SvgBuilder,
    plan: Geo.Plan,
    padding: Float,
) {
    for (s in plan.structured) {
        val r = s.rect
        val x = r.origin.x + padding
        val y = r.origin.y + padding
        val w = r.size.width
        val rad = Geo.STRUCT_RADIUS
        val head = s.headerHeight
        if (s.isExpansion) {
            // UML 2.5.1 16.12: a dashed rounded frame, without header band and separator.
            builder.tag(
                name = "g",
                attrs = mapOf("id" to "umlStructuredNode:${s.id}", "class" to "kuml-expansion-region"),
            ) {
                tag(
                    name = "rect",
                    attrs =
                        mapOf(
                            "x" to fmt2(x),
                            "y" to fmt2(y),
                            "width" to fmt2(w),
                            "height" to fmt2(r.size.height),
                            "rx" to fmt2(Geo.REGION_RADIUS),
                            "ry" to fmt2(Geo.REGION_RADIUS),
                            "fill" to "none",
                            "stroke" to Geo.STRUCT_COLOR,
                            "stroke-width" to fmt2(Geo.STRUCT_STROKE),
                            "stroke-dasharray" to Geo.REGION_DASH,
                            "class" to "kuml-expansion-region-box",
                        ),
                )
            }
            continue
        }
        builder.tag(
            name = "g",
            attrs = mapOf("id" to "umlStructuredNode:${s.id}", "class" to "kuml-structured-node"),
        ) {
            tag(
                name = "path",
                attrs =
                    mapOf(
                        "d" to
                            "M${fmt2(x)} ${fmt2(y + head)} V${fmt2(y + rad)} Q${fmt2(x)} ${fmt2(y)} ${fmt2(x + rad)} ${fmt2(y)} " +
                            "H${fmt2(x + w - rad)} Q${fmt2(x + w)} ${fmt2(y)} ${fmt2(x + w)} ${fmt2(y + rad)} V${fmt2(y + head)} Z",
                        "fill" to Geo.STRUCT_HEADER_FILL,
                        "stroke" to "none",
                        "class" to "kuml-structured-node-header-band",
                    ),
            )
            tag(
                name = "rect",
                attrs =
                    mapOf(
                        "x" to fmt2(x),
                        "y" to fmt2(y),
                        "width" to fmt2(w),
                        "height" to fmt2(r.size.height),
                        "rx" to fmt2(rad),
                        "ry" to fmt2(rad),
                        "fill" to "none",
                        "stroke" to Geo.STRUCT_COLOR,
                        "stroke-width" to fmt2(Geo.STRUCT_STROKE),
                        "class" to "kuml-structured-node-box",
                    ),
            )
            tag(
                name = "line",
                attrs =
                    mapOf(
                        "x1" to fmt2(x),
                        "y1" to fmt2(y + head),
                        "x2" to fmt2(x + w),
                        "y2" to fmt2(y + head),
                        "stroke" to Geo.STRUCT_COLOR,
                        "stroke-width" to "1",
                    ),
            )
        }
    }
}

/** The lightning bolt of every interrupting edge, over the edges; never rotated, only moved. */
internal fun renderUmlInterruptBolts(
    builder: SvgBuilder,
    plan: Geo.Plan,
    padding: Float,
) {
    for (mark in plan.interrupts) {
        val tx = mark.center.x + padding - Geo.BOLT_W / 2f
        val ty = mark.center.y + padding - Geo.BOLT_H / 2f
        builder.tag(
            name = "g",
            attrs =
                mapOf(
                    "id" to "umlInterruptBolt:${mark.edgeId}",
                    "class" to "kuml-interrupt-bolt",
                    "transform" to "translate(${fmt2(tx)},${fmt2(ty)})",
                ),
        ) {
            tag(
                name = "path",
                attrs =
                    mapOf(
                        "d" to Geo.BOLT_PATH,
                        "fill" to Geo.BOLT_COLOR,
                        "stroke" to "#ffffff",
                        "stroke-width" to "1",
                        "stroke-linejoin" to "round",
                    ),
            )
        }
    }
}

/** Region names and the headers of the structured nodes, over every edge so that no line runs through a name. */
internal fun renderUmlActivityClusterHeaders(
    builder: SvgBuilder,
    plan: Geo.Plan,
    padding: Float,
) {
    for (region in plan.regions) {
        if (region.labelLines.isEmpty()) continue
        val r = region.rect
        builder.tag(
            name = "g",
            attrs =
                mapOf(
                    "id" to "umlActivityRegionName:${region.id}",
                    "class" to "kuml-activity-region-name",
                ),
        ) {
            if (region.labelKnockout) {
                for (box in Geo.regionLabelLineRects(region)) {
                    tag(
                        name = "rect",
                        attrs =
                            mapOf(
                                "class" to "kuml-activity-region-name-bg",
                                "x" to fmt2(box.origin.x + padding),
                                "y" to fmt2(box.origin.y + padding),
                                "width" to fmt2(box.size.width),
                                "height" to fmt2(box.size.height),
                                "fill" to "#ffffff",
                                "stroke" to "none",
                            ),
                    ) {}
                }
            }
            val atEnd = region.labelAlign == Geo.HeaderAlign.END
            tag(
                name = "text",
                attrs =
                    buildMap {
                        put("class", "kuml-small")
                        put("fill", Geo.REGION_COLOR)
                        put("style", "font-size:11px;font-style:italic")
                        if (atEnd) put("text-anchor", "end")
                    },
            ) {
                region.labelLines.forEachIndexed { i, line ->
                    tag(
                        name = "tspan",
                        attrs =
                            mapOf(
                                "x" to
                                    fmt2(
                                        // START keeps the exact float expression of earlier output (byte identical).
                                        if (atEnd) Geo.regionLabelX(region) + padding else r.origin.x + padding + Geo.REGION_PAD,
                                    ),
                                "y" to fmt2(r.origin.y + padding + 13f + i * Geo.REGION_HEAD),
                            ),
                    ) { text(line) }
                }
            }
        }
    }
    for (s in plan.structured) {
        if (s.isExpansion) {
            renderExpansionHeader(builder = builder, band = s, padding = padding)
            continue
        }
        val r = s.rect
        val centred = s.labelAlign == Geo.HeaderAlign.CENTER
        // CENTER keeps the exact float expression of the output before UML-0094 (byte-identical).
        val cx = if (centred) r.origin.x + padding + r.size.width / 2f else Geo.structLabelX(s) + padding
        val anchor =
            when (s.labelAlign) {
                Geo.HeaderAlign.CENTER -> "middle"
                Geo.HeaderAlign.START -> "start"
                Geo.HeaderAlign.END -> "end"
            }
        val y = r.origin.y + padding
        builder.tag(
            name = "g",
            attrs = mapOf("id" to "umlStructuredNodeHeader:${s.id}", "class" to "kuml-structured-node-header"),
        ) {
            val lineBg = if (s.labelKnockout) Geo.structLabelLineRects(s) else emptyList()

            fun lineBackground(i: Int) {
                val box = lineBg.getOrNull(i) ?: return
                tag(
                    name = "rect",
                    attrs =
                        mapOf(
                            "class" to "kuml-structured-node-label-line-bg",
                            "x" to fmt2(box.origin.x + padding),
                            "y" to fmt2(box.origin.y + padding),
                            "width" to fmt2(box.size.width),
                            "height" to fmt2(box.size.height),
                            "fill" to Geo.STRUCT_HEADER_FILL,
                            "stroke" to "none",
                        ),
                ) {}
            }
            lineBackground(0)
            tag(
                name = "text",
                attrs =
                    mapOf(
                        "class" to "kuml-small",
                        "text-anchor" to anchor,
                        "x" to fmt2(cx),
                        "y" to fmt2(y + 13f),
                        "style" to "font-size:11px",
                    ),
            ) { text(Geo.STRUCT_LABEL) }
            lineBackground(1)
            tag(
                name = "text",
                attrs =
                    mapOf(
                        "class" to "kuml-title",
                        "text-anchor" to anchor,
                        "x" to fmt2(cx),
                        "y" to fmt2(y + 29f),
                        "style" to "font-size:13px;font-weight:600;font-style:normal",
                    ),
            ) { text(s.name) }
        }
    }
}

/** `<<mode>>` and, if set, the name of an expansion region, at the top left of its frame. */
private fun renderExpansionHeader(
    builder: SvgBuilder,
    band: Geo.StructuredBand,
    padding: Float,
) {
    val x = band.rect.origin.x + padding + Geo.REGION_PAD
    val y = band.rect.origin.y + padding
    builder.tag(
        name = "g",
        attrs = mapOf("id" to "umlStructuredNodeHeader:${band.id}", "class" to "kuml-structured-node-header"),
    ) {
        tag(
            name = "text",
            attrs =
                mapOf(
                    "class" to "kuml-small",
                    "fill" to Geo.STRUCT_COLOR,
                    "x" to fmt2(x),
                    "y" to fmt2(y + 17f),
                    "style" to "font-size:11px",
                ),
        ) { text(band.keyword) }
        if (band.name.isNotBlank()) {
            tag(
                name = "text",
                attrs =
                    mapOf(
                        "class" to "kuml-title",
                        "text-anchor" to "start",
                        "x" to fmt2(x),
                        "y" to fmt2(y + 31f),
                        "style" to "font-size:12px;font-weight:700;font-style:normal",
                    ),
            ) { text(band.name) }
        }
    }
}

/** The cell rows of the expansion nodes, over frames and edges; two separator lines make the three cells. */
internal fun renderUmlExpansionNodes(
    builder: SvgBuilder,
    plan: Geo.Plan,
    padding: Float,
) {
    for (s in plan.structured) {
        for (glyph in s.expansion) {
            val x = glyph.rect.origin.x + padding
            val y = glyph.rect.origin.y + padding
            val w = glyph.rect.size.width
            val h = glyph.rect.size.height
            builder.tag(
                name = "g",
                attrs = mapOf("id" to "umlExpansionNode:${glyph.id}", "class" to "kuml-expansion-node"),
            ) {
                tag(
                    name = "rect",
                    attrs =
                        mapOf(
                            "x" to fmt2(x),
                            "y" to fmt2(y),
                            "width" to fmt2(w),
                            "height" to fmt2(h),
                            "fill" to "#ffffff",
                            "stroke" to Geo.STRUCT_COLOR,
                            "stroke-width" to "1.25",
                        ),
                )
                for (i in 1 until Geo.EXPANSION_CELLS) {
                    val offset = i * Geo.EXPANSION_CELL
                    tag(
                        name = "line",
                        attrs =
                            mapOf(
                                "x1" to fmt2(if (glyph.vertical) x else x + offset),
                                "y1" to fmt2(if (glyph.vertical) y + offset else y),
                                "x2" to fmt2(if (glyph.vertical) x + w else x + offset),
                                "y2" to fmt2(if (glyph.vertical) y + offset else y + h),
                                "stroke" to Geo.STRUCT_COLOR,
                                "stroke-width" to "1.25",
                            ),
                    )
                }
            }
        }
    }
}
