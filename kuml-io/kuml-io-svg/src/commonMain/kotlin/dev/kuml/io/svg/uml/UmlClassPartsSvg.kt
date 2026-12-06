package dev.kuml.io.svg.uml

import dev.kuml.io.svg.SvgBuilder
import dev.kuml.io.svg.fmt2
import dev.kuml.layout.Point
import dev.kuml.layout.Rect
import dev.kuml.layout.Size
import dev.kuml.layout.bridge.UmlPartsRowGeometry
import dev.kuml.uml.UmlConnector
import dev.kuml.uml.UmlPart
import dev.kuml.uml.partLabel

// Parts of a class (UML-0009). The constants and the width estimate mirror `UmlContentSizeProvider`
// (PART_*, BODY_CHAR_PX); they are copied because kuml-io-svg mirrors layout math instead of importing it.

internal const val PART_TOP_GAP = 10f
private const val PART_GAP = 10f
private const val PART_SIDE_PAD = 14f
private const val PART_H = 28f
private const val PART_TEXT_PAD_X = 10f
private const val PART_MIN_W = 60f
private const val PART_CHAR_PX = 6.6f
private const val PART_TEXT_BASELINE = 18f
private const val BRACKET_OFFSET = 8f
private const val BRACKET_STEP = 6f
private const val BRACKET_MAX_STEPS = 3
private const val BRACKET_EDGE_MARGIN = 4f
private const val LABEL_GAP = 4f

/** Lowers the baseline so a name sits vertically centred in the narrow gap between two parts. */
private const val LABEL_BASELINE_SHIFT = 3.5f

private fun partWidth(part: UmlPart): Float = maxOf(PART_MIN_W, (partLabel(part).length * PART_CHAR_PX).toInt() + 2 * PART_TEXT_PAD_X)

/** Part ID to its rectangle in the local frame of the class box; parts are stacked and centred, starting at [top]. */
internal fun partRects(
    parts: List<UmlPart>,
    width: Float,
    top: Float,
): Map<String, Rect> {
    val out = LinkedHashMap<String, Rect>()
    var y = top
    for (part in parts) {
        val w = minOf(partWidth(part), maxOf(width - 2 * PART_SIDE_PAD, 0f))
        out[part.id] = Rect(origin = Point(x = (width - w) / 2f, y = y), size = Size(width = w, height = PART_H))
        y += PART_H + PART_GAP
    }
    return out
}

/**
 * UML-0034: part ID to its rectangle when the parts sit side by side (`partsLayout(PartsLayout.ROW)`): left to right in
 * declaration order, the whole row centred in [width]. The gaps and the room for brackets come from the shared
 * [UmlPartsRowGeometry], which the size provider uses too.
 */
internal fun partRowRects(
    parts: List<UmlPart>,
    connectors: List<UmlConnector>,
    width: Float,
    top: Float,
): Map<String, Rect> {
    val widths = parts.map { partWidth(it) }
    val row = UmlPartsRowGeometry.layout(widths = widths, spans = UmlPartsRowGeometry.spans(parts = parts, connectors = connectors))
    val left = maxOf((width - row.contentWidth) / 2f, 0f)
    val out = LinkedHashMap<String, Rect>()
    for ((i, part) in parts.withIndex()) {
        out[part.id] = Rect(origin = Point(x = left + row.xs[i], y = top), size = Size(width = widths[i], height = PART_H))
    }
    return out
}

/**
 * UML-0034: connectors of a row of parts. Neighbours get a straight horizontal line from the middle of the right edge to
 * the middle of the left edge, the name centred above it; all others an orthogonal bracket below the row, the name under
 * its horizontal line.
 */
internal fun SvgBuilder.drawPartRowConnectors(
    parts: List<UmlPart>,
    connectors: List<UmlConnector>,
    rects: Map<String, Rect>,
) {
    if (rects.isEmpty()) return
    val index = parts.withIndex().associate { (i, part) -> part.id to i }
    var brackets = 0
    for (connector in connectors.take(UmlPartsRowGeometry.MAX_CONNECTORS)) {
        val first = index[connector.end1Id] ?: continue
        val second = index[connector.end2Id] ?: continue
        if (first == second) continue
        val left = rects[parts[minOf(first, second)].id] ?: continue
        val right = rects[parts[maxOf(first, second)].id] ?: continue
        val points: List<Point>
        val labelAt: Point
        if (maxOf(first, second) - minOf(first, second) == 1) {
            val y = left.origin.y + left.size.height / 2f
            points = listOf(Point(x = left.origin.x + left.size.width, y = y), Point(x = right.origin.x, y = y))
            labelAt = Point(x = (points[0].x + points[1].x) / 2f, y = y - UmlPartsRowGeometry.LABEL_PAD)
        } else {
            val bottom = left.origin.y + left.size.height
            val lineY = bottom + UmlPartsRowGeometry.bracketOffset(brackets)
            brackets++
            val xa = left.origin.x + left.size.width / 2f
            val xb = right.origin.x + right.size.width / 2f
            points = listOf(Point(x = xa, y = bottom), Point(x = xa, y = lineY), Point(x = xb, y = lineY), Point(x = xb, y = bottom))
            labelAt = Point(x = (xa + xb) / 2f, y = lineY + BRACKET_LABEL_BASELINE)
        }
        tag(
            name = "polyline",
            attrs =
                mapOf(
                    "points" to points.joinToString(" ") { "${fmt2(it.x)},${fmt2(it.y)}" },
                    "class" to "kuml-connector",
                    "fill" to "none",
                ),
        )
        val name = connector.name
        if (!name.isNullOrBlank()) {
            tag(
                name = "text",
                attrs =
                    mapOf(
                        "class" to "kuml-connector-label",
                        "x" to fmt2(labelAt.x),
                        "y" to fmt2(labelAt.y),
                        "text-anchor" to "middle",
                    ),
            ) { text(name) }
        }
    }
}

/** Baseline of a bracket name under its horizontal line. */
private const val BRACKET_LABEL_BASELINE = 10f

internal fun SvgBuilder.drawParts(
    parts: List<UmlPart>,
    rects: Map<String, Rect>,
) {
    for (part in parts) {
        val rect = rects[part.id] ?: continue
        tag(
            name = "rect",
            attrs =
                mapOf(
                    "x" to fmt2(rect.origin.x),
                    "y" to fmt2(rect.origin.y),
                    "width" to fmt2(rect.size.width),
                    "height" to fmt2(rect.size.height),
                    "class" to "kuml-class kuml-part",
                ),
        )
        tag(
            name = "text",
            attrs =
                mapOf(
                    "class" to "kuml-body",
                    "x" to fmt2(rect.origin.x + rect.size.width / 2f),
                    "y" to fmt2(rect.origin.y + PART_TEXT_BASELINE),
                    "text-anchor" to "middle",
                ),
        ) { text(partLabel(part)) }
    }
}

/**
 * Connectors between two parts of the same class. Neighbouring parts get a straight vertical line; all others
 * an orthogonal bracket on the right, offset per further bracket.
 */
internal fun SvgBuilder.drawPartConnectors(
    connectors: List<UmlConnector>,
    rects: Map<String, Rect>,
    classWidth: Float,
) {
    if (rects.isEmpty()) return
    val order = rects.keys.withIndex().associate { (index, id) -> id to index }
    val boxes = rects.values.toList()
    val maxRight = boxes.maxOf { it.origin.x + it.size.width }
    var brackets = 0
    for (connector in connectors.take(MAX_INTERNAL_CONNECTORS)) {
        val first = order[connector.end1Id] ?: continue
        val second = order[connector.end2Id] ?: continue
        if (first == second) continue
        val upper = boxes[minOf(first, second)]
        val lower = boxes[maxOf(first, second)]
        val points: List<Point>
        val labelAt: Point
        // The name sits beside the line, not on it: right of a straight line, left of a bracket (inside the box).
        val labelAnchor: String
        if (maxOf(first, second) - minOf(first, second) == 1) {
            val from = Point(x = upper.origin.x + upper.size.width / 2f, y = upper.origin.y + upper.size.height)
            val to = Point(x = lower.origin.x + lower.size.width / 2f, y = lower.origin.y)
            points = listOf(from, to)
            labelAt = Point(x = from.x + LABEL_GAP, y = (from.y + to.y) / 2f + LABEL_BASELINE_SHIFT)
            labelAnchor = "start"
        } else {
            val offset = BRACKET_OFFSET + BRACKET_STEP * minOf(brackets, BRACKET_MAX_STEPS)
            val x = minOf(maxRight + offset, classWidth - BRACKET_EDGE_MARGIN)
            brackets++
            val fromY = upper.origin.y + upper.size.height / 2f
            val toY = lower.origin.y + lower.size.height / 2f
            points =
                listOf(
                    Point(x = upper.origin.x + upper.size.width, y = fromY),
                    Point(x = x, y = fromY),
                    Point(x = x, y = toY),
                    Point(x = lower.origin.x + lower.size.width, y = toY),
                )
            labelAt = Point(x = x - LABEL_GAP, y = (fromY + toY) / 2f + LABEL_BASELINE_SHIFT)
            labelAnchor = "end"
        }
        tag(
            name = "polyline",
            attrs =
                mapOf(
                    "points" to points.joinToString(" ") { "${fmt2(it.x)},${fmt2(it.y)}" },
                    "class" to "kuml-connector",
                    "fill" to "none",
                ),
        )
        val name = connector.name
        if (!name.isNullOrBlank()) {
            tag(
                name = "text",
                attrs =
                    mapOf(
                        "class" to "kuml-connector-label",
                        "x" to fmt2(labelAt.x),
                        "y" to fmt2(labelAt.y),
                        "text-anchor" to labelAnchor,
                    ),
            ) { text(name) }
        }
    }
}
