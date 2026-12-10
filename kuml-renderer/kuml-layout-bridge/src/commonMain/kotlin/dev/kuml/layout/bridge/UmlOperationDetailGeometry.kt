package dev.kuml.layout.bridge

/**
 * Metrics of the detail lines under an operation (UML-0050): `{parameterSets: …}` and `{method: …}`. The layout bridge
 * and the renderers share these so a box is as high and wide as its drawing.
 */
public object UmlOperationDetailGeometry {
    /** Height of one detail line, a little below [UmlContentSizeProvider.FEATURE_LINE_H] because the text is smaller. */
    public const val LINE_H: Float = 12f

    /** The detail lines start this much right of the signature. */
    public const val INDENT: Float = 16f

    /** Detail text is this share of the body text size; the SVG uses the muted small class, the LaTeX renderer `\footnotesize`. */
    public const val FONT_RATIO: Float = 0.85f

    /** The width the detail [lines] need, indent included, for a body text of [bodyCharPx] per character. */
    public fun width(
        lines: List<String>,
        bodyCharPx: Float,
    ): Int = lines.maxOfOrNull { (it.length * bodyCharPx * FONT_RATIO).toInt() + INDENT.toInt() } ?: 0

    /** The height the detail [lines] add to a box. */
    public fun height(lines: List<String>): Float = lines.size * LINE_H
}
