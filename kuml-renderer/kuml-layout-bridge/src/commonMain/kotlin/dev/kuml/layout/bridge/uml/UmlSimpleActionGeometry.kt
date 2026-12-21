package dev.kuml.layout.bridge.uml

import dev.kuml.uml.UmlActivity
import dev.kuml.uml.UmlActivityNode
import dev.kuml.uml.UmlActivityNodeKind
import dev.kuml.uml.displayName
import dev.kuml.uml.isSimpleAction

/**
 * Geometry of the six simple actions of wave D3 (create object, destroy object, read self, value specification, raise
 * exception, broadcast signal). Each is a rounded rectangle like an action, with a keyword line (`«create»`, ...) in a
 * band at the top and the title below. One place for layout, SVG, Kuiver and LaTeX, so the renderers cannot drift apart.
 * Broadcast signal is a rounded rectangle with a keyword, not the pentagon of the send signal action.
 */
public object UmlSimpleActionGeometry {
    /** Height of the keyword band at the top of the node. */
    public const val KEYWORD_BAND: Float = 16f

    /** Baseline of the keyword line, from the node top. */
    public const val KEYWORD_BASELINE: Float = 13f

    /** Line height of an additional body line (second title line, flag line). */
    public const val EXTRA_LINE: Float = 16f

    /** The keyword of [kind] with guillemets, for example `«create»`; empty for a kind that is no simple action. */
    public fun keyword(kind: UmlActivityNodeKind): String =
        when (kind) {
            UmlActivityNodeKind.CREATE_OBJECT -> "«create»"
            UmlActivityNodeKind.DESTROY_OBJECT -> "«destroy»"
            UmlActivityNodeKind.READ_SELF -> "«readSelf»"
            UmlActivityNodeKind.VALUE_SPECIFICATION -> "«value»"
            UmlActivityNodeKind.RAISE_EXCEPTION -> "«raise»"
            UmlActivityNodeKind.BROADCAST_SIGNAL -> "«broadcast»"
            else -> ""
        }

    /** The `data-kuml-action` attribute value of [kind], for example `create-object`; empty for other kinds. */
    public fun dataAttribute(kind: UmlActivityNodeKind): String =
        when (kind) {
            UmlActivityNodeKind.CREATE_OBJECT -> "create-object"
            UmlActivityNodeKind.DESTROY_OBJECT -> "destroy-object"
            UmlActivityNodeKind.READ_SELF -> "read-self"
            UmlActivityNodeKind.VALUE_SPECIFICATION -> "value-specification"
            UmlActivityNodeKind.RAISE_EXCEPTION -> "raise-exception"
            UmlActivityNodeKind.BROADCAST_SIGNAL -> "broadcast-signal"
            else -> ""
        }

    private fun payload(node: UmlActivityNode): String? =
        when (node.kind) {
            UmlActivityNodeKind.CREATE_OBJECT -> node.classifierName
            UmlActivityNodeKind.VALUE_SPECIFICATION -> node.valueText
            UmlActivityNodeKind.BROADCAST_SIGNAL -> node.signalName
            else -> null
        }?.take(UmlActivityNode.MAX_EVENT_TEXT_CHARS)

    /**
     * Title lines: the display name (the payload for an empty name) first; if the node has its own name and the payload
     * differs, the payload follows as a second line in body font. Never empty.
     */
    public fun titleLines(
        node: UmlActivityNode,
        activitiesById: Map<String, UmlActivity>,
    ): List<String> {
        val title = node.displayName(activitiesById)
        val payload = payload(node)
        return if (node.name.isNotBlank() && !payload.isNullOrBlank() && payload != node.name) listOf(title, payload) else listOf(title)
    }

    /** The flag line of a destroy object action (`{destroyLinks}`, ...), or `null` without a set flag. */
    public fun flagLine(node: UmlActivityNode): String? =
        when {
            node.kind != UmlActivityNodeKind.DESTROY_OBJECT -> null
            node.isDestroyLinks && node.isDestroyOwnedObjects -> "{destroyLinks, destroyOwnedObjects}"
            node.isDestroyLinks -> "{destroyLinks}"
            node.isDestroyOwnedObjects -> "{destroyOwnedObjects}"
            else -> null
        }

    /** Number of body lines beyond the first title line: the payload line and the flag line. */
    public fun extraLineCount(
        node: UmlActivityNode,
        activitiesById: Map<String, UmlActivity>,
    ): Int {
        if (!node.kind.isSimpleAction) return 0
        return (titleLines(node = node, activitiesById = activitiesById).size - 1) + (if (flagLine(node) != null) 1 else 0)
    }

    /** Extra height over a plain action: the keyword band plus one line per additional body line. */
    public fun extraHeight(
        node: UmlActivityNode,
        activitiesById: Map<String, UmlActivity>,
    ): Float = KEYWORD_BAND + extraLineCount(node = node, activitiesById = activitiesById) * EXTRA_LINE
}
