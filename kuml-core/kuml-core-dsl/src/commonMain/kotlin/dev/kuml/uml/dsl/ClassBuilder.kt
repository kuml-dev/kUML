package dev.kuml.uml.dsl

import dev.kuml.core.dsl.KumlDsl
import dev.kuml.core.dsl.layout.LayoutHintsBuilder
import dev.kuml.core.dsl.layout.LayoutHintsScope
import dev.kuml.core.model.KumlMetaValue
import dev.kuml.core.model.layout.LayoutMetaKeys
import dev.kuml.profile.KumlStereotypeApplication
import dev.kuml.profile.UmlMetaclass
import dev.kuml.uml.AppliedStereotype
import dev.kuml.uml.Multiplicity
import dev.kuml.uml.PARTS_LAYOUT_ROW
import dev.kuml.uml.UNTYPED_TYPE_REF
import dev.kuml.uml.UmlClass
import dev.kuml.uml.UmlClassifier
import dev.kuml.uml.UmlConstraint
import dev.kuml.uml.UmlGeneralization
import dev.kuml.uml.UmlInterface
import dev.kuml.uml.UmlInterfaceRealization
import dev.kuml.uml.UmlOperation
import dev.kuml.uml.UmlPart
import dev.kuml.uml.UmlProperty
import dev.kuml.uml.UmlTemplateParameter
import dev.kuml.uml.UmlTypeRef
import dev.kuml.uml.Visibility
import dev.kuml.uml.ids.UmlIds

// ── AttributeBuilder ──────────────────────────────────────────────────────────

/**
 * Builder for a single [UmlProperty] (attribute) inside a classifier body.
 *
 * Do not instantiate directly — use the block form of [attribute] on a
 * [UmlClassifierScope].
 */
@KumlDsl
class AttributeBuilder internal constructor(
    private val name: String,
    private val type: UmlTypeRef,
    private val ownerId: String,
    private val takenIds: MutableSet<String>,
    override val container: UmlContainerScope,
    private val explicitId: String?,
) : UmlElementScope {
    override val metaclass: UmlMetaclass = UmlMetaclass.Property

    var visibility: Visibility = Visibility.PRIVATE
    var multiplicity: Multiplicity = Multiplicity()
    var defaultValue: String? = null
    var isStatic: Boolean = false
    var isReadOnly: Boolean = false

    /** Derived attribute, shown as `/name`. */
    var isDerived: Boolean = false

    /** Name of the redefined inherited property, shown as `{redefines x}`; trimmed, must not be blank. */
    var redefinedProperty: String? = null

    /** The redefined property as a reference (UML-0044); its name is drawn unless [redefinedProperty] is set. */
    var redefines: UmlProperty? = null

    /** Derived union (UML-0052); requires [isDerived] and [isReadOnly], checked by validation. Shown as `union`. */
    var isDerivedUnion: Boolean = false

    /** Part of the identity of the owner, shown as `id`. */
    var isID: Boolean = false

    /** Names of the subsetted properties, shown as `subsets x`; each trimmed, none blank. */
    var subsets: List<String> = emptyList()

    /** Ordered values, shown as `ordered`. */
    var isOrdered: Boolean = false

    /** `false` for repeatable values, shown as `nonunique`. */
    var isUnique: Boolean = true

    /** The property may not be redefined; not drawn. */
    var isLeaf: Boolean = false
    val stereotypes: MutableList<String> = mutableListOf()

    private val appliedStereotypes = mutableListOf<KumlStereotypeApplication>()

    override fun addStereotype(app: KumlStereotypeApplication) {
        appliedStereotypes += app
    }

    internal fun build(): UmlProperty {
        val propId =
            explicitId ?: UmlIds.disambiguate(
                candidate = UmlIds.child(parentId = ownerId, name = name),
                taken = takenIds,
            )
        takenIds += propId
        return UmlProperty(
            id = propId,
            name = name,
            visibility = visibility,
            type = type,
            multiplicity = multiplicity,
            defaultValue = defaultValue,
            isStatic = isStatic,
            isReadOnly = isReadOnly,
            isDerived = isDerived,
            redefinedProperty = normalizedRedefinition(redefinedProperty) ?: redefines?.name,
            redefinedPropertyId = redefines?.id,
            isDerivedUnion = isDerivedUnion,
            isID = isID,
            subsettedProperties = normalizedSubsets(subsets),
            isOrdered = isOrdered,
            isUnique = isUnique,
            isLeaf = isLeaf,
            stereotypes = stereotypes.toList(),
            appliedStereotypes = appliedStereotypes.toList<AppliedStereotype>(),
        )
    }
}

/**
 * Builder for a [UmlClass].
 *
 * Do not instantiate directly — use the [classOf] extension function on a
 * [UmlContainerScope] or [UmlModelScope].
 */
@KumlDsl
class ClassBuilder internal constructor(
    private val name: String,
    private val parentId: String?,
    override val takenIds: MutableSet<String>,
    explicitId: String?,
    override val container: UmlContainerScope,
) : UmlClassifierScope,
    UmlElementScope,
    LayoutHintsScope {
    override val layoutHintsBuilder: LayoutHintsBuilder = LayoutHintsBuilder()

    /** The computed or explicitly provided ID for this class. */
    val id: String =
        run {
            val candidate = explicitId ?: UmlIds.child(parentId = parentId, name = name)
            val resolved = UmlIds.disambiguate(candidate = candidate, taken = takenIds)
            takenIds += resolved
            resolved
        }

    override val ownerId: String get() = id
    override val metaclass: UmlMetaclass = UmlMetaclass.Class

    var visibility: Visibility = Visibility.PUBLIC
    var isAbstract: Boolean = false

    /** No classifier may specialize this one (UML-0043); not drawn, checked by validation. */
    var isFinalSpecialization: Boolean = false

    /** Classifiers this class redefines (UML-0044); not drawn, checked by validation, exported to XMI. */
    var redefinedClassifiers: List<UmlClassifier> = emptyList()

    /** The classifier may not be redefined (UML-0043); not drawn. */
    var isLeaf: Boolean = false
    val stereotypes: MutableList<String> = mutableListOf()

    private val attributes = mutableListOf<UmlProperty>()
    private val operations = mutableListOf<UmlOperation>()
    private val constraints = mutableListOf<UmlConstraint>()
    private val parts = mutableListOf<UmlPart>()
    private val templateParameters = mutableListOf<UmlTemplateParameter>()
    private val pendingGeneralizations = mutableListOf<Pair<String, String>>() // specificId -> generalId
    private val pendingRealizations = mutableListOf<Pair<String, String>>() // implementingId -> interfaceId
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

    internal fun addPart(part: UmlPart) {
        parts += part
    }

    /**
     * Declares a formal template parameter (UML-0003); the class is then drawn with a dashed parameter box.
     * Duplicate names are reported by validation.
     *
     * ```kotlin
     * classOf(name = "Box") { templateParameter(name = "E", type = "Comparable") }
     * ```
     *
     * @param name Parameter name.
     * @param type Optional constraining classifier, drawn as `name > type`; for the parameter's own
     *   type use [parameterType] (`name : type`).
     * @param default Optional default, shown as `name = default`.
     * @param parameterType Optional type of the parameter itself, drawn as `name : parameterType` (UML-0025).
     * @param constrainedBy Classifiers an actual must conform to (UML-0042). Their names are drawn as `name > A, B`
     *   unless [type] gives a text of its own.
     * @param allowSubstitutable `false` if an actual must be the constraining classifier itself (UML-0042).
     */
    fun templateParameter(
        name: String,
        type: String? = null,
        default: String? = null,
        parameterType: String? = null,
        constrainedBy: List<UmlClassifier> = emptyList(),
        allowSubstitutable: Boolean = true,
    ): UmlTemplateParameter =
        templateParameter(
            name = name,
            type = type,
            default = default,
            parameterType = parameterType,
            constrainedByIds = constrainedBy.map { it.id },
            constrainedByNames = constrainedBy.map { it.name },
            allowSubstitutable = allowSubstitutable,
        )

    /** Overload with IDs, used by the DSL printer; [constrainedByNames] feeds the drawn text and may be empty. */
    fun templateParameter(
        name: String,
        type: String? = null,
        default: String? = null,
        parameterType: String? = null,
        constrainedByIds: List<String>,
        constrainedByNames: List<String> = emptyList(),
        allowSubstitutable: Boolean = true,
    ): UmlTemplateParameter {
        val parameter =
            UmlTemplateParameter(
                name = name,
                parameterType = parameterType,
                constrainingType = type ?: constrainedByNames.filter { it.isNotBlank() }.joinToString(", ").ifEmpty { null },
                default = default,
                allowSubstitutable = allowSubstitutable,
                constrainingClassifierIds = constrainedByIds,
            )
        templateParameters += parameter
        return parameter
    }

    /**
     * Chooses how the parts of this class are laid out inside the class box (UML-0034).
     * [PartsLayout.COLUMN] (default) stacks them; [PartsLayout.ROW] draws them side by side, left to right in
     * declaration order. Connectors between neighbours become straight lines, others brackets below the row.
     */
    fun partsLayout(layout: PartsLayout) {
        partsLayout = layout
    }

    private var partsLayout: PartsLayout = PartsLayout.COLUMN

    internal fun buildClass(): UmlClass =
        UmlClass(
            id = id,
            name = name,
            visibility = visibility,
            isFinalSpecialization = isFinalSpecialization,
            isLeaf = isLeaf,
            redefinedClassifierIds = redefinedClassifiers.map { it.id },
            isAbstract = isAbstract,
            attributes = attributes.toList(),
            operations = operations.toList(),
            constraints = constraints.toList(),
            stereotypes = stereotypes.toList(),
            metadata =
                layoutHintsBuilder.toMetadata() +
                    if (partsLayout == PartsLayout.ROW) {
                        mapOf(LayoutMetaKeys.PARTS_LAYOUT to KumlMetaValue.Text(PARTS_LAYOUT_ROW))
                    } else {
                        emptyMap()
                    },
            appliedStereotypes = stereotypeApplications.toList<AppliedStereotype>(),
            parts = parts.toList(),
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

// ── Feature extension functions (available inside classOf { }) ────────────────

/** Trims every `subsets` entry and rejects a blank one. */
internal fun normalizedSubsets(values: List<String>): List<String> =
    values.map { it.trim().also { name -> require(name.isNotEmpty()) { "subsets must not contain a blank name" } } }

/** Trims a `redefinedProperty` value and rejects a blank one. */
internal fun normalizedRedefinition(value: String?): String? =
    value?.trim()?.also { require(it.isNotEmpty()) { "redefinedProperty must not be blank" } }

/**
 * Adds a property (attribute) to the enclosing class or interface.
 *
 * ```kotlin
 * classOf("Order") {
 *     attribute(name = "id", type = "UUID")
 *     attribute(name = "status", type = status)   // status = enumOf("OrderStatus") { … }
 * }
 * ```
 *
 * @param name Attribute name.
 * @param type Type reference (string or classifier handle — see [typeRef]).
 * @param visibility Default [Visibility.PRIVATE] (UML convention for attributes).
 */
fun UmlClassifierScope.attribute(
    name: String,
    type: UmlTypeRef,
    visibility: Visibility = Visibility.PRIVATE,
    multiplicity: Multiplicity = Multiplicity(),
    defaultValue: String? = null,
    isStatic: Boolean = false,
    isReadOnly: Boolean = false,
    isDerived: Boolean = false,
    redefinedProperty: String? = null,
    isDerivedUnion: Boolean = false,
    isID: Boolean = false,
    subsets: List<String> = emptyList(),
    isOrdered: Boolean = false,
    isUnique: Boolean = true,
    isLeaf: Boolean = false,
    id: String? = null,
): UmlProperty {
    val propId =
        id ?: UmlIds.disambiguate(
            candidate = UmlIds.child(parentId = ownerId, name = name),
            taken = takenIds,
        )
    takenIds += propId
    val prop =
        UmlProperty(
            id = propId,
            name = name,
            visibility = visibility,
            type = type,
            multiplicity = multiplicity,
            defaultValue = defaultValue,
            isStatic = isStatic,
            isReadOnly = isReadOnly,
            isDerived = isDerived,
            redefinedProperty = normalizedRedefinition(redefinedProperty),
            isDerivedUnion = isDerivedUnion,
            isID = isID,
            subsettedProperties = normalizedSubsets(subsets),
            isOrdered = isOrdered,
            isUnique = isUnique,
            isLeaf = isLeaf,
        )
    addAttribute(prop)
    return prop
}

/**
 * Overload for an attribute without a type (UML-0038): the type reference is empty ([UNTYPED_TYPE_REF]) and the
 * notation shows `n`, `n = 5` or `n [0..1]` without a colon. [isDerived], [isReadOnly], [isStatic] and
 * [redefinedProperty] work as on the typed overload (UML-0039). Limits: code generators, XMI and EMF export see an
 * empty type name.
 */
fun UmlClassifierScope.attribute(
    name: String,
    visibility: Visibility = Visibility.PRIVATE,
    multiplicity: Multiplicity = Multiplicity(),
    defaultValue: String? = null,
    isStatic: Boolean = false,
    isReadOnly: Boolean = false,
    isDerived: Boolean = false,
    redefinedProperty: String? = null,
    isDerivedUnion: Boolean = false,
    isID: Boolean = false,
    subsets: List<String> = emptyList(),
    isOrdered: Boolean = false,
    isUnique: Boolean = true,
    isLeaf: Boolean = false,
    id: String? = null,
): UmlProperty =
    attribute(
        name = name,
        type = UNTYPED_TYPE_REF,
        visibility = visibility,
        multiplicity = multiplicity,
        defaultValue = defaultValue,
        isStatic = isStatic,
        isReadOnly = isReadOnly,
        isDerived = isDerived,
        redefinedProperty = redefinedProperty,
        isDerivedUnion = isDerivedUnion,
        isID = isID,
        subsets = subsets,
        isOrdered = isOrdered,
        isUnique = isUnique,
        isLeaf = isLeaf,
        id = id,
    )

/** Untyped attribute (UML-0038) with the multiplicity as a string (`"0..1"`, see [parseMultiplicity]). */
fun UmlClassifierScope.attribute(
    name: String,
    visibility: Visibility = Visibility.PRIVATE,
    multiplicity: String,
    defaultValue: String? = null,
    isStatic: Boolean = false,
    isReadOnly: Boolean = false,
    isDerived: Boolean = false,
    redefinedProperty: String? = null,
    isDerivedUnion: Boolean = false,
    isID: Boolean = false,
    subsets: List<String> = emptyList(),
    isOrdered: Boolean = false,
    isUnique: Boolean = true,
    isLeaf: Boolean = false,
    id: String? = null,
): UmlProperty =
    attribute(
        name = name,
        type = UNTYPED_TYPE_REF,
        visibility = visibility,
        multiplicity = parseMultiplicity(multiplicity),
        defaultValue = defaultValue,
        isStatic = isStatic,
        isReadOnly = isReadOnly,
        isDerived = isDerived,
        redefinedProperty = redefinedProperty,
        isDerivedUnion = isDerivedUnion,
        isID = isID,
        subsets = subsets,
        isOrdered = isOrdered,
        isUnique = isUnique,
        isLeaf = isLeaf,
        id = id,
    )

/** Convenience overload — type by name string. */
fun UmlClassifierScope.attribute(
    name: String,
    type: String,
    visibility: Visibility = Visibility.PRIVATE,
    multiplicity: Multiplicity = Multiplicity(),
    defaultValue: String? = null,
    isStatic: Boolean = false,
    isReadOnly: Boolean = false,
    isDerived: Boolean = false,
    redefinedProperty: String? = null,
    isDerivedUnion: Boolean = false,
    isID: Boolean = false,
    subsets: List<String> = emptyList(),
    isOrdered: Boolean = false,
    isUnique: Boolean = true,
    isLeaf: Boolean = false,
    id: String? = null,
): UmlProperty =
    attribute(
        name = name,
        type = typeRef(type),
        visibility = visibility,
        multiplicity = multiplicity,
        defaultValue = defaultValue,
        isStatic = isStatic,
        isReadOnly = isReadOnly,
        isDerived = isDerived,
        redefinedProperty = redefinedProperty,
        isDerivedUnion = isDerivedUnion,
        isID = isID,
        subsets = subsets,
        isOrdered = isOrdered,
        isUnique = isUnique,
        isLeaf = isLeaf,
        id = id,
    )

/** Convenience overload — type by classifier handle. */
fun UmlClassifierScope.attribute(
    name: String,
    type: UmlClassifier,
    visibility: Visibility = Visibility.PRIVATE,
    multiplicity: Multiplicity = Multiplicity(),
    defaultValue: String? = null,
    isStatic: Boolean = false,
    isReadOnly: Boolean = false,
    isDerived: Boolean = false,
    redefinedProperty: String? = null,
    isDerivedUnion: Boolean = false,
    isID: Boolean = false,
    subsets: List<String> = emptyList(),
    isOrdered: Boolean = false,
    isUnique: Boolean = true,
    isLeaf: Boolean = false,
    id: String? = null,
): UmlProperty =
    attribute(
        name = name,
        type = typeRef(type),
        visibility = visibility,
        multiplicity = multiplicity,
        defaultValue = defaultValue,
        isStatic = isStatic,
        isReadOnly = isReadOnly,
        isDerived = isDerived,
        redefinedProperty = redefinedProperty,
        isDerivedUnion = isDerivedUnion,
        isID = isID,
        subsets = subsets,
        isOrdered = isOrdered,
        isUnique = isUnique,
        isLeaf = isLeaf,
        id = id,
    )

/**
 * Overload with the multiplicity as a string (`"0..k"`, `"n+1"`, `"*"`, see [parseMultiplicity]),
 * type as UmlTypeRef. The multiplicity has no default, so calls without one stay unambiguous.
 */
fun UmlClassifierScope.attribute(
    name: String,
    type: UmlTypeRef,
    visibility: Visibility = Visibility.PRIVATE,
    multiplicity: String,
    defaultValue: String? = null,
    isStatic: Boolean = false,
    isReadOnly: Boolean = false,
    isDerived: Boolean = false,
    redefinedProperty: String? = null,
    isDerivedUnion: Boolean = false,
    isID: Boolean = false,
    subsets: List<String> = emptyList(),
    isOrdered: Boolean = false,
    isUnique: Boolean = true,
    isLeaf: Boolean = false,
    id: String? = null,
): UmlProperty =
    attribute(
        name = name,
        type = type,
        visibility = visibility,
        multiplicity = parseMultiplicity(multiplicity),
        defaultValue = defaultValue,
        isStatic = isStatic,
        isReadOnly = isReadOnly,
        isDerived = isDerived,
        redefinedProperty = redefinedProperty,
        isDerivedUnion = isDerivedUnion,
        isID = isID,
        subsets = subsets,
        isOrdered = isOrdered,
        isUnique = isUnique,
        isLeaf = isLeaf,
        id = id,
    )

/**
 * Overload with the multiplicity as a string (`"0..k"`, `"n+1"`, `"*"`, see [parseMultiplicity]),
 * type as String. The multiplicity has no default, so calls without one stay unambiguous.
 */
fun UmlClassifierScope.attribute(
    name: String,
    type: String,
    visibility: Visibility = Visibility.PRIVATE,
    multiplicity: String,
    defaultValue: String? = null,
    isStatic: Boolean = false,
    isReadOnly: Boolean = false,
    isDerived: Boolean = false,
    redefinedProperty: String? = null,
    isDerivedUnion: Boolean = false,
    isID: Boolean = false,
    subsets: List<String> = emptyList(),
    isOrdered: Boolean = false,
    isUnique: Boolean = true,
    isLeaf: Boolean = false,
    id: String? = null,
): UmlProperty =
    attribute(
        name = name,
        type = typeRef(type),
        visibility = visibility,
        multiplicity = parseMultiplicity(multiplicity),
        defaultValue = defaultValue,
        isStatic = isStatic,
        isReadOnly = isReadOnly,
        isDerived = isDerived,
        redefinedProperty = redefinedProperty,
        isDerivedUnion = isDerivedUnion,
        isID = isID,
        subsets = subsets,
        isOrdered = isOrdered,
        isUnique = isUnique,
        isLeaf = isLeaf,
        id = id,
    )

/**
 * Overload with the multiplicity as a string (`"0..k"`, `"n+1"`, `"*"`, see [parseMultiplicity]),
 * type as UmlClassifier. The multiplicity has no default, so calls without one stay unambiguous.
 */
fun UmlClassifierScope.attribute(
    name: String,
    type: UmlClassifier,
    visibility: Visibility = Visibility.PRIVATE,
    multiplicity: String,
    defaultValue: String? = null,
    isStatic: Boolean = false,
    isReadOnly: Boolean = false,
    isDerived: Boolean = false,
    redefinedProperty: String? = null,
    isDerivedUnion: Boolean = false,
    isID: Boolean = false,
    subsets: List<String> = emptyList(),
    isOrdered: Boolean = false,
    isUnique: Boolean = true,
    isLeaf: Boolean = false,
    id: String? = null,
): UmlProperty =
    attribute(
        name = name,
        type = typeRef(type),
        visibility = visibility,
        multiplicity = parseMultiplicity(multiplicity),
        defaultValue = defaultValue,
        isStatic = isStatic,
        isReadOnly = isReadOnly,
        isDerived = isDerived,
        redefinedProperty = redefinedProperty,
        isDerivedUnion = isDerivedUnion,
        isID = isID,
        subsets = subsets,
        isOrdered = isOrdered,
        isUnique = isUnique,
        isLeaf = isLeaf,
        id = id,
    )

// ── Block-based attribute() overloads (stereotype support, D1/D2) ─────────────

/**
 * Adds a property with a builder block — enables [stereotype] calls inside.
 *
 * ```kotlin
 * classOf("UserRepository") {
 *     attribute("connection", "DataSource") {
 *         stereotype("PersistenceContext")
 *     }
 * }
 * ```
 *
 * @param name Attribute name.
 * @param type Type reference.
 * @param id Optional explicit ID override.
 */
fun UmlClassifierScope.attribute(
    name: String,
    type: UmlTypeRef,
    id: String? = null,
    block: AttributeBuilder.() -> Unit,
): UmlProperty {
    val builder = AttributeBuilder(name = name, type = type, ownerId = ownerId, takenIds = takenIds, container = container, explicitId = id)
    builder.block()
    val prop = builder.build()
    addAttribute(prop)
    return prop
}

/** Block overload — type by name string. */
fun UmlClassifierScope.attribute(
    name: String,
    type: String,
    id: String? = null,
    block: AttributeBuilder.() -> Unit,
): UmlProperty = attribute(name = name, type = typeRef(type), id = id, block = block)

/** Block overload — type by classifier handle. */
fun UmlClassifierScope.attribute(
    name: String,
    type: UmlClassifier,
    id: String? = null,
    block: AttributeBuilder.() -> Unit,
): UmlProperty = attribute(name = name, type = typeRef(type), id = id, block = block)

// ── Parts (UML-0009) ─────────────────────────────────────────────────────────

/**
 * Adds a part to the internal structure of this class. It is drawn as a nested box labelled
 * `name : Type [multiplicity]`; connect parts of the same class with `connectByIds`.
 *
 * ```kotlin
 * lateinit var sensor: UmlPart
 * classOf(name = "Greenhouse") {
 *     sensor = part(name = "sensor", type = "Hygrometer", multiplicity = Multiplicity(lower = 2, upper = 2))
 * }
 * ```
 *
 * @param name Role name; `null` or blank for an anonymous part.
 * @param type Type of the part.
 * @param multiplicity Defaults to `1..1`, which is not drawn.
 * @param id Optional explicit ID; otherwise derived from the class ID and the name (or type).
 */
fun ClassBuilder.part(
    name: String? = null,
    type: UmlTypeRef,
    multiplicity: Multiplicity = Multiplicity(),
    id: String? = null,
): UmlPart {
    val role = name?.takeIf { it.isNotBlank() }
    val partId =
        id ?: UmlIds.disambiguate(
            candidate = UmlIds.child(parentId = this.id, name = role ?: type.name),
            taken = takenIds,
        )
    takenIds += partId
    val part = UmlPart(id = partId, name = role.orEmpty(), type = type, multiplicity = multiplicity)
    addPart(part)
    return part
}

/** Convenience overload — type by name string. */
fun ClassBuilder.part(
    name: String? = null,
    type: String,
    multiplicity: Multiplicity = Multiplicity(),
    id: String? = null,
): UmlPart = part(name = name, type = typeRef(type), multiplicity = multiplicity, id = id)

/** Convenience overload — type by classifier handle. */
fun ClassBuilder.part(
    name: String? = null,
    type: UmlClassifier,
    multiplicity: Multiplicity = Multiplicity(),
    id: String? = null,
): UmlPart = part(name = name, type = typeRef(type), multiplicity = multiplicity, id = id)

/** Overload with the multiplicity as a string (`"0..k"`, see [parseMultiplicity]); no default, to stay unambiguous. */
fun ClassBuilder.part(
    name: String? = null,
    type: UmlTypeRef,
    multiplicity: String,
    id: String? = null,
): UmlPart = part(name = name, type = type, multiplicity = parseMultiplicity(multiplicity), id = id)

/** Overload with the multiplicity as a string (`"0..k"`, see [parseMultiplicity]); no default, to stay unambiguous. */
fun ClassBuilder.part(
    name: String? = null,
    type: String,
    multiplicity: String,
    id: String? = null,
): UmlPart = part(name = name, type = typeRef(type), multiplicity = parseMultiplicity(multiplicity), id = id)

/** Overload with the multiplicity as a string (`"0..k"`, see [parseMultiplicity]); no default, to stay unambiguous. */
fun ClassBuilder.part(
    name: String? = null,
    type: UmlClassifier,
    multiplicity: String,
    id: String? = null,
): UmlPart = part(name = name, type = typeRef(type), multiplicity = parseMultiplicity(multiplicity), id = id)

/**
 * Declares that this class extends (inherits from) [generalId].
 *
 * Creates a [UmlGeneralization] that is registered with the enclosing
 * diagram/model scope when using [UmlModelScope.classOf].
 * Inside a [PackageBuilder] scope this declaration is recorded but
 * the generated relationship is not added to the model — declare it
 * explicitly with [UmlModelScope.generalization] instead.
 *
 * @param generalId Qualified ID of the parent class.
 */
fun UmlClassifierScope.extends(generalId: String) {
    addPendingGeneralization(specificId = ownerId, generalId = generalId)
}

/** Overload — parent class via builder handle. */
fun UmlClassifierScope.extends(general: UmlClassifier) = extends(general.id)

/**
 * Declares that this class implements [interfaceId].
 *
 * Creates a [UmlInterfaceRealization] that is registered with the enclosing
 * diagram/model scope when using [UmlModelScope.classOf].
 *
 * @param interfaceId Qualified ID of the realised interface.
 */
fun UmlClassifierScope.implements(interfaceId: String) {
    addPendingRealization(implementingId = ownerId, interfaceId = interfaceId)
}

/** Overload — interface via builder handle. */
fun UmlClassifierScope.implements(iface: UmlInterface) = implements(iface.id)

// ── Container extension functions ─────────────────────────────────────────────

/**
 * Adds a [UmlClass] to this container (package or diagram/model root).
 *
 * For diagram/model scopes [UmlModelScope.classOf] is preferred because it
 * additionally propagates inline [extends] / [implements] declarations as
 * relationships to the diagram element list.
 *
 * @param name Class name.
 * @param id Optional explicit ID override.
 * @return The built [UmlClass] for use as a builder handle.
 */
fun UmlContainerScope.classOf(
    name: String,
    id: String? = null,
    block: ClassBuilder.() -> Unit = {},
): UmlClass {
    val builder =
        ClassBuilder(
            name = name,
            parentId = containerId,
            takenIds = takenIds,
            explicitId = id,
            container = this,
        )
    builder.block()
    val cls = builder.buildClass()
    addNamedElement(cls)
    return cls
}

/**
 * Adds a [UmlClass] to this diagram or model root.
 *
 * Unlike the [UmlContainerScope] overload, this version also registers
 * inline [extends] / [implements] declarations from the class body as
 * [UmlGeneralization] and [UmlInterfaceRealization] relationships.
 *
 * ```kotlin
 * diagram("Domain") {
 *     val animal = classOf("Animal") { isAbstract = true }
 *     classOf("Dog") {
 *         extends(animal)   // ← creates a UmlGeneralization in the diagram
 *     }
 * }
 * ```
 *
 * @param name Class name.
 * @param id Optional explicit ID override.
 * @return The built [UmlClass] for use as a builder handle.
 */
fun UmlModelScope.classOf(
    name: String,
    id: String? = null,
    block: ClassBuilder.() -> Unit = {},
): UmlClass {
    val builder =
        ClassBuilder(
            name = name,
            parentId = containerId,
            takenIds = takenIds,
            explicitId = id,
            container = this,
        )
    builder.block()
    val cls = builder.buildClass()
    addNamedElement(cls)
    builder.buildPendingGeneralizations().forEach { addRelationship(it) }
    builder.buildPendingRealizations().forEach { addRelationship(it) }
    return cls
}

/** How the parts of a class are laid out in its box (UML-0034). */
enum class PartsLayout {
    /** Stacked top to bottom (the default). */
    COLUMN,

    /** Side by side, left to right in declaration order. */
    ROW,
}
