package dev.kuml.uml.dsl

import dev.kuml.core.dsl.KumlDsl
import dev.kuml.core.dsl.layout.LayoutHintsBuilder
import dev.kuml.core.dsl.layout.LayoutHintsScope
import dev.kuml.profile.KumlStereotypeApplication
import dev.kuml.profile.UmlMetaclass
import dev.kuml.uml.AppliedStereotype
import dev.kuml.uml.UmlActor
import dev.kuml.uml.UmlExtend
import dev.kuml.uml.UmlInclude
import dev.kuml.uml.UmlUseCase
import dev.kuml.uml.UmlUseCaseSubject
import dev.kuml.uml.Visibility
import dev.kuml.uml.ids.UmlIds

// ── Actor ─────────────────────────────────────────────────────────────────────

/**
 * Adds a [UmlActor] to the enclosing use-case diagram or model.
 *
 * ```kotlin
 * useCaseDiagram("Checkout") {
 *     val customer = actor("Customer")
 *     val payment  = actor("Payment Service") { stereotypes += "external" }
 * }
 * ```
 *
 * @param name Actor name (typically a noun referring to an external role).
 * @param id Optional explicit ID override.
 */
public fun UmlContainerScope.actor(
    name: String,
    id: String? = null,
    block: ActorBuilder.() -> Unit = {},
): UmlActor {
    val resolvedId =
        id ?: UmlIds.disambiguate(
            candidate = UmlIds.child(parentId = containerId, name = name),
            taken = takenIds,
        )
    takenIds += resolvedId
    val builder = ActorBuilder(parentContainer = this).apply(block)
    val actor =
        UmlActor(
            id = resolvedId,
            name = name,
            visibility = builder.visibility,
            isAbstract = builder.isAbstract,
            isFinalSpecialization = builder.isFinalSpecialization,
            isLeaf = builder.isLeaf,
            stereotypes = builder.stereotypes.toList(),
            metadata = builder.layoutHintsBuilder.toMetadata(),
            appliedStereotypes = builder.stereotypeApplications.toList<AppliedStereotype>(),
        )
    addNamedElement(actor)
    return actor
}

// ── Use Case ──────────────────────────────────────────────────────────────────

/**
 * Adds a [UmlUseCase] to the enclosing use-case diagram or model.
 *
 * ```kotlin
 * useCaseDiagram("Checkout") {
 *     val placeOrder    = useCase("Place Order")
 *     val applyDiscount = useCase("Apply Discount")
 * }
 * ```
 *
 * @param name Use-case name.
 * @param id Optional explicit ID override.
 */
public fun UmlContainerScope.useCase(
    name: String,
    id: String? = null,
    block: UseCaseBuilder.() -> Unit = {},
): UmlUseCase {
    val resolvedId =
        id ?: UmlIds.disambiguate(
            candidate = UmlIds.child(parentId = containerId, name = name),
            taken = takenIds,
        )
    takenIds += resolvedId
    val builder = UseCaseBuilder(parentContainer = this).apply(block)
    val useCase =
        UmlUseCase(
            id = resolvedId,
            name = name,
            visibility = builder.visibility,
            isAbstract = builder.isAbstract,
            isFinalSpecialization = builder.isFinalSpecialization,
            isLeaf = builder.isLeaf,
            stereotypes = builder.stereotypes.toList(),
            metadata = builder.layoutHintsBuilder.toMetadata(),
            appliedStereotypes = builder.stereotypeApplications.toList<AppliedStereotype>(),
        )
    addNamedElement(useCase)
    return useCase
}

// ── Subject (System Boundary) ─────────────────────────────────────────────────

/**
 * Declares the subject (system boundary) of a use-case diagram.
 *
 * All use cases passed in [containedUseCases] are visually enclosed by
 * the subject boundary at render time.
 *
 * ```kotlin
 * useCaseDiagram("Checkout") {
 *     val placeOrder = useCase("Place Order")
 *     val validate   = useCase("Validate Cart")
 *     subject("Online Shop", placeOrder, validate)
 * }
 * ```
 *
 * @param name Subject name (the system or subsystem label).
 * @param containedUseCases Use cases enclosed within this subject boundary.
 * @param id Optional explicit ID override.
 */
public fun UmlContainerScope.subject(
    name: String,
    vararg containedUseCases: UmlUseCase,
    id: String? = null,
): UmlUseCaseSubject {
    val resolvedId =
        id ?: UmlIds.disambiguate(
            candidate = UmlIds.child(parentId = containerId, name = name),
            taken = takenIds,
        )
    takenIds += resolvedId
    val subject =
        UmlUseCaseSubject(
            id = resolvedId,
            name = name,
            useCaseIds = containedUseCases.map { it.id },
        )
    addNamedElement(subject)
    return subject
}

// ── Include ───────────────────────────────────────────────────────────────────

/**
 * Creates a `<<include>>` relationship between two use cases.
 *
 * The [base] use case unconditionally includes the behaviour of [addition].
 *
 * ```kotlin
 * useCaseDiagram("Checkout") {
 *     val placeOrder = useCase("Place Order")
 *     val validate   = useCase("Validate Cart")
 *     include(base = placeOrder, addition = validate)
 * }
 * ```
 *
 * @param base The including (base) use case.
 * @param addition The included use case.
 * @param id Optional explicit ID override.
 */
public fun UmlModelScope.include(
    base: UmlUseCase,
    addition: UmlUseCase,
    id: String? = null,
): UmlInclude = includeById(baseId = base.id, additionId = addition.id, id = id)

/**
 * Creates a `<<include>>` relationship between two use cases identified by ID.
 *
 * @param baseId ID of the including (base) use case.
 * @param additionId ID of the included use case.
 * @param id Optional explicit ID override.
 */
public fun UmlModelScope.includeById(
    baseId: String,
    additionId: String,
    id: String? = null,
): UmlInclude {
    val relId =
        id ?: UmlIds.disambiguate(
            candidate = UmlIds.include(baseId = baseId, additionId = additionId),
            taken = takenIds,
        )
    takenIds += relId
    val rel = UmlInclude(id = relId, baseId = baseId, additionId = additionId)
    addRelationship(rel)
    return rel
}

// ── Extend ────────────────────────────────────────────────────────────────────

/**
 * Creates an `<<extend>>` relationship between two use cases.
 *
 * The [extension] use case conditionally extends [base] at [at].
 *
 * ```kotlin
 * extend(base = placeOrder, extension = applyDiscount, at = "PaymentChosen")
 * ```
 *
 * @param base The extended (base) use case.
 * @param extension The extending use case.
 * @param at Name of the extension point in the base use case, if specified.
 * @param id Optional explicit ID override.
 */
public fun UmlModelScope.extend(
    base: UmlUseCase,
    extension: UmlUseCase,
    at: String? = null,
    id: String? = null,
): UmlExtend = extendById(baseId = base.id, extensionId = extension.id, extensionPoint = at, id = id)

/**
 * Creates an `<<extend>>` relationship between two use cases identified by ID.
 *
 * @param baseId ID of the extended (base) use case.
 * @param extensionId ID of the extending use case.
 * @param extensionPoint Name of the extension point in the base use case, if specified.
 * @param id Optional explicit ID override.
 */
public fun UmlModelScope.extendById(
    baseId: String,
    extensionId: String,
    extensionPoint: String? = null,
    id: String? = null,
): UmlExtend {
    val relId =
        id ?: UmlIds.disambiguate(
            candidate = UmlIds.extend(baseId = baseId, extensionId = extensionId),
            taken = takenIds,
        )
    takenIds += relId
    val rel = UmlExtend(id = relId, baseId = baseId, extensionId = extensionId, extensionPoint = extensionPoint)
    addRelationship(rel)
    return rel
}

// ── Builders ──────────────────────────────────────────────────────────────────

/**
 * Builder for inline display options of an [UmlActor].
 *
 * Implements [LayoutHintsScope] so that `layout { … }` is available in actor bodies:
 * ```kotlin
 * actor("Customer") {
 *     layout { col = 1; row = 1 }
 * }
 * ```
 */
@KumlDsl
public class ActorBuilder internal constructor(
    private val parentContainer: UmlContainerScope? = null,
) : UmlElementScope,
    LayoutHintsScope {
    override val metaclass: UmlMetaclass = UmlMetaclass.Actor

    override val container: UmlContainerScope
        get() =
            parentContainer
                ?: error("ActorBuilder has no container reference — stereotype() cannot resolve applied profiles.")

    public var visibility: Visibility = Visibility.PUBLIC

    /** Abstract classifier (UML-0043), shown in italics. */
    public var isAbstract: Boolean = false

    /** No classifier may specialize this one (UML-0043); not drawn, checked by validation. */
    public var isFinalSpecialization: Boolean = false

    /** The classifier may not be redefined (UML-0043); not drawn. */
    public var isLeaf: Boolean = false
    public val stereotypes: MutableList<String> = mutableListOf()
    internal val stereotypeApplications = mutableListOf<KumlStereotypeApplication>()
    override val layoutHintsBuilder: LayoutHintsBuilder = LayoutHintsBuilder()

    override fun addStereotype(app: KumlStereotypeApplication) {
        stereotypeApplications += app
    }
}

/**
 * Builder for inline display options of a [UmlUseCase].
 *
 * Implements [LayoutHintsScope] so that `layout { … }` is available in use-case bodies:
 * ```kotlin
 * useCase("Place Order") {
 *     layout { col = 2; row = 1 }
 * }
 * ```
 */
@KumlDsl
public class UseCaseBuilder internal constructor(
    private val parentContainer: UmlContainerScope? = null,
) : UmlElementScope,
    LayoutHintsScope {
    override val metaclass: UmlMetaclass = UmlMetaclass.UseCase

    override val container: UmlContainerScope
        get() =
            parentContainer
                ?: error("UseCaseBuilder has no container reference — stereotype() cannot resolve applied profiles.")

    public var visibility: Visibility = Visibility.PUBLIC

    /** Abstract classifier (UML-0043), shown in italics. */
    public var isAbstract: Boolean = false

    /** No classifier may specialize this one (UML-0043); not drawn, checked by validation. */
    public var isFinalSpecialization: Boolean = false

    /** The classifier may not be redefined (UML-0043); not drawn. */
    public var isLeaf: Boolean = false
    public val stereotypes: MutableList<String> = mutableListOf()
    internal val stereotypeApplications = mutableListOf<KumlStereotypeApplication>()
    override val layoutHintsBuilder: LayoutHintsBuilder = LayoutHintsBuilder()

    override fun addStereotype(app: KumlStereotypeApplication) {
        stereotypeApplications += app
    }
}
