package dev.kuml.mcp.tools

import dev.kuml.core.model.KumlElement
import dev.kuml.uml.UmlCollaboration
import dev.kuml.uml.UmlCollaborationUseOwner
import dev.kuml.uml.collaborationUseLabel

/** UML-0045: `name : Collaboration {role->target, ...}` per use of [owner]; empty without uses. Ids only name what is in the model. */
internal fun collaborationUseSummaries(
    owner: UmlCollaborationUseOwner,
    elements: List<KumlElement>,
): List<String> {
    val collaborations = elements.filterIsInstance<UmlCollaboration>().associateBy { it.id }
    return owner.collaborationUses.map { use ->
        val head = collaborationUseLabel(use = use, collaborationName = collaborations[use.typeId]?.name)
        val roles = collaborations[use.typeId]?.roles?.associate { it.id to it.name }.orEmpty()
        if (use.roleBindings.isEmpty()) {
            head
        } else {
            head + " {" +
                use.roleBindings.joinToString(", ") { "${roles[it.roleId] ?: it.roleId}->${it.targetId.substringAfterLast("::")}" } +
                "}"
        }
    }
}

/** The name of the use that represents [owner], or null. */
internal fun representationName(owner: UmlCollaborationUseOwner): String? =
    owner.representationId?.let { id -> owner.collaborationUses.firstOrNull { it.id == id }?.name ?: id }
