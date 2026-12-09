package dev.kuml.uml.dsl

import dev.kuml.core.dsl.KumlDsl
import dev.kuml.uml.AggregationKind
import dev.kuml.uml.Multiplicity
import dev.kuml.uml.UmlAssociation
import dev.kuml.uml.UmlAssociationEnd
import dev.kuml.uml.UmlClassifier
import dev.kuml.uml.UmlProperty
import dev.kuml.uml.UmlTypeRef
import dev.kuml.uml.ids.UmlIds

/**
 * Builder for one end of a [UmlAssociation].
 *
 * Instantiated automatically within [AssociationBuilder.source] and
 * [AssociationBuilder.target] lambdas.
 */
@KumlDsl
class AssociationEndBuilder internal constructor(
    internal val typeId: String,
) {
    /** Optional role name shown near this end. */
    var role: String? = null

    /** Multiplicity of this end. */
    var multiplicity: Multiplicity = Multiplicity()
        set(value) {
            field = value
            multiplicityExplicit = true
        }

    private var multiplicityExplicit: Boolean = false

    /** `false` hides the navigation arrow on this end. */
    var navigable: Boolean = true

    /**
     * `true` draws the ownership dot at this end: the property typed by this end's classifier is owned by the
     * classifier at the opposite end. Does not change [navigable].
     */
    var ownedByClassifier: Boolean = false

    /**
     * Sets [multiplicity] from a compact string such as `"1"`, `"0..1"`,
     * `"1..*"`, or `"0..*"`.
     */
    fun multiplicity(spec: String) {
        multiplicity = parseMultiplicity(spec)
    }

    private val qualifiers = mutableListOf<Pair<String, UmlTypeRef>>()

    /**
     * Adds a qualifier to the property of this end (UML 2.5.1, 9.5.3), for example the account number of a bank.
     * Call it once per qualifier; the order is kept. The qualifier box appears at the **opposite** (qualified)
     * classifier, not at this end's own classifier: `target { qualifier("accountNumber", "Int") }` puts the box at
     * the source classifier. Only binary associations carry qualifiers.
     */
    fun qualifier(
        name: String,
        type: String,
    ) {
        qualifiers += name to UmlTypeRef(name = type)
    }

    /** Like [qualifier], with the type given as type reference (keeps a referenced ID, for example from a printer). */
    fun qualifier(
        name: String,
        type: UmlTypeRef,
    ) {
        qualifiers += name to type
    }

    /** Like [qualifier], with the type given as classifier handle. */
    fun qualifier(
        name: String,
        type: UmlClassifier,
    ) {
        qualifiers += name to UmlTypeRef(name = type.name, referencedId = type.id)
    }

    internal fun build(
        assocId: String,
        index: Int,
        takenIds: MutableSet<String>,
    ): UmlAssociationEnd =
        UmlAssociationEnd(
            typeId = typeId,
            role = role,
            multiplicity = multiplicity,
            navigable = navigable,
            multiplicityExplicit = multiplicityExplicit,
            ownedByClassifier = ownedByClassifier,
            qualifiers =
                qualifiers.map { (qualifierName, qualifierType) ->
                    val id = UmlIds.disambiguate(candidate = "$assocId-e$index-q-$qualifierName", taken = takenIds)
                    takenIds += id
                    UmlProperty(id = id, name = qualifierName, type = qualifierType)
                },
        )
}

/**
 * Builder for a [UmlAssociation].
 *
 * Do not instantiate directly — use one of the [association] extension functions
 * on a [UmlModelScope].
 */
@KumlDsl
class AssociationBuilder internal constructor(
    private val sourceTypeRef: UmlTypeRef,
    private val targetTypeRef: UmlTypeRef,
    private val takenIds: MutableSet<String>,
    private val explicitId: String?,
) {
    /** Optional association name shown on the connecting line. */
    var name: String? = null

    /** Aggregation kind for the source end (default: [AggregationKind.NONE]). */
    var aggregation: AggregationKind = AggregationKind.NONE

    /** Simple display-label stereotype names, e.g. `stereotypes += "FK"`. */
    val stereotypes: MutableList<String> = mutableListOf()

    private val sourceEnd = AssociationEndBuilder(typeId = sourceTypeRef.referencedId ?: sourceTypeRef.name)
    private val targetEnd = AssociationEndBuilder(typeId = targetTypeRef.referencedId ?: targetTypeRef.name)

    /**
     * Configures the source end of this association.
     *
     * ```kotlin
     * association(source = "Order", target = "Item") {
     *     source { multiplicity("1") }
     *     target { multiplicity("1..*") }
     * }
     * ```
     */
    fun source(block: AssociationEndBuilder.() -> Unit) {
        sourceEnd.block()
    }

    /** Configures the target end of this association. */
    fun target(block: AssociationEndBuilder.() -> Unit) {
        targetEnd.block()
    }

    internal fun build(): UmlAssociation {
        val srcId = sourceTypeRef.referencedId ?: sourceTypeRef.name
        val tgtId = targetTypeRef.referencedId ?: targetTypeRef.name
        val assocId =
            explicitId
                ?: UmlIds.disambiguate(
                    candidate = UmlIds.association(sourceId = srcId, targetId = tgtId, name = name),
                    taken = takenIds,
                )
        takenIds += assocId
        return UmlAssociation(
            id = assocId,
            name = name,
            aggregation = aggregation,
            stereotypes = stereotypes.toList(),
            ends =
                listOf(
                    sourceEnd.build(assocId = assocId, index = 0, takenIds = takenIds),
                    targetEnd.build(assocId = assocId, index = 1, takenIds = takenIds),
                ),
        )
    }
}

// ── Extension functions ───────────────────────────────────────────────────────

/**
 * Adds a [UmlAssociation] between two elements referenced by [UmlTypeRef].
 *
 * @param source Type reference for the source end.
 * @param target Type reference for the target end.
 * @param id Optional explicit ID override.
 */
fun UmlModelScope.association(
    source: UmlTypeRef,
    target: UmlTypeRef,
    id: String? = null,
    block: AssociationBuilder.() -> Unit = {},
): UmlAssociation {
    val builder = AssociationBuilder(sourceTypeRef = source, targetTypeRef = target, takenIds = takenIds, explicitId = id)
    builder.block()
    val assoc = builder.build()
    addRelationship(assoc)
    return assoc
}

/**
 * Adds a [UmlAssociation] between two classifiers referenced by string ID.
 *
 * ```kotlin
 * association(sourceId = "domain::Order", targetId = "domain::Item") {
 *     source { multiplicity("1") }
 *     target { multiplicity("1..*") }
 *     aggregation = COMPOSITE
 * }
 * ```
 */
fun UmlModelScope.association(
    sourceId: String,
    targetId: String,
    id: String? = null,
    block: AssociationBuilder.() -> Unit = {},
): UmlAssociation = association(source = typeRef(sourceId), target = typeRef(targetId), id = id, block = block)

/**
 * Adds a [UmlAssociation] between two classifiers via builder handles.
 *
 * ```kotlin
 * val order = classOf("Order") { … }
 * val item = classOf("Item") { … }
 * association(source = order, target = item) {
 *     aggregation = COMPOSITE
 * }
 * ```
 */
fun UmlModelScope.association(
    source: UmlClassifier,
    target: UmlClassifier,
    id: String? = null,
    block: AssociationBuilder.() -> Unit = {},
): UmlAssociation = association(source = typeRef(source), target = typeRef(target), id = id, block = block)

/**
 * An association end for the list form of [association] (UML-0053), for example a ternary association.
 *
 * @param typeId ID of the classifier at this end.
 */
fun associationEnd(
    typeId: String,
    role: String? = null,
    multiplicity: Multiplicity? = null,
    navigable: Boolean = true,
): UmlAssociationEnd =
    UmlAssociationEnd(
        typeId = typeId,
        role = role,
        multiplicity = multiplicity ?: Multiplicity(),
        navigable = navigable,
        multiplicityExplicit = multiplicity != null,
    )

/** Overload with the classifier given as handle. */
fun associationEnd(
    type: UmlClassifier,
    role: String? = null,
    multiplicity: Multiplicity? = null,
    navigable: Boolean = true,
): UmlAssociationEnd = associationEnd(typeId = type.id, role = role, multiplicity = multiplicity, navigable = navigable)

/**
 * Adds an association with any number of ends, at least two (UML-0053). With three or more ends it is an n-ary
 * association: the model, validation and XMI keep it, the renderers do not draw it yet and `kuml validate` reports
 * `KUML-UML-W009`. The two-end forms above stay the way to declare a binary association.
 *
 * ```kotlin
 * association(ends = listOf(associationEnd(student), associationEnd(course), associationEnd(term)), name = "Enrolment")
 * ```
 */
fun UmlModelScope.association(
    ends: List<UmlAssociationEnd>,
    name: String? = null,
    id: String? = null,
): UmlAssociation {
    require(ends.size >= 2) { "association needs at least two ends, got ${ends.size}" }
    val assocId =
        id
            ?: UmlIds.disambiguate(
                candidate = UmlIds.association(sourceId = ends.first().typeId, targetId = ends.last().typeId, name = name),
                taken = takenIds,
            )
    takenIds += assocId
    val assoc = UmlAssociation(id = assocId, name = name, ends = ends)
    addRelationship(assoc)
    return assoc
}
