package dev.kuml.layout.bridge.uml

import dev.kuml.layout.Point
import dev.kuml.uml.UmlExceptionHandler
import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.sqrt

/**
 * Geometry of data store nodes and exception handlers (wave D1, UML 2.5.1 16.3 and 16.11). One place for layout, SVG,
 * Kuiver and LaTeX, so the renderers cannot drift apart (pattern of [UmlEventActionGeometry]). No JVM-only API: this is
 * common code.
 *
 * An exception handler is drawn as a zigzag ("lightning") line from the protected node to the input pin of the handler
 * body, with an open arrowhead at the pin and the exception types as label. The zigzag is a small saw tooth on the
 * longest segment of the route only; it is clearly different from the single filled lightning bolt of an interrupting
 * edge (`kuml-interrupt-bolt`), which is a filled symbol on a solid line.
 */
public object UmlExceptionHandlerGeometry {
    /** Layout edge ID prefix of a handler; the full ID is `umlHandler:` + the handler ID. */
    public const val EDGE_ID_PREFIX: String = "umlHandler:"

    /** Half height of the saw tooth: the line swings this far to each side of the axis. */
    public const val AMPLITUDE: Float = 5f

    /** Length of one full tooth (two half waves). The real period is stretched a little so that whole teeth fill the segment. */
    public const val PERIOD: Float = 10f

    /** Straight stretch at each end of the zigzag segment. */
    public const val STRAIGHT_END: Float = 12f

    /** Minimum length of the zigzag segment: two straight ends plus three full teeth. Shorter segments are drawn straight. */
    public const val MIN_SEGMENT: Float = 2 * STRAIGHT_END + 3 * PERIOD

    /** Gap between the zigzag swing and the label. */
    public const val LABEL_GAP: Float = 4f

    /** Longest label that is drawn; longer ones end in an ellipsis. */
    public const val LABEL_MAX_CHARS: Int = 40

    /** Straight stub in front of the exception input pin (room for the arrowhead). */
    public const val PIN_STUB: Float = 16f

    /** How far the route drops below the protected node before it turns sideways towards the pin. */
    public const val EXIT_DROP: Float = 20f

    /** Length of the open arrowhead arms. */
    public const val ARROW_LENGTH: Float = 10f

    /** Half opening of the arrowhead. */
    public const val ARROW_HALF_WIDTH: Float = 5f

    /** The layout edge ID of [handler]. */
    public fun edgeId(handler: UmlExceptionHandler): String = EDGE_ID_PREFIX + handler.id

    /** The exception types of [handler] joined by `, `, shortened to [LABEL_MAX_CHARS] characters (an ellipsis replaces the rest). */
    public fun label(handler: UmlExceptionHandler): String = shorten(handler.exceptionTypes.joinToString(", "))

    /** The same list in full, for `<title>` and tooltips. */
    public fun fullTypes(handler: UmlExceptionHandler): String = handler.exceptionTypes.joinToString(", ")

    /** Control characters become spaces; text longer than [LABEL_MAX_CHARS] is cut and ends in `…`. */
    public fun shorten(raw: String): String {
        val clean = raw.map { if (it.isISOControl() || it == '\u2028' || it == '\u2029') ' ' else it }.joinToString("")
        if (clean.length <= LABEL_MAX_CHARS) return clean
        var cut = LABEL_MAX_CHARS - 1
        if (cut > 0 && clean[cut - 1].isHighSurrogate()) cut--
        return clean.substring(0, cut) + "…"
    }

    /** The points of the polyline [route] with the zigzag inserted into its longest segment. */
    public fun zigzag(route: List<Point>): List<Point> {
        if (route.size < 2) return route
        var best = 0
        var bestLen = -1f
        for (i in 0 until route.size - 1) {
            val l = length(a = route[i], b = route[i + 1])
            if (l > bestLen) {
                bestLen = l
                best = i
            }
        }
        if (bestLen < MIN_SEGMENT) return route
        val a = route[best]
        val b = route[best + 1]
        val ux = (b.x - a.x) / bestLen
        val uy = (b.y - a.y) / bestLen
        // Normal (left of the direction of travel in screen coordinates).
        val nx = -uy
        val ny = ux
        val span = bestLen - 2 * STRAIGHT_END
        val teeth = floor(span / PERIOD).toInt().coerceAtLeast(3)
        val half = span / (2 * teeth)
        val out = ArrayList<Point>(route.size + 2 * teeth + 2)
        out += route.subList(0, best + 1)
        out += along(a = a, ux = ux, uy = uy, d = STRAIGHT_END)
        for (i in 1 until 2 * teeth) {
            val sign = if (i % 2 == 1) 1f else -1f
            val d = STRAIGHT_END + i * half
            out += Point(x = a.x + ux * d + nx * AMPLITUDE * sign, y = a.y + uy * d + ny * AMPLITUDE * sign)
        }
        out += along(a = a, ux = ux, uy = uy, d = bestLen - STRAIGHT_END)
        out += route.subList(best + 1, route.size)
        return out
    }

    /** Where the label goes: centre of the longest segment of [route], moved off the line, and whether that segment is horizontal. */
    public fun labelAnchor(route: List<Point>): LabelAnchor? {
        if (route.size < 2) return null
        var best = 0
        var bestLen = -1f
        for (i in 0 until route.size - 1) {
            val l = length(a = route[i], b = route[i + 1])
            if (l > bestLen) {
                bestLen = l
                best = i
            }
        }
        val a = route[best]
        val b = route[best + 1]
        val dx = b.x - a.x
        val dy = b.y - a.y
        val horizontal = abs(dx) >= abs(dy) * 2f
        val mx = (a.x + b.x) / 2f
        val my = (a.y + b.y) / 2f
        val off = AMPLITUDE + LABEL_GAP
        if (horizontal) return LabelAnchor(point = Point(x = mx, y = my - off - 2f), horizontal = true)
        // Vertical or diagonal: the text starts right of the line, on the normal that points right.
        val l = length(a = a, b = b).coerceAtLeast(0.001f)
        var nx = -dy / l
        var ny = dx / l
        if (nx < 0f) {
            nx = -nx
            ny = -ny
        }
        return LabelAnchor(point = Point(x = mx + nx * off, y = my + ny * off + 4f), horizontal = false)
    }

    /** The two arms of the open arrowhead at [tip], for a line arriving from [from]; `null` for a zero-length line. */
    public fun arrowArms(
        from: Point,
        tip: Point,
    ): Pair<Point, Point>? {
        val l = length(a = from, b = tip)
        if (l < 0.001f) return null
        val ux = (tip.x - from.x) / l
        val uy = (tip.y - from.y) / l
        val bx = tip.x - ux * ARROW_LENGTH
        val by = tip.y - uy * ARROW_LENGTH
        return Point(x = bx - uy * ARROW_HALF_WIDTH, y = by + ux * ARROW_HALF_WIDTH) to
            Point(x = bx + uy * ARROW_HALF_WIDTH, y = by - ux * ARROW_HALF_WIDTH)
    }

    /** Anchor of a handler label: the point and whether the carrying segment runs horizontally (text above) or vertically (text right). */
    public data class LabelAnchor(
        val point: Point,
        val horizontal: Boolean,
    )

    private fun along(
        a: Point,
        ux: Float,
        uy: Float,
        d: Float,
    ) = Point(x = a.x + ux * d, y = a.y + uy * d)

    private fun length(
        a: Point,
        b: Point,
    ): Float {
        val dx = b.x - a.x
        val dy = b.y - a.y
        return sqrt(dx * dx + dy * dy)
    }
}

/** Geometry of the data store node (wave D1): a rectangle with a stereotype line `«datastore»` above the name. */
public object UmlDataStoreGeometry {
    /** The stereotype line text. */
    public const val STEREOTYPE: String = "«datastore»"

    /** Height of the stereotype line that the box grows by. */
    public const val STEREOTYPE_LINE_HEIGHT: Float = 16f

    /** Baseline offset of the stereotype line below the top of the box. */
    public const val STEREOTYPE_BASELINE: Float = 15f
}
