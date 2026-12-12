package dev.kuml.layout.bridge.uml

import dev.kuml.layout.Point

/**
 * Geometry of the rake symbol of a call behavior action (UML-0083). One place for SVG, LaTeX and Kuiver, so the
 * renderers cannot drift apart. The rake sits in the lower right corner of the node: a stem going down from the
 * middle of a bar, and two tines at the ends of the bar. All coordinates are node coordinates (origin at the node's
 * top left corner).
 */
public object UmlCallBehaviorGeometry {
    /** Width and height of the rake. */
    public const val RAKE_SIZE: Float = 12f

    /** Distance from the right node edge to the right end of the rake (the rake starts `RAKE_SIZE + RAKE_INSET_RIGHT` from it). */
    public const val RAKE_INSET_RIGHT: Float = 10f

    /** Distance from the bottom node edge to the bottom end of the rake. */
    public const val RAKE_INSET_BOTTOM: Float = 8f

    /** Height of the bar below the top of the rake. */
    public const val RAKE_BAR_Y: Float = 4f

    /** Extra width a call behavior node gets over an action with the same label. */
    public const val WIDTH_EXTRA: Float = 24f

    /** Minimum height of a call behavior node. */
    public const val MIN_HEIGHT: Float = 48f

    /**
     * The four line segments of the rake (stem, bar, left tine, right tine) for a node of [w] by [h]. Empty if [w] or
     * [h] is not a finite positive number (hostile size, no NaN in the output).
     */
    public fun rakeSegments(
        w: Float,
        h: Float,
    ): List<Pair<Point, Point>> {
        if (!w.isFinite() || !h.isFinite() || w <= 0f || h <= 0f) return emptyList()
        val x0 = w - (RAKE_SIZE + RAKE_INSET_RIGHT)
        val y0 = h - (RAKE_SIZE + RAKE_INSET_BOTTOM)
        val barY = y0 + RAKE_BAR_Y
        val bottom = y0 + RAKE_SIZE
        val x1 = x0 + RAKE_SIZE
        return listOf(
            Point(x = x0 + RAKE_SIZE / 2f, y = y0) to Point(x = x0 + RAKE_SIZE / 2f, y = bottom),
            Point(x = x0, y = barY) to Point(x = x1, y = barY),
            Point(x = x0, y = barY) to Point(x = x0, y = bottom),
            Point(x = x1, y = barY) to Point(x = x1, y = bottom),
        )
    }
}
