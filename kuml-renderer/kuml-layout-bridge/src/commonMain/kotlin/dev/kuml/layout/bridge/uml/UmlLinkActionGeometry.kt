package dev.kuml.layout.bridge.uml

import dev.kuml.uml.UmlActivityNode
import dev.kuml.uml.UmlActivityNodeKind
import dev.kuml.uml.associationLinkLabel
import dev.kuml.uml.isAssociationAction

/**
 * Geometry of the four association actions of wave D6 (read link, create link, destroy link, clear association). Each is a
 * rounded rectangle like an action, with a keyword line (`«readLink»`, ...) in a band at the top, the action name (if any) as
 * the title and an association line (`Places`, `Places::customer`, `Places {customer: replaceAll}`). The keyword is a kUML
 * presentation extension, not UML notation; the long OMG names only appear in the data attributes. The band constants are
 * those of the variable actions, so that the families look alike. One place for layout, SVG, Kuiver and LaTeX.
 */
public object UmlLinkActionGeometry {
    /** Height of the keyword band at the top of the node. */
    public const val KEYWORD_BAND: Float = UmlVariableActionGeometry.KEYWORD_BAND

    /** Baseline of the keyword line, from the node top. */
    public const val KEYWORD_BASELINE: Float = UmlVariableActionGeometry.KEYWORD_BASELINE

    /** Line height of an additional body line (second title line). */
    public const val EXTRA_LINE: Float = UmlVariableActionGeometry.EXTRA_LINE

    /** The keyword of [kind] with guillemets, for example `«createLink»`; empty for a kind that is no association action. */
    public fun keyword(kind: UmlActivityNodeKind): String =
        when (kind) {
            UmlActivityNodeKind.READ_LINK -> "«readLink»"
            UmlActivityNodeKind.CREATE_LINK -> "«createLink»"
            UmlActivityNodeKind.DESTROY_LINK -> "«destroyLink»"
            UmlActivityNodeKind.CLEAR_ASSOCIATION -> "«clearAssociation»"
            else -> ""
        }

    /** The `data-kuml-action` attribute value of [kind], for example `create-link`; empty for other kinds. */
    public fun dataAttribute(kind: UmlActivityNodeKind): String =
        when (kind) {
            UmlActivityNodeKind.READ_LINK -> "read-link"
            UmlActivityNodeKind.CREATE_LINK -> "create-link"
            UmlActivityNodeKind.DESTROY_LINK -> "destroy-link"
            UmlActivityNodeKind.CLEAR_ASSOCIATION -> "clear-association"
            else -> ""
        }

    /** The `data-kuml-association` attribute value: the full association name (not shortened beyond the model limit). */
    public fun associationAttribute(node: UmlActivityNode): String = node.associationName?.trim().orEmpty()

    /**
     * The `data-kuml-link-ends` attribute value: every end with its flags, unshortened, as `end[=valuePin][@positionPin][!flag]`
     * entries joined by `;`. The caller escapes it for XML.
     */
    public fun linkEndsAttribute(node: UmlActivityNode): String =
        node.linkEnds.joinToString(";") { end ->
            buildString {
                append(end.endName)
                end.valuePinId?.let { append('=').append(it) }
                end.positionPinId?.let { append('@').append(it) }
                if (end.isReplaceAll) append("!replaceAll")
                if (end.isDestroyDuplicates) append("!destroyDuplicates")
            }
        }

    /** The association line, for example `Places {customer: replaceAll}`; never empty. */
    public fun associationLine(node: UmlActivityNode): String = node.associationLinkLabel()

    /** Title lines: the action name (if any) first, then the association line. Never empty. */
    public fun titleLines(node: UmlActivityNode): List<String> {
        val line = associationLine(node)
        return if (node.name.isNotBlank()) listOf(node.name, line) else listOf(line)
    }

    /** Number of body lines beyond the first title line. */
    public fun extraLineCount(node: UmlActivityNode): Int = if (node.kind.isAssociationAction) titleLines(node).size - 1 else 0

    /** Extra height over a plain action: the keyword band plus one line per additional body line. */
    public fun extraHeight(node: UmlActivityNode): Float = KEYWORD_BAND + extraLineCount(node) * EXTRA_LINE
}
