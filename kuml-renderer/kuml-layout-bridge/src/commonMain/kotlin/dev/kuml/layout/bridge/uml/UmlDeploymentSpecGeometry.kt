package dev.kuml.layout.bridge.uml

/**
 * Geometry of a deployment specification box (wave D2, UML 2.5.1 19.3.2). Shared by the layout (box size) and the
 * renderers, so that the box and its text cannot drift apart. The lines of the compartment come from
 * `UmlDeploymentSpecification.compartmentLines()`. Common code, no JVM-only API.
 */
public object UmlDeploymentSpecGeometry {
    /** Baseline of the keyword line. */
    public const val KEYWORD_Y: Float = 18f

    /** Baseline of the name line. */
    public const val NAME_Y: Float = 34f

    /** Distance from the name baseline to the divider. */
    public const val DIVIDER_GAP: Float = 8f

    /** Distance from the divider to the first compartment baseline. */
    public const val FIRST_LINE_GAP: Float = 14f

    /** Distance between two compartment baselines. */
    public const val LINE_HEIGHT: Float = 13f

    /** Space below the last line. */
    public const val BOTTOM_PAD: Float = 10f

    /** Left inset of the compartment text. */
    public const val TEXT_INSET: Float = 8f

    /** Box height for [lines] compartment lines. */
    public fun height(lines: Int): Float = if (lines <= 0) NAME_Y + 14f else lineY(lines - 1) + BOTTOM_PAD

    /** Baseline of compartment line [index] (0-based). */
    public fun lineY(index: Int): Float = NAME_Y + DIVIDER_GAP + FIRST_LINE_GAP + index * LINE_HEIGHT

    /** Y of the divider line. */
    public const val DIVIDER_Y: Float = NAME_Y + DIVIDER_GAP
}
