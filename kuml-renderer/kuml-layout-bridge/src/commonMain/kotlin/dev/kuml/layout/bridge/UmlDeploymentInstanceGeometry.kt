package dev.kuml.layout.bridge

import dev.kuml.uml.UmlDeploymentInstanceKind

/**
 * Geometry of a node or artifact instance (UML-0055), shared by the size provider and the SVG renderer so that the
 * room that is reserved is the room that is drawn. A node instance uses the box of `renderUmlNode` (3D cube), an
 * artifact instance that of `renderUmlArtifact` (dog-eared rectangle); both keep their keyword line («device»,
 * «executionEnvironment», «artifact»), then the underlined header `name : Type`, then an optional body (instance
 * value and slots, one line each) below a divider.
 */
public object UmlDeploymentInstanceGeometry {
    /** Depth of the cube of a node instance, same as a node. */
    public const val NODE_DEPTH: Float = 8f

    /** Size of the dog ear of an artifact instance, same as an artifact. */
    public const val ARTIFACT_EAR: Float = 10f

    public const val BODY_LINE_H: Float = 13f
    public const val BODY_TOP_GAP: Float = 14f
    public const val BODY_BOTTOM_PAD: Float = 8f

    /** More body lines than this are not drawn; the cap keeps a huge model from producing a huge box. */
    public const val MAX_BODY_LINES: Int = 20

    public fun isNodeLike(kind: UmlDeploymentInstanceKind): Boolean = kind != UmlDeploymentInstanceKind.ARTIFACT

    /** The keyword line, or `null` for a plain node. */
    public fun keyword(kind: UmlDeploymentInstanceKind): String? =
        when (kind) {
            UmlDeploymentInstanceKind.NODE -> null
            UmlDeploymentInstanceKind.DEVICE -> "«device»"
            UmlDeploymentInstanceKind.EXECUTION_ENVIRONMENT -> "«executionEnvironment»"
            UmlDeploymentInstanceKind.ARTIFACT -> "«artifact»"
        }

    /** Baseline of the keyword line. */
    public fun keywordBaseline(kind: UmlDeploymentInstanceKind): Float = if (isNodeLike(kind)) NODE_DEPTH + 16f else 20f

    /** Baseline of the header text. */
    public fun titleBaseline(kind: UmlDeploymentInstanceKind): Float =
        when {
            !isNodeLike(kind) -> 36f
            keyword(kind) != null -> NODE_DEPTH + 30f
            else -> NODE_DEPTH + 16f
        }

    /** Where the divider of the body is drawn. */
    public fun headerBottom(kind: UmlDeploymentInstanceKind): Float = titleBaseline(kind) + 8f

    /** Baseline of the first body line. */
    public fun bodyTop(kind: UmlDeploymentInstanceKind): Float = headerBottom(kind) + BODY_TOP_GAP

    /** Height the header and [bodyLines] need (without a minimum). */
    public fun contentHeight(
        kind: UmlDeploymentInstanceKind,
        bodyLines: Int,
    ): Float {
        val n = bodyLines.coerceIn(0, MAX_BODY_LINES)
        return if (n == 0) headerBottom(kind) + BODY_BOTTOM_PAD else bodyTop(kind) + (n - 1) * BODY_LINE_H + BODY_BOTTOM_PAD
    }
}
