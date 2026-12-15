package dev.kuml.layout.bridge.uml

import dev.kuml.layout.Point
import dev.kuml.layout.Size
import dev.kuml.layout.bridge.ActTextWrap
import dev.kuml.uml.UmlActivityNode
import dev.kuml.uml.UmlActivityNodeKind

/**
 * Geometry of the event actions of UML conformance wave 79 (UML 2.5.1 figure 16.35): the send signal action (convex
 * pentagon, tip on the right), the accept event action (rectangle with a notch on the left) and the accept time event
 * action (hourglass with the label below). One place for layout, SVG and Kuiver, so the renderers cannot drift apart.
 * The numbers equal the SysML 2 shapes of wave C2, so both languages draw the same symbol. All coordinates are node
 * coordinates (origin at the node's top left corner).
 */
public object UmlEventActionGeometry {
    /** Depth of the tip (send signal) or the notch (accept event). */
    public const val NOTCH: Float = 14f

    /** Minimum width of a send signal or accept event node. */
    public const val SIGNAL_MIN_WIDTH: Float = 120f

    /** Minimum height of a send signal or accept event node (one label line). */
    public const val SIGNAL_MIN_HEIGHT: Float = 48f

    /** Line height of the label lines inside a signal shape. */
    public const val SIGNAL_LINE: Float = 16f

    /** Vertical padding of a signal shape around its label lines (top and bottom together). */
    public const val SIGNAL_V_PAD: Float = 24f

    /** Horizontal padding of a signal shape around its label (left and right together, notch excluded). */
    public const val SIGNAL_H_PAD: Float = 24f

    /** Width of the hourglass of an accept time event action. */
    public const val HOURGLASS_W: Float = 20f

    /** Height of the hourglass of an accept time event action. */
    public const val HOURGLASS_H: Float = 28f

    /** Gap between the hourglass and the first label line. */
    public const val TIME_LABEL_GAP: Float = 4f

    /** Font size of the label under the hourglass. */
    public const val TIME_FONT: Float = 11f

    /** Line height of the label under the hourglass. */
    public const val TIME_LINE: Float = 13f

    /** Width per character of the 11 px label under the hourglass (estimate). */
    public const val TIME_CHAR_PX: Float = 6.2f

    /**
     * Outline of a send signal ([send] = `true`) or accept event action of [w] by [h], clockwise from the top left
     * corner. The tip or notch is at most a third of the width deep.
     */
    public fun signalOutline(
        w: Float,
        h: Float,
        send: Boolean,
    ): List<Point> {
        val n = minOf(NOTCH, w / 3f)
        return if (send) {
            listOf(Point(x = 0f, y = 0f), Point(x = w - n, y = 0f), Point(x = w, y = h / 2f), Point(x = w - n, y = h), Point(x = 0f, y = h))
        } else {
            listOf(Point(x = 0f, y = 0f), Point(x = w, y = 0f), Point(x = w, y = h), Point(x = 0f, y = h), Point(x = n, y = h / 2f))
        }
    }

    /** Horizontal centre of the label inside a signal shape of width [w]: the middle of the area left of the tip or right of the notch. */
    public fun signalTextCentre(
        w: Float,
        send: Boolean,
    ): Float {
        val n = minOf(NOTCH, w / 3f)
        return if (send) (w - n) / 2f else (w + n) / 2f
    }

    /**
     * Label lines of a send signal or accept event action: the wrapped [displayName], then the wrapped signal name if
     * the node has its own name and the signal differs from it. Never empty.
     */
    public fun signalLines(
        node: UmlActivityNode,
        displayName: String,
    ): List<String> {
        val signal = node.signalName?.take(UmlActivityNode.MAX_EVENT_TEXT_CHARS)
        val lines = ActTextWrap.signalLines(name = displayName, signal = if (node.name.isBlank()) null else signal)
        return lines.ifEmpty { listOf("") }
    }

    /** Number of leading lines of [signalLines] that show the name; the lines after them show the signal. */
    public fun nameLineCount(displayName: String): Int = ActTextWrap.signalLines(name = displayName, signal = null).size.coerceAtLeast(1)

    /** Label lines under the hourglass of an accept time event action: the name (if any, at most 2 lines), then the time expression. */
    public fun timeLines(node: UmlActivityNode): List<String> =
        ActTextWrap
            .timeEventLines(
                name = node.name,
                time = node.timeExpression?.take(UmlActivityNode.MAX_EVENT_TEXT_CHARS),
            ).all
            .ifEmpty { listOf("") }

    /** Upper and lower triangle of the hourglass, centred at the top of a node of width [w]. */
    public fun hourglass(w: Float): Pair<List<Point>, List<Point>> {
        val x0 = (w - HOURGLASS_W) / 2f
        val mid = Point(x = x0 + HOURGLASS_W / 2f, y = HOURGLASS_H / 2f)
        val upper = listOf(Point(x = x0, y = 0f), Point(x = x0 + HOURGLASS_W, y = 0f), mid)
        val lower = listOf(mid, Point(x = x0 + HOURGLASS_W, y = HOURGLASS_H), Point(x = x0, y = HOURGLASS_H))
        return upper to lower
    }

    /** Baseline of label line [index] under the hourglass. */
    public fun timeBaseline(index: Int): Float = HOURGLASS_H + TIME_LABEL_GAP + TIME_FONT + index * TIME_LINE

    /** Size of an accept time event node with [lines] label lines: hourglass plus the label below. */
    public fun timeSize(lines: List<String>): Size {
        val labelW = (lines.maxOfOrNull { it.length } ?: 0) * TIME_CHAR_PX + 8f
        return Size(
            width = maxOf(HOURGLASS_W, labelW),
            height = HOURGLASS_H + TIME_LABEL_GAP + TIME_FONT + (lines.size - 1).coerceAtLeast(0) * TIME_LINE + 4f,
        )
    }

    /** Size of a signal shape whose longest label line is [textWidth] wide, with [lineCount] lines. */
    public fun signalSize(
        textWidth: Float,
        lineCount: Int,
    ): Size =
        Size(
            width = maxOf(SIGNAL_MIN_WIDTH, textWidth + SIGNAL_H_PAD + NOTCH),
            height = maxOf(SIGNAL_MIN_HEIGHT, lineCount.coerceAtLeast(1) * SIGNAL_LINE + SIGNAL_V_PAD),
        )

    /** `true` for the send signal shape, `false` for accept event; only meaningful for these two kinds. */
    public fun isSend(kind: UmlActivityNodeKind): Boolean = kind == UmlActivityNodeKind.SEND_SIGNAL
}
