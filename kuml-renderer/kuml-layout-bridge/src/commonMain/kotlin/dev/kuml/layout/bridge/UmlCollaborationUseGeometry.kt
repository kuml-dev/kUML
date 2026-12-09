package dev.kuml.layout.bridge

import dev.kuml.uml.UmlClass
import dev.kuml.uml.UmlCollaboration
import dev.kuml.uml.UmlCollaborationUseOwner
import dev.kuml.uml.UmlComponent
import dev.kuml.uml.UmlInterface
import dev.kuml.uml.collaborationUseLabel
import dev.kuml.uml.hasRowParts

/**
 * Geometry and text of the collaboration use band at the bottom of a class, interface or component box (UML-0045),
 * shared by the size provider and the SVG renderer so that the room that is reserved is the room that is drawn.
 *
 * Each use is a dashed ellipse holding `name : Collaboration`; the use that is the owner's representation has a
 * `«represents»` line above it. A role binding is a line of text `role -> target` below the ellipse. Only the first use of
 * a class that stacks its parts in a column draws one real line, from the last part down to its ellipse, for the first
 * binding that targets that part: further lines would cross the other parts or ellipses.
 * The character width is a flat estimate, so the result does not depend on a system font.
 */
public object UmlCollaborationUseGeometry {
    public const val TOP_GAP: Float = 14f
    public const val ELLIPSE_H: Float = 28f
    public const val ELLIPSE_PAD_X: Float = 22f
    public const val TEXT_LINE_H: Float = 14f
    public const val USE_GAP: Float = 6f
    public const val REPRESENTS_LINE_H: Float = 14f
    public const val SIDE_PAD: Float = 8f
    public const val BOTTOM_PAD: Float = 6f
    public const val CHAR_PX: Float = 6.6f

    /** Uses beyond this number are not drawn; the cap keeps a huge model from producing a huge box. */
    public const val MAX_USES: Int = 20

    /** Binding lines beyond this number per use are not drawn. */
    public const val MAX_TEXT_LINES: Int = 20

    /** What is drawn for one use. [lineRole] and [linePartId] are both set when the binding is drawn as a real line. */
    public data class Item(
        val useId: String,
        val head: String,
        val textLines: List<String>,
        val isRepresentation: Boolean,
        val lineRole: String? = null,
        val linePartId: String? = null,
    )

    /** The items of [owner]; [collaborations] resolves the used collaboration by id (id -> collaboration). */
    public fun items(
        owner: UmlCollaborationUseOwner,
        collaborations: Map<String, UmlCollaboration>,
    ): List<Item> {
        val features = featureNames(owner)
        val lastColumnPart =
            (owner as? UmlClass)
                ?.takeIf { !it.hasRowParts() }
                ?.parts
                ?.lastOrNull()
                ?.id
        return owner.collaborationUses.take(MAX_USES).mapIndexed { index, use ->
            val collaboration = collaborations[use.typeId]
            val roleNames = collaboration?.roles?.associate { it.id to it.name }.orEmpty()
            var lineRole: String? = null
            var linePartId: String? = null
            val texts = mutableListOf<String>()
            for (binding in use.roleBindings.take(MAX_TEXT_LINES)) {
                val role = roleNames[binding.roleId] ?: tail(binding.roleId)
                if (index == 0 && linePartId == null && lastColumnPart != null && binding.targetId == lastColumnPart) {
                    lineRole = role
                    linePartId = binding.targetId
                } else {
                    texts += "$role -> ${features[binding.targetId] ?: tail(binding.targetId)}"
                }
            }
            Item(
                useId = use.id,
                head = collaborationUseLabel(use = use, collaborationName = collaboration?.name),
                textLines = texts,
                isRepresentation = owner.representationId == use.id,
                lineRole = lineRole,
                linePartId = linePartId,
            )
        }
    }

    /** Height of the band, 0 without items. */
    public fun bandHeight(items: List<Item>): Float =
        if (items.isEmpty()) {
            0f
        } else {
            TOP_GAP + items.sumOf { itemHeight(it).toDouble() }.toFloat() + BOTTOM_PAD
        }

    /** Height of one item: optional `«represents»` line, the ellipse and its text lines, then a gap. */
    public fun itemHeight(item: Item): Float =
        (if (item.isRepresentation) REPRESENTS_LINE_H else 0f) + ELLIPSE_H + item.textLines.size * TEXT_LINE_H + USE_GAP

    /** Width of the ellipse of [item]. */
    public fun ellipseWidth(item: Item): Float = item.head.length * CHAR_PX + 2 * ELLIPSE_PAD_X

    /** Width the band needs, 0 without items. */
    public fun bandWidth(items: List<Item>): Float =
        if (items.isEmpty()) {
            0f
        } else {
            items.maxOf { item -> maxOf(ellipseWidth(item), item.textLines.maxOfOrNull { it.length * CHAR_PX } ?: 0f) } + 2 * SIDE_PAD
        }

    /** Feature id to the name drawn for it: part (name or type), attribute, port or role. */
    private fun featureNames(owner: UmlCollaborationUseOwner): Map<String, String> =
        when (owner) {
            is UmlClass ->
                owner.parts.associate { it.id to it.name.ifEmpty { it.type.name } } +
                    owner.attributes.associate { it.id to it.name }
            is UmlComponent -> owner.ports.associate { it.id to it.name } + owner.attributes.associate { it.id to it.name }
            is UmlInterface -> owner.attributes.associate { it.id to it.name }
            is UmlCollaboration -> owner.roles.associate { it.id to it.name }
        }

    private fun tail(id: String): String = id.substringAfterLast("::")
}
