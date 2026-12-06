package dev.kuml.layout.bridge

import dev.kuml.uml.UmlConnector
import dev.kuml.uml.UmlPart

/**
 * Geometry of the parts of a class drawn side by side (UML-0034, `partsLayout(PartsLayout.ROW)`), shared by the size
 * provider and the SVG renderer so that the box that is reserved is the box that is drawn.
 *
 * Parts run left to right in declaration order. The gap between two neighbours is at least [MIN_GAP] and grows with the
 * name of a connector between them ([CHAR_PX] per character plus [LABEL_PAD] on both sides). A connector between parts
 * that are not neighbours is a bracket below the row; its horizontal line lies [bracketOffset] under the parts.
 * The character width is a flat estimate, so the result does not depend on a system font.
 */
public object UmlPartsRowGeometry {
    public const val MIN_GAP: Float = 30f
    public const val CHAR_PX: Float = 6.6f
    public const val LABEL_PAD: Float = 4f
    public const val BRACKET_BASE: Float = 8f
    public const val BRACKET_STEP: Float = 6f
    public const val BRACKET_BOTTOM: Float = 4f
    public const val BRACKET_MAX_STEPS: Int = 3

    /** Room under the lowest bracket line for the name of a bracket, which sits below its own line. */
    public const val BRACKET_LABEL_ROOM: Float = 12f

    /** Connectors beyond this number are not drawn, like the column layout's cap. */
    public const val MAX_CONNECTORS: Int = 500

    /** A connector between the parts at index [from] and [to] (`from != to`) and the length of its name. */
    public data class Span(
        val from: Int,
        val to: Int,
        val nameLength: Int,
    ) {
        val isNeighbour: Boolean get() = kotlin.math.abs(from - to) == 1
    }

    /** x of every part (left edge, relative to the left end of the row), width of the row and room below the row. */
    public data class Row(
        val xs: List<Float>,
        val contentWidth: Float,
        val bracketDepth: Float,
    )

    /** The connectors of [connectors] whose two ends are parts of [parts], in declaration order. */
    public fun spans(
        parts: List<UmlPart>,
        connectors: List<UmlConnector>,
    ): List<Span> {
        val index = parts.withIndex().associate { (i, part) -> part.id to i }
        return connectors.take(MAX_CONNECTORS).mapNotNull { c ->
            val first = index[c.end1Id] ?: return@mapNotNull null
            val second = index[c.end2Id] ?: return@mapNotNull null
            if (first == second) null else Span(from = first, to = second, nameLength = c.name?.length ?: 0)
        }
    }

    /** Offset of the horizontal line of the bracket with the (0-based) number [n] below the parts. */
    public fun bracketOffset(n: Int): Float = BRACKET_BASE + BRACKET_STEP * minOf(n, BRACKET_MAX_STEPS)

    /** Lays out parts of the given [widths] with the [spans] between them. */
    public fun layout(
        widths: List<Float>,
        spans: List<Span>,
    ): Row {
        val gaps = FloatArray(maxOf(widths.size - 1, 0)) { MIN_GAP }
        for (span in spans.filter { it.isNeighbour && it.nameLength > 0 }) {
            val i = minOf(span.from, span.to)
            gaps[i] = maxOf(gaps[i], span.nameLength * CHAR_PX + 2 * LABEL_PAD)
        }
        val xs = ArrayList<Float>(widths.size)
        var x = 0f
        for ((i, w) in widths.withIndex()) {
            xs += x
            x += w + (gaps.getOrNull(i) ?: 0f)
        }
        val brackets = spans.filter { !it.isNeighbour }
        val depth =
            if (brackets.isEmpty()) {
                0f
            } else {
                val named = brackets.any { it.nameLength > 0 }
                bracketOffset(brackets.size - 1) + BRACKET_BOTTOM + if (named) BRACKET_LABEL_ROOM else 0f
            }
        return Row(xs = xs, contentWidth = x, bracketDepth = depth)
    }
}
