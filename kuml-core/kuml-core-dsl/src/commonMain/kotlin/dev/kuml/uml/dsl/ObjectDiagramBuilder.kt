package dev.kuml.uml.dsl

import dev.kuml.core.dsl.KumlDsl
import dev.kuml.core.dsl.layout.DiagramLayoutScope
import dev.kuml.core.model.DiagramType
import dev.kuml.core.model.KumlDiagram
import dev.kuml.core.model.ObjectDiagramConfig
import dev.kuml.core.model.layout.LayoutSpecCollector
import dev.kuml.profile.KumlProfile
import dev.kuml.uml.UmlAssociation
import dev.kuml.uml.UmlClass
import dev.kuml.uml.UmlClassifier
import dev.kuml.uml.UmlComment
import dev.kuml.uml.UmlCommentLink
import dev.kuml.uml.UmlElement
import dev.kuml.uml.UmlInstanceSpecification
import dev.kuml.uml.UmlInstanceValue
import dev.kuml.uml.UmlLink
import dev.kuml.uml.UmlNamedElement
import dev.kuml.uml.UmlProperty
import dev.kuml.uml.UmlRelationship
import dev.kuml.uml.ids.UmlIds

/**
 * Builder for a UML 2.x object diagram (V1.1).
 *
 * An object diagram is a snapshot — it shows *instances* of classifiers and the
 * *links* between them rather than the type structure. Typical use cases:
 *
 *  - illustrating a specific configuration the class diagram is meant to permit,
 *  - capturing test fixtures pictorially,
 *  - documenting examples in API references.
 *
 * Available builders inside the lambda:
 *  - [classifier] (declares a class for [instanceOf] without drawing it),
 *  - [instanceOf] (creates a [UmlInstanceSpecification]),
 *  - [UmlInstanceSpecificationBuilder.slot] (inside `instanceOf { … }`),
 *  - [UmlInstanceSpecificationBuilder.value] (inside `instanceOf { … }`, value of the instance as a whole),
 *  - [link] (creates a binary [UmlLink] between two instances).
 *
 * Example:
 *
 * ```kotlin
 * objectDiagram(name = "Order #42 snapshot") {
 *     val customerClass = classifier(name = "Customer")
 *     val orderClass = classifier(name = "Order")
 *     val alice = instanceOf(classifier = customerClass, name = "alice") {
 *         slot(feature = "name", value = literal("Alice"))
 *     }
 *     val order42 = instanceOf(classifier = orderClass, name = "order42") {
 *         slot(feature = "amount", value = literal("19.95"))
 *     }
 *     instanceOf(classifier = orderClass, name = "total") { value(literal("19.95")) }
 *     link(from = alice, to = order42, targetRole = "orders", navigable = true)
 * }
 * ```
 *
 * Do not instantiate directly — use the [objectDiagram] entry-point function.
 */
@KumlDsl
public class ObjectDiagramBuilder(
    private val name: String,
) : UmlModelScope,
    DiagramLayoutScope {
    override val layoutCollector: LayoutSpecCollector = LayoutSpecCollector()
    override val containerId: String? = null
    override val takenIds: MutableSet<String> = mutableSetOf()

    private val appliedProfilesList = mutableListOf<KumlProfile>()
    private val elements = mutableListOf<UmlElement>()

    /** IDs of the [classifier] declarations; separate, so they never change the IDs of instances and links. */
    private val declaredClassifierIds = mutableSetOf<String>()

    // ── Display options ───────────────────────────────────────────────────────

    public var showClassifierType: Boolean = true
    public var showSlotCompartment: Boolean = true
    public var showNullSlots: Boolean = true

    /** Draw `name : Type = value` for slots whose attribute type is known (default). `false` draws `name = value`. */
    public var showSlotTypes: Boolean = true

    // ── UmlModelScope ─────────────────────────────────────────────────────────

    override fun addNamedElement(element: UmlNamedElement) {
        requireObjectDiagramElement(element)
        elements += element
        takenIds += element.id
    }

    override fun addRelationship(relationship: UmlRelationship) {
        requireObjectDiagramRelationship(relationship)
        elements += relationship
        takenIds += relationship.id
    }

    /**
     * Adds a [UmlComment] (UML note) to this diagram.
     *
     * Comment/Note support (V0.23.1+) is available for all UML diagram types
     * — see `UmlModelScope.addComment` KDoc.
     */
    override fun addComment(comment: UmlComment) {
        elements += comment
        takenIds += comment.id
    }

    // ── Builders ──────────────────────────────────────────────────────────────

    /**
     * Declares a classifier for [instanceOf]. It is NOT part of the diagram: not drawn, not serialised.
     *
     * Attributes declared in [block] are found by [UmlInstanceSpecificationBuilder.slot]. Only classes can be
     * declared. `extends` / `implements` in the block are rejected, because an object diagram cannot hold them.
     *
     * @param name Classifier name, shown in the instance header.
     * @param id Optional explicit ID. Default: derived from [name].
     * @param block Class body, as in `classOf { }`.
     */
    public fun classifier(
        name: String,
        id: String? = null,
        block: ClassBuilder.() -> Unit = {},
    ): UmlClass {
        val builder =
            ClassBuilder(
                name = name,
                parentId = containerId,
                takenIds = declaredClassifierIds,
                explicitId = id,
                container = this,
            )
        builder.block()
        val declared = builder.buildClass()
        require(builder.buildPendingGeneralizations().isEmpty() && builder.buildPendingRealizations().isEmpty()) {
            "[${this.name}] classifier '$name' must not declare extends/implements: an object diagram holds no " +
                "type-level relationships (use classDiagram { })."
        }
        return declared
    }

    /**
     * Creates an instance of [classifier] and adds it to this diagram.
     *
     * @param classifier The classifier the instance realises (typically a [dev.kuml.uml.UmlClass]).
     * @param name Instance name. Empty for anonymous instances (`: User`).
     * @param id Optional explicit ID. Default: derived from name + classifier.
     * @param block Configuration block; see [UmlInstanceSpecificationBuilder.slot].
     * @return The built [UmlInstanceSpecification] — capture it in a `val` to
     *   pass to [link].
     */
    public fun instanceOf(
        classifier: UmlClassifier,
        name: String = "",
        id: String? = null,
        block: UmlInstanceSpecificationBuilder.() -> Unit = {},
    ): UmlInstanceSpecification = instanceOf(classifiers = listOf(classifier), name = name, id = id, block = block)

    /**
     * Creates an instance of several [classifiers] (UML-0054); the header lists them as `name : A, B`. An empty list
     * creates an instance without classifier, drawn as its bare name.
     *
     * @param classifiers The classifiers the instance realises, in header order.
     * @param name Instance name. Empty for anonymous instances.
     * @param id Optional explicit ID. Default: derived from name + first classifier.
     * @param block Configuration block; slots are looked up in all classifiers, first match wins.
     */
    public fun instanceOf(
        classifiers: List<UmlClassifier>,
        name: String = "",
        id: String? = null,
        block: UmlInstanceSpecificationBuilder.() -> Unit = {},
    ): UmlInstanceSpecification {
        val instanceId =
            id ?: UmlIds.disambiguate(
                candidate =
                    UmlIds.child(
                        parentId = containerId,
                        name = "${name.ifEmpty { "anon" }}@${classifiers.joinToString("+") { it.name }}",
                    ),
                taken = takenIds,
            )
        val builder = UmlInstanceSpecificationBuilder(classifiers = classifiers, instanceName = name)
        builder.apply(block)
        val instance =
            UmlInstanceSpecification(
                id = instanceId,
                name = name,
                classifierIds = classifiers.map { it.id },
                classifierNames = classifiers.map { it.name },
                slots = builder.buildSlots(),
                specification = builder.buildSpecification(),
            )
        addNamedElement(instance)
        return instance
    }

    /**
     * Creates a binary [UmlLink] between two instances.
     *
     * @param from Source instance.
     * @param to Target instance.
     * @param association Optional typing [UmlAssociation]. Pass `null` for a
     *   bare link not derived from a named association.
     * @param sourceRole Optional role label rendered near the source end.
     * @param targetRole Optional role label rendered near the target end.
     * @param navigable The end at [to] is navigable and gets an open arrowhead. Only the [to] end can be navigable;
     *   for the opposite direction add a second link.
     */
    public fun link(
        from: UmlInstanceSpecification,
        to: UmlInstanceSpecification,
        association: UmlAssociation? = null,
        sourceRole: String? = null,
        targetRole: String? = null,
        navigable: Boolean = false,
    ): UmlLink {
        val linkId =
            UmlIds.disambiguate(
                candidate = "link::${from.id}-->${to.id}",
                taken = takenIds,
            )
        val link =
            UmlLink(
                id = linkId,
                associationId = association?.id ?: "",
                sourceInstanceId = from.id,
                targetInstanceId = to.id,
                sourceRoleName = sourceRole,
                targetRoleName = targetRole,
                navigable = navigable,
            )
        addRelationship(link)
        return link
    }

    // ── Validation ────────────────────────────────────────────────────────────

    private fun requireObjectDiagramElement(element: UmlNamedElement) {
        val rejected =
            when (element) {
                is UmlInstanceSpecification -> null // ✓
                is dev.kuml.uml.UmlClass ->
                    "UmlClass (object diagrams contain instances, not classifiers; declare it with classifier(name = …))"
                is dev.kuml.uml.UmlInterface -> "UmlInterface (use classDiagram { })"
                is dev.kuml.uml.UmlDataType -> "UmlDataType (use classDiagram { })"
                is dev.kuml.uml.UmlEnumeration -> "UmlEnumeration (use classDiagram { })"
                is dev.kuml.uml.UmlStateMachine -> "UmlStateMachine (use stateDiagram { })"
                is dev.kuml.uml.UmlInteraction -> "UmlInteraction (use sequenceDiagram { })"
                is dev.kuml.uml.UmlActor -> "UmlActor (use useCaseDiagram { })"
                is dev.kuml.uml.UmlUseCase -> "UmlUseCase (use useCaseDiagram { })"
                is dev.kuml.uml.UmlComponent -> "UmlComponent (use componentDiagram { })"
                is dev.kuml.uml.UmlNode ->
                    "UmlNode (object diagrams contain instances; declare the type with nodeType(...) and use instanceOf(node = ...))"
                is dev.kuml.uml.UmlArtifact ->
                    "UmlArtifact (object diagrams contain instances; declare the type with artifactType(...) and use instanceOf(artifact = ...))"
                else -> null
            }
        require(rejected == null) {
            "[$name] $rejected is not a valid element for an object diagram."
        }
    }

    private fun requireObjectDiagramRelationship(rel: UmlRelationship) {
        val rejected =
            when (rel) {
                is UmlLink -> null // ✓
                is UmlCommentLink -> null // ✓
                is dev.kuml.uml.UmlInclude -> "UmlInclude (use useCaseDiagram { })"
                is dev.kuml.uml.UmlExtend -> "UmlExtend (use useCaseDiagram { })"
                is dev.kuml.uml.UmlConnector -> "UmlConnector (use componentDiagram { })"
                is dev.kuml.uml.UmlAssociation,
                is dev.kuml.uml.UmlGeneralization,
                is dev.kuml.uml.UmlInterfaceRealization,
                is dev.kuml.uml.UmlDependency,
                is dev.kuml.uml.UmlTemplateBinding,
                is dev.kuml.uml.UmlSubstitution,
                is dev.kuml.uml.UmlRealization,
                -> "${rel::class.simpleName} (object diagrams hold UmlLink, not type-level relationships)"
                else -> null
            }
        require(rejected == null) {
            "[$name] $rejected is not a valid relationship for an object diagram."
        }
    }

    // ── Build ─────────────────────────────────────────────────────────────────

    /** Builds the immutable [KumlDiagram] with [ObjectDiagramConfig] attached. */
    override fun addAppliedProfile(profile: KumlProfile) {
        appliedProfilesList += profile
    }

    override fun appliedProfiles(): List<KumlProfile> = appliedProfilesList.toList()

    public fun build(): KumlDiagram =
        KumlDiagram(
            layout = layoutCollector.result(),
            name = name,
            type = DiagramType.OBJECT,
            elements = elements.toList(),
            config =
                ObjectDiagramConfig(
                    showClassifierType = showClassifierType,
                    showSlotCompartment = showSlotCompartment,
                    showNullSlots = showNullSlots,
                    showSlotTypes = showSlotTypes,
                ),
        )
}

/**
 * Scope inside an `instanceOf(…) { }` block: [slot] declarations and at most one [value].
 */
@KumlDsl
public class UmlInstanceSpecificationBuilder internal constructor(
    private val classifiers: List<UmlClassifier>,
    private val instanceName: String,
) {
    private val slots = mutableListOf<dev.kuml.uml.UmlSlot>()
    private var specification: UmlInstanceValue? = null

    /**
     * Sets the value of the instance as a whole (drawn below the header, without a feature name). This is not the
     * `value` parameter of [slot], which fills one feature. Allowed once per instance.
     */
    public fun value(value: UmlInstanceValue) {
        check(specification == null) { "value(...) already set for instance '$instanceName'" }
        specification = value
    }

    /**
     * Adds a slot for a feature by *name*. The feature is looked up among the
     * classifier's attributes — if no match is found, the slot is still
     * recorded with an empty `definingFeatureId` (the renderer falls back to
     * the supplied [feature] string for the label).
     *
     * The slot type is derived from the matched attribute (`name : Type = value`). Only the classifier's own attributes
     * are searched, inherited ones are not resolved; without a match the slot has no type.
     */
    public fun slot(
        feature: String,
        value: UmlInstanceValue,
    ): Unit = slot(feature = feature, values = listOf(value))

    /**
     * Adds a slot with several values (UML-0054), drawn as `phone = 1, 2`. Calling [slot] again for the same feature
     * does not add a second slot: the values are appended to the first, in call order.
     */
    public fun slot(
        feature: String,
        values: List<UmlInstanceValue>,
    ) {
        val definingFeature: UmlProperty? = lookupFeature(feature)
        addSlot(
            definingFeatureId = definingFeature?.id ?: "",
            featureName = feature,
            values = values,
            featureType = definingFeature?.type?.name?.takeIf { it.isNotBlank() },
        )
    }

    /** Adds a slot for a feature given as a typed [UmlProperty]; the slot type is taken from its type. */
    public fun slot(
        feature: UmlProperty,
        value: UmlInstanceValue,
    ): Unit = slot(feature = feature, values = listOf(value))

    /** Several values for a typed feature; see [slot] with a name. */
    public fun slot(
        feature: UmlProperty,
        values: List<UmlInstanceValue>,
    ): Unit =
        addSlot(
            definingFeatureId = feature.id,
            featureName = feature.name,
            values = values,
            featureType = feature.type.name.takeIf { it.isNotBlank() },
        )

    private fun addSlot(
        definingFeatureId: String,
        featureName: String,
        values: List<UmlInstanceValue>,
        featureType: String?,
    ) {
        val existing = slots.indexOfFirst { it.definingFeatureId == definingFeatureId && it.featureName == featureName }
        if (existing >= 0) {
            slots[existing] = slots[existing].copy(values = slots[existing].values + values)
        } else {
            slots +=
                dev.kuml.uml.UmlSlot(
                    definingFeatureId = definingFeatureId,
                    featureName = featureName,
                    values = values,
                    featureType = featureType,
                )
        }
    }

    private fun lookupFeature(name: String): UmlProperty? =
        classifiers.firstNotNullOfOrNull { c ->
            when (c) {
                is dev.kuml.uml.UmlClass -> c.attributes.firstOrNull { it.name == name }
                is dev.kuml.uml.UmlInterface -> c.attributes.firstOrNull { it.name == name }
                is dev.kuml.uml.UmlDataType -> c.attributes.firstOrNull { it.name == name }
                else -> null
            }
        }

    internal fun buildSlots(): List<dev.kuml.uml.UmlSlot> = slots.toList()

    internal fun buildSpecification(): UmlInstanceValue? = specification
}

// ── Value helpers ────────────────────────────────────────────────────────────

/** Convenience: literal slot value from a raw string. */
public fun literal(text: String): UmlInstanceValue = UmlInstanceValue.Literal(text)

/** Convenience: literal slot value from any toString()-friendly value. */
public fun literal(value: Number): UmlInstanceValue = UmlInstanceValue.Literal(value.toString())

/** Convenience: literal slot value from a boolean. */
public fun literal(value: Boolean): UmlInstanceValue = UmlInstanceValue.Literal(value.toString())

/** Convenience: instance-reference slot value pointing at another instance. */
public fun ref(instance: UmlInstanceSpecification): UmlInstanceValue = UmlInstanceValue.InstanceRef(instance.id)

/** Convenience: explicit null slot value. */
public val nullValue: UmlInstanceValue = UmlInstanceValue.Null
