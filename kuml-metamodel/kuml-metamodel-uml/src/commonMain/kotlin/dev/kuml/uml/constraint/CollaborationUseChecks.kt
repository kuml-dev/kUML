package dev.kuml.uml.constraint

import dev.kuml.core.model.KumlElement
import dev.kuml.uml.UmlClass
import dev.kuml.uml.UmlCollaboration
import dev.kuml.uml.UmlCollaborationUse
import dev.kuml.uml.UmlCollaborationUseOwner
import dev.kuml.uml.UmlComponent
import dev.kuml.uml.UmlInterface
import dev.kuml.uml.UmlTypeRef
import dev.kuml.uml.collaborationUseTargetIds

/**
 * Checks for collaboration uses and representation (UML-0045). Codes: `KUML-UML-E018` (type is not a collaboration of
 * the model), `E019` (bound role is no role of that collaboration), `E020` (bound target is no feature the owner
 * owns), `E021` (use name repeated in one owner), `E022` (representation is no use of the owner), `W017` (role bound
 * more than once in one use), `W018` (target type differs from role type). An unbound role is allowed. Messages name
 * IDs only.
 */
public object CollaborationUseChecks {
    public const val TYPE_UNRESOLVED: String = "KUML-UML-E018"
    public const val ROLE_UNKNOWN: String = "KUML-UML-E019"
    public const val TARGET_UNKNOWN: String = "KUML-UML-E020"
    public const val NAME_REPEATED: String = "KUML-UML-E021"
    public const val REPRESENTATION_UNKNOWN: String = "KUML-UML-E022"
    public const val ROLE_REBOUND: String = "KUML-UML-W017"
    public const val TYPE_MISMATCH: String = "KUML-UML-W018"

    public fun check(elements: List<KumlElement>): List<UmlReferenceFinding> {
        val all = UmlModelWalk.flatten(elements)
        val owners = all.filterIsInstance<UmlCollaborationUseOwner>()
        if (owners.none { it.collaborationUses.isNotEmpty() || it.representationId != null }) return emptyList()
        val collaborations = all.filterIsInstance<UmlCollaboration>().associateBy { it.id }
        val buckets = linkedMapOf<String, MutableList<UmlReferenceFinding>>()
        listOf(TYPE_UNRESOLVED, ROLE_UNKNOWN, TARGET_UNKNOWN, NAME_REPEATED, REPRESENTATION_UNKNOWN, ROLE_REBOUND, TYPE_MISMATCH)
            .forEach { buckets[it] = mutableListOf() }

        fun add(
            code: String,
            subjectId: String,
            message: String,
            isError: Boolean,
        ) {
            buckets.getValue(code) += UmlReferenceFinding(code = code, subjectId = subjectId, message = message, isError = isError)
        }
        for (owner in owners) {
            val targets = collaborationUseTargetIds(owner)
            val types = targetTypes(owner)
            val seenNames = mutableSetOf<String>()
            for (use in owner.collaborationUses) {
                if (!seenNames.add(use.name)) {
                    add(
                        NAME_REPEATED,
                        use.id,
                        "Classifier '${owner.id}': collaboration use name '${use.name.take(MAX_NAME)}' is used twice.",
                        true,
                    )
                }
                checkUse(
                    ownerId = owner.id,
                    use = use,
                    targets = targets,
                    types = types,
                    collaborations = collaborations,
                    add = ::add,
                )
            }
            val representation = owner.representationId
            if (representation != null && owner.collaborationUses.none { it.id == representation }) {
                add(
                    REPRESENTATION_UNKNOWN,
                    owner.id,
                    "Classifier '${owner.id}': representation '${representation.take(MAX_NAME)}' is not one of its collaboration uses.",
                    true,
                )
            }
        }
        return buckets.flatMap { (code, list) -> UmlReferenceChecks.capped(findings = list, code = code) }
    }

    private fun checkUse(
        ownerId: String,
        use: UmlCollaborationUse,
        targets: Set<String>,
        types: Map<String, UmlTypeRef?>,
        collaborations: Map<String, UmlCollaboration>,
        add: (String, String, String, Boolean) -> Unit,
    ) {
        val collaboration = collaborations[use.typeId]
        if (collaboration == null) {
            add(
                TYPE_UNRESOLVED,
                use.id,
                "Collaboration use '${use.id}' of '$ownerId': type '${use.typeId.take(MAX_NAME)}' is not a collaboration of the model.",
                true,
            )
        }
        val roles = collaboration?.roles?.associateBy { it.id }.orEmpty()
        val boundRoles = mutableSetOf<String>()
        for (binding in use.roleBindings) {
            if (collaboration != null && binding.roleId !in roles) {
                add(
                    ROLE_UNKNOWN,
                    use.id,
                    "Collaboration use '${use.id}': '${binding.roleId.take(MAX_NAME)}' is no role of '${collaboration.id}'.",
                    true,
                )
            }
            if (binding.targetId !in targets) {
                add(
                    TARGET_UNKNOWN,
                    use.id,
                    "Collaboration use '${use.id}': '${binding.targetId.take(
                        MAX_NAME,
                    )}' is no feature of '$ownerId' a role can be bound to.",
                    true,
                )
            }
            if (!boundRoles.add(binding.roleId)) {
                add(
                    ROLE_REBOUND,
                    use.id,
                    "Collaboration use '${use.id}': role '${binding.roleId.take(MAX_NAME)}' is bound more than once.",
                    false,
                )
            }
            val roleType = roles[binding.roleId]?.type
            val targetType = types[binding.targetId]
            if (roleType != null &&
                targetType != null &&
                roleType.name.isNotBlank() &&
                targetType.name.isNotBlank() &&
                roleType.name != targetType.name
            ) {
                add(
                    TYPE_MISMATCH,
                    use.id,
                    "Collaboration use '${use.id}': role '${binding.roleId.take(MAX_NAME)}' and its target have different types.",
                    false,
                )
            }
        }
    }

    /** Target id to declared type; a target without a type (a port, a role without a type) maps to null. */
    private fun targetTypes(owner: UmlCollaborationUseOwner): Map<String, UmlTypeRef?> =
        when (owner) {
            is UmlClass -> owner.parts.associate { it.id to it.type } + owner.attributes.associate { it.id to it.type }
            is UmlComponent -> owner.ports.associate { it.id to it.type } + owner.attributes.associate { it.id to it.type }
            is UmlInterface -> owner.attributes.associate { it.id to it.type }
            is UmlCollaboration -> owner.roles.associate { it.id to null }
        }

    private const val MAX_NAME = 80
}
