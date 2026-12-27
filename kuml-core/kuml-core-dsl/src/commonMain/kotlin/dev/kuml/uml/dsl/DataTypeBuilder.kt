package dev.kuml.uml.dsl

import dev.kuml.core.dsl.KumlDsl
import dev.kuml.core.dsl.layout.LayoutHintsBuilder
import dev.kuml.core.dsl.layout.LayoutHintsScope
import dev.kuml.profile.KumlStereotypeApplication
import dev.kuml.profile.UmlMetaclass
import dev.kuml.uml.AppliedStereotype
import dev.kuml.uml.UmlClassifier
import dev.kuml.uml.UmlConstraint
import dev.kuml.uml.UmlDataType
import dev.kuml.uml.UmlGeneralization
import dev.kuml.uml.UmlOperation
import dev.kuml.uml.UmlProperty
import dev.kuml.uml.UmlTemplateParameter
import dev.kuml.uml.Visibility
import dev.kuml.uml.ids.UmlIds

/**
 * Builder for a [UmlDataType].
 *
 * Do not instantiate directly — use the [dataType] extension function on a
 * [UmlContainerScope] or [UmlModelScope].
 */
@KumlDsl
public class DataTypeBuilder internal constructor(
    private val name: String,
    private val parentId: String?,
    override val takenIds: MutableSet<String>,
    explicitId: String?,
    override val container: UmlContainerScope,
) : UmlClassifierScope,
    UmlElementScope,
    UmlTemplateScope,
    LayoutHintsScope {
    override val layoutHintsBuilder: LayoutHintsBuilder = LayoutHintsBuilder()

    private val templateParameters = mutableListOf<UmlTemplateParameter>()

    override fun addTemplateParameter(parameter: UmlTemplateParameter) {
        templateParameters += parameter
    }

    /** The computed or explicitly provided ID for this data type. */
    public val id: String =
        run {
            val candidate = explicitId ?: UmlIds.child(parentId = parentId, name = name)
            val resolved = UmlIds.disambiguate(candidate = candidate, taken = takenIds)
            takenIds += resolved
            resolved
        }

    override val ownerId: String get() = id
    override val metaclass: UmlMetaclass = UmlMetaclass.DataType

    public var visibility: Visibility = Visibility.PUBLIC

    /** Abstract classifier (UML-0043), shown in italics. */
    public var isAbstract: Boolean = false

    /** No classifier may specialize this one (UML-0043); not drawn, checked by validation. */
    public var isFinalSpecialization: Boolean = false

    /** Classifiers this data type redefines (UML-0044); not drawn, checked by validation, exported to XMI. */
    public var redefinedClassifiers: List<UmlClassifier> = emptyList()

    /** The classifier may not be redefined (UML-0043); not drawn. */
    public var isLeaf: Boolean = false
    public val stereotypes: MutableList<String> = mutableListOf()

    private val attributes = mutableListOf<UmlProperty>()
    private val operations = mutableListOf<UmlOperation>()
    private val constraints = mutableListOf<UmlConstraint>()
    private val pendingGeneralizations = mutableListOf<Pair<String, String>>()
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
    ): Unit =
        throw IllegalArgumentException(
            "A data type cannot realize an interface: '$implementingId' implements '$interfaceId' (UML 2.5.1 §10.2).",
        )

    override fun addConstraint(constraint: UmlConstraint) {
        constraints += constraint
    }

    override fun addStereotype(app: KumlStereotypeApplication) {
        stereotypeApplications += app
    }

    internal fun buildDataType(): UmlDataType =
        UmlDataType(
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
        )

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
}

// ── Container extension functions ─────────────────────────────────────────────

/**
 * Adds a [UmlDataType] to this container (package or diagram/model root).
 *
 * @param name DataType name.
 * @param id Optional explicit ID override.
 * @return The built [UmlDataType] for use as a builder handle.
 */
public fun UmlContainerScope.dataType(
    name: String,
    id: String? = null,
    block: DataTypeBuilder.() -> Unit = {},
): UmlDataType {
    val builder =
        DataTypeBuilder(
            name = name,
            parentId = containerId,
            takenIds = takenIds,
            explicitId = id,
            container = this,
        )
    builder.block()
    val dataType = builder.buildDataType()
    addNamedElement(dataType)
    return dataType
}

/**
 * Adds a [UmlDataType] to this diagram or model root.
 *
 * Unlike the [UmlContainerScope] overload, this version also registers
 * inline [extends] declarations as [UmlGeneralization] relationships.
 *
 * @param name DataType name.
 * @param id Optional explicit ID override.
 * @return The built [UmlDataType] for use as a builder handle.
 */
public fun UmlModelScope.dataType(
    name: String,
    id: String? = null,
    block: DataTypeBuilder.() -> Unit = {},
): UmlDataType {
    val builder =
        DataTypeBuilder(
            name = name,
            parentId = containerId,
            takenIds = takenIds,
            explicitId = id,
            container = this,
        )
    builder.block()
    val dataType = builder.buildDataType()
    addNamedElement(dataType)
    builder.buildPendingGeneralizations().forEach { addRelationship(it) }
    return dataType
}
