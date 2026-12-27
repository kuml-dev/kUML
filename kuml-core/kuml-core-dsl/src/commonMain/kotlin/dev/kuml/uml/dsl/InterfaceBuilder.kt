package dev.kuml.uml.dsl

import dev.kuml.core.dsl.KumlDsl
import dev.kuml.core.dsl.layout.LayoutHintsBuilder
import dev.kuml.core.dsl.layout.LayoutHintsScope
import dev.kuml.profile.KumlStereotypeApplication
import dev.kuml.profile.UmlMetaclass
import dev.kuml.uml.AppliedStereotype
import dev.kuml.uml.UmlClassifier
import dev.kuml.uml.UmlConstraint
import dev.kuml.uml.UmlGeneralization
import dev.kuml.uml.UmlInterface
import dev.kuml.uml.UmlInterfaceRealization
import dev.kuml.uml.UmlOperation
import dev.kuml.uml.UmlProperty
import dev.kuml.uml.UmlTemplateParameter
import dev.kuml.uml.Visibility
import dev.kuml.uml.ids.UmlIds

/**
 * Builder for a [UmlInterface].
 *
 * Do not instantiate directly — use the [interfaceOf] extension function on a
 * [UmlContainerScope] or [UmlModelScope].
 */
@KumlDsl
public class InterfaceBuilder internal constructor(
    private val name: String,
    private val parentId: String?,
    override val takenIds: MutableSet<String>,
    explicitId: String?,
    override val container: UmlContainerScope,
) : UmlClassifierScope,
    UmlElementScope,
    UmlTemplateScope,
    UmlCollaborationUseScope,
    LayoutHintsScope {
    override val layoutHintsBuilder: LayoutHintsBuilder = LayoutHintsBuilder()
    override val collaborationUseCollector: CollaborationUseCollector = CollaborationUseCollector()

    private val templateParameters = mutableListOf<UmlTemplateParameter>()

    override fun addTemplateParameter(parameter: UmlTemplateParameter) {
        templateParameters += parameter
    }

    /** The computed or explicitly provided ID for this interface. */
    public val id: String =
        run {
            val candidate = explicitId ?: UmlIds.child(parentId = parentId, name = name)
            val resolved = UmlIds.disambiguate(candidate = candidate, taken = takenIds)
            takenIds += resolved
            resolved
        }

    override val ownerId: String get() = id
    override val metaclass: UmlMetaclass = UmlMetaclass.Interface

    public var visibility: Visibility = Visibility.PUBLIC

    /** Abstract classifier (UML-0043), shown in italics. */
    public var isAbstract: Boolean = false

    /** No classifier may specialize this one (UML-0043); not drawn, checked by validation. */
    public var isFinalSpecialization: Boolean = false

    /** Classifiers this interface redefines (UML-0044); not drawn, checked by validation, exported to XMI. */
    public var redefinedClassifiers: List<UmlClassifier> = emptyList()

    /** The classifier may not be redefined (UML-0043); not drawn. */
    public var isLeaf: Boolean = false
    public val stereotypes: MutableList<String> = mutableListOf()

    private val attributes = mutableListOf<UmlProperty>()
    private val operations = mutableListOf<UmlOperation>()
    private val constraints = mutableListOf<UmlConstraint>()
    private val pendingGeneralizations = mutableListOf<Pair<String, String>>()
    private val pendingRealizations = mutableListOf<Pair<String, String>>()
    private val stereotypeApplications = mutableListOf<KumlStereotypeApplication>()

    override fun addAttribute(property: UmlProperty) {
        attributes += property
    }

    override fun addOperation(op: UmlOperation) {
        operations += op
    }

    override fun addPendingGeneralization(
        specificId: String,
        generalId: String,
    ) {
        pendingGeneralizations += Pair(specificId, generalId)
    }

    override fun addPendingRealization(
        implementingId: String,
        interfaceId: String,
    ) {
        pendingRealizations += Pair(implementingId, interfaceId)
    }

    override fun addConstraint(constraint: UmlConstraint) {
        constraints += constraint
    }

    override fun addStereotype(app: KumlStereotypeApplication) {
        stereotypeApplications += app
    }

    internal fun buildInterface(): UmlInterface {
        val (uses, representation) =
            collaborationUseCollector.build(ownerId = id, takenIds = takenIds, features = attributes.map { it.name to it.id })
        return UmlInterface(
            id = id,
            name = name,
            visibility = visibility,
            isAbstract = isAbstract,
            isFinalSpecialization = isFinalSpecialization,
            isLeaf = isLeaf,
            redefinedClassifierIds = redefinedClassifiers.map { it.id },
            attributes = attributes.toList(),
            operations = operations.toList(),
            constraints = constraints.toList(),
            stereotypes = stereotypes.toList(),
            metadata = layoutHintsBuilder.toMetadata(),
            appliedStereotypes = stereotypeApplications.toList<AppliedStereotype>(),
            templateParameters = templateParameters.toList(),
            collaborationUses = uses,
            representationId = representation,
        )
    }

    internal fun buildPendingGeneralizations(): List<UmlGeneralization> =
        pendingGeneralizations.map { (specId, genId) ->
            val relId =
                UmlIds.disambiguate(
                    candidate = UmlIds.generalization(specificId = specId, generalId = genId),
                    taken = takenIds,
                )
            takenIds += relId
            UmlGeneralization(id = relId, specificId = specId, generalId = genId)
        }

    internal fun buildPendingRealizations(): List<UmlInterfaceRealization> =
        pendingRealizations.map { (implId, ifaceId) ->
            val relId =
                UmlIds.disambiguate(
                    candidate = UmlIds.realization(implementingId = implId, interfaceId = ifaceId),
                    taken = takenIds,
                )
            takenIds += relId
            UmlInterfaceRealization(id = relId, implementingId = implId, interfaceId = ifaceId)
        }
}

// ── Container extension functions ─────────────────────────────────────────────

/**
 * Adds a [UmlInterface] to this container (package or diagram/model root).
 *
 * @param name Interface name.
 * @param id Optional explicit ID override.
 * @return The built [UmlInterface] for use as a builder handle.
 */
public fun UmlContainerScope.interfaceOf(
    name: String,
    id: String? = null,
    block: InterfaceBuilder.() -> Unit = {},
): UmlInterface {
    val builder =
        InterfaceBuilder(
            name = name,
            parentId = containerId,
            takenIds = takenIds,
            explicitId = id,
            container = this,
        )
    builder.block()
    val iface = builder.buildInterface()
    addNamedElement(iface)
    return iface
}

/**
 * Adds a [UmlInterface] to this diagram or model root.
 *
 * Unlike the [UmlContainerScope] overload, this version also registers
 * inline [extends] declarations as [UmlGeneralization] relationships.
 *
 * @param name Interface name.
 * @param id Optional explicit ID override.
 * @return The built [UmlInterface] for use as a builder handle.
 */
public fun UmlModelScope.interfaceOf(
    name: String,
    id: String? = null,
    block: InterfaceBuilder.() -> Unit = {},
): UmlInterface {
    val builder =
        InterfaceBuilder(
            name = name,
            parentId = containerId,
            takenIds = takenIds,
            explicitId = id,
            container = this,
        )
    builder.block()
    val iface = builder.buildInterface()
    addNamedElement(iface)
    builder.buildPendingGeneralizations().forEach { addRelationship(it) }
    builder.buildPendingRealizations().forEach { addRelationship(it) }
    return iface
}
