package dev.kuml.uml.dsl

import dev.kuml.core.dsl.KumlDsl
import dev.kuml.uml.UmlCollaboration
import dev.kuml.uml.UmlCollaborationUse
import dev.kuml.uml.UmlRoleBinding
import dev.kuml.uml.ids.UmlIds

/**
 * Scope of a classifier that can use collaborations (UML-0045): class, interface, component and collaboration.
 * Inside it, `collaborationUse(name, type) { bind(role, to) }` declares a use and `representation(name)` marks one use
 * as the classifier's representation. Nothing is resolved until the classifier is built, so a binding may name a part,
 * attribute or port declared after the use. An unresolvable name stays raw (validation reports it).
 */
@KumlDsl
public interface UmlCollaborationUseScope {
    /** Collects the pending uses; the builder resolves them in its build step. */
    public val collaborationUseCollector: CollaborationUseCollector
}

/** Block receiver of `collaborationUse(...)`; collects the role bindings. */
@KumlDsl
public class CollaborationUseBuilder internal constructor(
    private val collaboration: UmlCollaboration?,
) {
    internal val bindings = mutableListOf<Pair<String, String>>()
    internal var visibilityValue: dev.kuml.uml.Visibility = dev.kuml.uml.Visibility.PUBLIC

    /** Visibility of the use; public is the default and not stored. */
    public var visibility: dev.kuml.uml.Visibility
        get() = visibilityValue
        set(value) {
            visibilityValue = value
        }

    /**
     * Binds the collaboration role [role] (a role name or id) to [to] (a name or id of a part, attribute, port or
     * role of the owning classifier). A role that is not bound stays open, which is allowed.
     */
    public fun bind(
        role: String,
        to: String,
    ) {
        bindings += role to to
    }

    internal val knownCollaboration: UmlCollaboration? get() = collaboration
}

/** A use as declared; becomes a [UmlCollaborationUse] when the owner is built. */
public class CollaborationUseCollector {
    private class Pending(
        val name: String,
        val typeId: String,
        val collaboration: UmlCollaboration?,
        val visibility: dev.kuml.uml.Visibility,
        val bindings: List<Pair<String, String>>,
    )

    private val pending = mutableListOf<Pending>()
    private var representationName: String? = null

    internal fun add(
        name: String,
        typeId: String,
        collaboration: UmlCollaboration?,
        block: CollaborationUseBuilder.() -> Unit,
    ) {
        val builder = CollaborationUseBuilder(collaboration)
        builder.block()
        pending +=
            Pending(
                name = name,
                typeId = typeId,
                collaboration = collaboration,
                visibility = builder.visibilityValue,
                bindings = builder.bindings.toList(),
            )
    }

    internal fun represent(name: String) {
        representationName = name
    }

    /**
     * Resolves the uses of the owner [ownerId]. [features] are the owner's bindable features as (name, id) pairs,
     * in declaration order; a name resolves to the first feature of that name.
     */
    internal fun build(
        ownerId: String,
        takenIds: MutableSet<String>,
        features: List<Pair<String, String>>,
    ): Pair<List<UmlCollaborationUse>, String?> {
        if (pending.isEmpty() && representationName == null) return emptyList<UmlCollaborationUse>() to null
        val featureIds = features.map { it.second }.toSet()

        fun target(raw: String): String =
            if (raw in featureIds) raw else features.firstOrNull { it.first.isNotEmpty() && it.first == raw }?.second ?: raw

        val uses =
            pending.map { p ->
                val id = UmlIds.disambiguate(candidate = UmlIds.child(parentId = ownerId, name = p.name), taken = takenIds)
                takenIds += id
                val roles = p.collaboration?.roles.orEmpty()

                fun role(raw: String): String = roles.firstOrNull { it.id == raw }?.id ?: roles.firstOrNull { it.name == raw }?.id ?: raw
                UmlCollaborationUse(
                    id = id,
                    name = p.name,
                    visibility = p.visibility,
                    typeId = p.typeId,
                    roleBindings = p.bindings.map { (r, t) -> UmlRoleBinding(roleId = role(r), targetId = target(t)) },
                )
            }
        val representation =
            representationName?.let { n -> uses.firstOrNull { it.name == n }?.id ?: UmlIds.child(parentId = ownerId, name = n) }
        return uses to representation
    }
}

/** Declares a use of [type] named [name] in this classifier (UML-0045); the type is a collaboration handle. */
public fun UmlCollaborationUseScope.collaborationUse(
    name: String,
    type: UmlCollaboration,
    block: CollaborationUseBuilder.() -> Unit = {},
) {
    collaborationUseCollector.add(name = name, typeId = type.id, collaboration = type, block = block)
}

/**
 * Declares a use of the collaboration with the id [type]. Without a handle the roles stay raw, so [CollaborationUseBuilder.bind]
 * takes role ids; a type that is no collaboration is reported by validation.
 */
public fun UmlCollaborationUseScope.collaborationUse(
    name: String,
    type: String,
    block: CollaborationUseBuilder.() -> Unit = {},
) {
    collaborationUseCollector.add(name = name, typeId = type, collaboration = null, block = block)
}

/** Marks the use [name] as the representation of this classifier (UML-0045); the last call wins. */
public fun UmlCollaborationUseScope.representation(name: String) {
    collaborationUseCollector.represent(name)
}
