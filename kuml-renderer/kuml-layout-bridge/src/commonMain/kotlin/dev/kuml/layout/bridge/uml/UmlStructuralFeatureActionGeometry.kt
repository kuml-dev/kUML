package dev.kuml.layout.bridge.uml

import dev.kuml.uml.UmlActivityNode
import dev.kuml.uml.UmlActivityNodeKind
import dev.kuml.uml.isStructuralFeatureAction
import dev.kuml.uml.structuralFeatureLabel

/**
 * Geometry of the four structural feature actions of wave D5 (read, clear, add value, remove value). Each is a rounded
 * rectangle like an action, with a keyword line (`«readFeature»`, ...) in a band at the top, the action name (if any) as
 * the title and a feature line (`Class::feature {replaceAll}`). The keyword is a kUML presentation extension, not UML
 * notation; the long OMG names only appear in the data attributes. The band constants are those of the variable actions,
 * so that the two families look alike. One place for layout, SVG, Kuiver and LaTeX.
 */
public object UmlStructuralFeatureActionGeometry {
    /** Height of the keyword band at the top of the node. */
    public const val KEYWORD_BAND: Float = UmlVariableActionGeometry.KEYWORD_BAND

    /** Baseline of the keyword line, from the node top. */
    public const val KEYWORD_BASELINE: Float = UmlVariableActionGeometry.KEYWORD_BASELINE

    /** Line height of an additional body line (second title line). */
    public const val EXTRA_LINE: Float = UmlVariableActionGeometry.EXTRA_LINE

    /** The keyword of [kind] with guillemets, for example `«readFeature»`; empty for a kind that is no structural feature action. */
    public fun keyword(kind: UmlActivityNodeKind): String =
        when (kind) {
            UmlActivityNodeKind.READ_STRUCTURAL_FEATURE -> "«readFeature»"
            UmlActivityNodeKind.CLEAR_STRUCTURAL_FEATURE -> "«clearFeature»"
            UmlActivityNodeKind.ADD_STRUCTURAL_FEATURE_VALUE -> "«addFeatureValue»"
            UmlActivityNodeKind.REMOVE_STRUCTURAL_FEATURE_VALUE -> "«removeFeatureValue»"
            else -> ""
        }

    /** The `data-kuml-action` attribute value of [kind], for example `add-structural-feature-value`; empty for other kinds. */
    public fun dataAttribute(kind: UmlActivityNodeKind): String =
        when (kind) {
            UmlActivityNodeKind.READ_STRUCTURAL_FEATURE -> "read-structural-feature"
            UmlActivityNodeKind.CLEAR_STRUCTURAL_FEATURE -> "clear-structural-feature"
            UmlActivityNodeKind.ADD_STRUCTURAL_FEATURE_VALUE -> "add-structural-feature-value"
            UmlActivityNodeKind.REMOVE_STRUCTURAL_FEATURE_VALUE -> "remove-structural-feature-value"
            else -> ""
        }

    /** The `data-kuml-feature` attribute value, `Class::feature`. */
    public fun featureAttribute(node: UmlActivityNode): String = node.structuralFeatureLabel()

    private fun flag(node: UmlActivityNode): String? =
        when {
            node.kind == UmlActivityNodeKind.ADD_STRUCTURAL_FEATURE_VALUE && node.isReplaceAll -> "{replaceAll}"
            node.kind == UmlActivityNodeKind.REMOVE_STRUCTURAL_FEATURE_VALUE && node.isRemoveDuplicates -> "{removeDuplicates}"
            else -> null
        }

    /** The feature line: `Class::feature` plus the flag, for example `Order::items {replaceAll}`; never empty. */
    public fun featureLine(node: UmlActivityNode): String = listOfNotNull(node.structuralFeatureLabel(), flag(node)).joinToString(" ")

    /** Title lines: the action name (if any) first, then the feature line. Never empty. */
    public fun titleLines(node: UmlActivityNode): List<String> {
        val line = featureLine(node)
        return if (node.name.isNotBlank()) listOf(node.name, line) else listOf(line)
    }

    /** Number of body lines beyond the first title line. */
    public fun extraLineCount(node: UmlActivityNode): Int = if (node.kind.isStructuralFeatureAction) titleLines(node).size - 1 else 0

    /** Extra height over a plain action: the keyword band plus one line per additional body line. */
    public fun extraHeight(node: UmlActivityNode): Float = KEYWORD_BAND + extraLineCount(node) * EXTRA_LINE
}
