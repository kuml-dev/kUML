package dev.kuml.uml

import dev.kuml.core.model.KumlMetaValue
import kotlinx.serialization.EncodeDefault
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.Serializable

// ── Collaboration ─────────────────────────────────────────────────────────────

/**
 * A UML 2.x collaboration — a structured description of how a set of roles
 * cooperate to fulfil a particular purpose.
 *
 * Renders as a dashed ellipse with the collaboration name centred inside
 * (standard UML 2.5 notation). Roles are modelled as [UmlCollaborationRole]
 * instances; connector rendering between roles and participants is deferred
 * to Ticket 4 (SoaML pilot).
 *
 * Implements [Stereotypable] so that `stereotype("ServiceContract")` works
 * in Ticket 4 without a refactor.
 *
 * @property roles The collaboration roles that define the participating parts.
 */
@Serializable
@OptIn(ExperimentalSerializationApi::class)
public data class UmlCollaboration(
    override val id: String,
    override val name: String,
    override val visibility: Visibility = Visibility.PUBLIC,
    val roles: List<UmlCollaborationRole> = emptyList(),
    override val stereotypes: List<String> = emptyList(),
    override val metadata: Map<String, KumlMetaValue> = emptyMap(),
    override val appliedStereotypes: List<AppliedStereotype> = emptyList(),
    @EncodeDefault(EncodeDefault.Mode.NEVER) override val isAbstract: Boolean = false,
    @EncodeDefault(EncodeDefault.Mode.NEVER) override val isFinalSpecialization: Boolean = false,
    @EncodeDefault(EncodeDefault.Mode.NEVER) override val isLeaf: Boolean = false,
    @EncodeDefault(EncodeDefault.Mode.NEVER) override val collaborationUses: List<UmlCollaborationUse> = emptyList(),
    @EncodeDefault(EncodeDefault.Mode.NEVER) override val representationId: String? = null,
) : UmlClassifier,
    UmlCollaborationUseOwner,
    Stereotypable

// ── CollaborationRole ─────────────────────────────────────────────────────────

/**
 * A collaboration role — one slot in a [UmlCollaboration] that can be filled
 * by a typed classifier at usage sites.
 *
 * @property type Reference to the classifier that fills this role.
 * @property multiplicity How many instances of the classifier fill this role.
 */
@Serializable
public data class UmlCollaborationRole(
    override val id: String,
    override val name: String,
    override val visibility: Visibility = Visibility.PUBLIC,
    val type: UmlTypeRef,
    val multiplicity: Multiplicity = Multiplicity(),
    override val stereotypes: List<String> = emptyList(),
    override val metadata: Map<String, KumlMetaValue> = emptyMap(),
    override val appliedStereotypes: List<AppliedStereotype> = emptyList(),
) : UmlNamedElement,
    Stereotypable

// ── CollaborationUse (UML-0045) ───────────────────────────────────────────────

/** Binds one role of a collaboration ([roleId]) to a feature of the owning classifier ([targetId]). */
@Serializable
public data class UmlRoleBinding(
    val roleId: String,
    val targetId: String,
)

/**
 * The use of a [UmlCollaboration] by a classifier (UML `CollaborationUse`). Like [UmlPart] it is a plain value, not a
 * [UmlElement]; this keeps every exhaustive `when` over the element hierarchy untouched.
 *
 * @property id `<OwnerId>::<name>`.
 * @property typeId Id of the [UmlCollaboration] that is used.
 * @property roleBindings Role to feature bindings; an unbound role is allowed.
 */
@Serializable
@OptIn(ExperimentalSerializationApi::class)
public data class UmlCollaborationUse(
    val id: String,
    val name: String,
    @EncodeDefault(EncodeDefault.Mode.NEVER) val visibility: Visibility = Visibility.PUBLIC,
    val typeId: String,
    @EncodeDefault(EncodeDefault.Mode.NEVER) val roleBindings: List<UmlRoleBinding> = emptyList(),
    @EncodeDefault(EncodeDefault.Mode.NEVER) val metadata: Map<String, KumlMetaValue> = emptyMap(),
)

/** A classifier that may own collaboration uses and mark one of them as its representation (UML-0045). */
public sealed interface UmlCollaborationUseOwner : UmlNamedElement {
    public val collaborationUses: List<UmlCollaborationUse>

    /** Id of the own [UmlCollaborationUse] that represents this classifier, or null. */
    public val representationId: String?
}

/** `name : CollaborationName`; [collaborationName] falls back to the raw type id when unresolved. */
public fun collaborationUseLabel(
    use: UmlCollaborationUse,
    collaborationName: String?,
): String = "${use.name} : ${collaborationName ?: use.typeId}"

/** Ids a role binding of [owner] may target: parts, attributes, ports or roles, depending on the owner type. */
public fun collaborationUseTargetIds(owner: UmlCollaborationUseOwner): Set<String> =
    when (owner) {
        is UmlClass -> owner.parts.map { it.id } + owner.attributes.map { it.id }
        is UmlComponent -> owner.ports.map { it.id } + owner.attributes.map { it.id }
        is UmlInterface -> owner.attributes.map { it.id }
        is UmlCollaboration -> owner.roles.map { it.id }
    }.toSet()
