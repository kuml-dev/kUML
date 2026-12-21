package dev.kuml.layout.bridge.uml

import dev.kuml.uml.UmlActivity
import dev.kuml.uml.UmlActivityNode
import dev.kuml.uml.UmlActivityNodeKind
import dev.kuml.uml.isVariableAction
import dev.kuml.uml.variableOf

/**
 * Geometry of the four variable actions of wave D4 (read variable, add variable value, remove variable value, clear
 * variable). Each is a rounded rectangle like an action, with a keyword line (`«readVariable»`, ...) in a band at the
 * top, the action name (if any) as the title and a variable line (`name {replaceAll}`). One place for layout, SVG,
 * Kuiver and LaTeX, so the renderers cannot drift apart. The keywords are deliberately long, so that they stay free of
 * the keywords of later structural feature actions.
 */
public object UmlVariableActionGeometry {
    /** Height of the keyword band at the top of the node. */
    public const val KEYWORD_BAND: Float = 16f

    /** Baseline of the keyword line, from the node top. */
    public const val KEYWORD_BASELINE: Float = 13f

    /** Line height of an additional body line (second title line). */
    public const val EXTRA_LINE: Float = 16f

    /** The keyword of [kind] with guillemets, for example `«readVariable»`; empty for a kind that is no variable action. */
    public fun keyword(kind: UmlActivityNodeKind): String =
        when (kind) {
            UmlActivityNodeKind.READ_VARIABLE -> "«readVariable»"
            UmlActivityNodeKind.ADD_VARIABLE_VALUE -> "«addVariableValue»"
            UmlActivityNodeKind.REMOVE_VARIABLE_VALUE -> "«removeVariableValue»"
            UmlActivityNodeKind.CLEAR_VARIABLE -> "«clearVariable»"
            else -> ""
        }

    /** The `data-kuml-action` attribute value of [kind], for example `add-variable-value`; empty for other kinds. */
    public fun dataAttribute(kind: UmlActivityNodeKind): String =
        when (kind) {
            UmlActivityNodeKind.READ_VARIABLE -> "read-variable"
            UmlActivityNodeKind.ADD_VARIABLE_VALUE -> "add-variable-value"
            UmlActivityNodeKind.REMOVE_VARIABLE_VALUE -> "remove-variable-value"
            UmlActivityNodeKind.CLEAR_VARIABLE -> "clear-variable"
            else -> ""
        }

    /** The `data-kuml-variable` attribute value: the ID of the variable, or empty if the node names none. */
    public fun variableAttribute(node: UmlActivityNode): String = node.variableId.orEmpty()

    /** The flag text of the node: `replaceAll` or `removeDuplicates`, or `null` without a set flag. */
    private fun flag(node: UmlActivityNode): String? =
        when {
            node.kind == UmlActivityNodeKind.ADD_VARIABLE_VALUE && node.isReplaceAll -> "{replaceAll}"
            node.kind == UmlActivityNodeKind.REMOVE_VARIABLE_VALUE && node.isRemoveDuplicates -> "{removeDuplicates}"
            else -> null
        }

    /** The variable line: the variable name plus the flag, for example `items {replaceAll}`; never empty. */
    public fun variableLine(
        node: UmlActivityNode,
        activitiesById: Map<String, UmlActivity>,
    ): String {
        val name = node.variableOf(activitiesById)?.name?.take(UmlActivityNode.MAX_EVENT_TEXT_CHARS) ?: node.variableId.orEmpty()
        return listOfNotNull(name.ifBlank { "?" }, flag(node)).joinToString(" ")
    }

    /**
     * Title lines: with an own action name that name first and the variable line second; without an action name the
     * variable line alone (nothing is shown twice). Never empty.
     */
    public fun titleLines(
        node: UmlActivityNode,
        activitiesById: Map<String, UmlActivity>,
    ): List<String> {
        val line = variableLine(node = node, activitiesById = activitiesById)
        return if (node.name.isNotBlank()) listOf(node.name, line) else listOf(line)
    }

    /** Number of body lines beyond the first title line. */
    public fun extraLineCount(
        node: UmlActivityNode,
        activitiesById: Map<String, UmlActivity>,
    ): Int {
        if (!node.kind.isVariableAction) return 0
        return titleLines(node = node, activitiesById = activitiesById).size - 1
    }

    /** Extra height over a plain action: the keyword band plus one line per additional body line. */
    public fun extraHeight(
        node: UmlActivityNode,
        activitiesById: Map<String, UmlActivity>,
    ): Float = KEYWORD_BAND + extraLineCount(node = node, activitiesById = activitiesById) * EXTRA_LINE
}
