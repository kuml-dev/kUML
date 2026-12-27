package dev.kuml.uml.dsl

import dev.kuml.core.dsl.KumlDsl
import dev.kuml.core.dsl.layout.LayoutHintsBuilder
import dev.kuml.core.dsl.layout.LayoutHintsScope
import dev.kuml.profile.KumlStereotypeApplication
import dev.kuml.profile.UmlMetaclass
import dev.kuml.uml.AppliedStereotype
import dev.kuml.uml.UmlEnumeration
import dev.kuml.uml.UmlEnumerationLiteral
import dev.kuml.uml.UmlTemplateParameter
import dev.kuml.uml.Visibility
import dev.kuml.uml.ids.UmlIds

/**
 * Builder for a [UmlEnumeration].
 *
 * Do not instantiate directly — use the [enumOf] extension function on a
 * [UmlContainerScope].
 */
@KumlDsl
public class EnumerationBuilder internal constructor(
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

    /** The computed or explicitly provided ID for this enumeration. */
    public val id: String =
        run {
            val candidate = explicitId ?: UmlIds.child(parentId = parentId, name = name)
            val resolved = UmlIds.disambiguate(candidate = candidate, taken = takenIds)
            takenIds += resolved
            resolved
        }

    override val ownerId: String get() = id
    override val metaclass: UmlMetaclass = UmlMetaclass.Enumeration

    private val literals = mutableListOf<UmlEnumerationLiteral>()
    private val stereotypeApplications = mutableListOf<KumlStereotypeApplication>()

    public var visibility: Visibility = Visibility.PUBLIC

    /** Abstract classifier (UML-0043), shown in italics. */
    public var isAbstract: Boolean = false

    /** No classifier may specialize this one (UML-0043); not drawn, checked by validation. */
    public var isFinalSpecialization: Boolean = false

    /** The classifier may not be redefined (UML-0043); not drawn. */
    public var isLeaf: Boolean = false
    public val stereotypes: MutableList<String> = mutableListOf()

    // UmlClassifierScope stubs — enumerations do not own attributes or operations
    override fun addAttribute(property: dev.kuml.uml.UmlProperty): Unit = Unit

    override fun addOperation(op: dev.kuml.uml.UmlOperation): Unit = Unit

    override fun addPendingGeneralization(
        specificId: String,
        generalId: String,
    ): Unit = Unit

    override fun addPendingRealization(
        implementingId: String,
        interfaceId: String,
    ): Unit = Unit

    // Enumerations do not own constraints — silently ignore
    override fun addConstraint(constraint: dev.kuml.uml.UmlConstraint): Unit = Unit

    override fun addStereotype(app: KumlStereotypeApplication) {
        stereotypeApplications += app
    }

    /**
     * Adds a literal value to this enumeration.
     *
     * @param name Literal name (e.g. `"DRAFT"`).
     * @param id Optional explicit ID override.
     */
    public fun literal(
        name: String,
        id: String? = null,
    ) {
        val litId = id ?: UmlIds.disambiguate(candidate = UmlIds.child(parentId = this.id, name = name), taken = takenIds)
        takenIds += litId
        literals += UmlEnumerationLiteral(id = litId, name = name)
    }

    internal fun build(): UmlEnumeration =
        UmlEnumeration(
            id = id,
            name = name,
            visibility = visibility,
            isAbstract = isAbstract,
            isFinalSpecialization = isFinalSpecialization,
            isLeaf = isLeaf,
            literals = literals.toList(),
            stereotypes = stereotypes.toList(),
            metadata = layoutHintsBuilder.toMetadata(),
            appliedStereotypes = stereotypeApplications.toList<AppliedStereotype>(),
            templateParameters = templateParameters.toList(),
        )
}

// ── Extension functions ───────────────────────────────────────────────────────

/**
 * Adds a [UmlEnumeration] to this container.
 *
 * ```kotlin
 * val status = enumOf("OrderStatus") {
 *     literal("DRAFT")
 *     literal("CONFIRMED")
 *     literal("SHIPPED")
 *     literal("CANCELLED")
 * }
 * ```
 *
 * @param name Enumeration name.
 * @param id Optional explicit ID override (derives from namespace path by default).
 * @return The built [UmlEnumeration] for use as a builder handle.
 */
public fun UmlContainerScope.enumOf(
    name: String,
    id: String? = null,
    block: EnumerationBuilder.() -> Unit = {},
): UmlEnumeration {
    val builder =
        EnumerationBuilder(
            name = name,
            parentId = containerId,
            takenIds = takenIds,
            explicitId = id,
            container = this,
        )
    builder.block()
    val enum = builder.build()
    addNamedElement(enum)
    return enum
}
