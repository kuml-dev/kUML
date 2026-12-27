package dev.kuml.uml

import dev.kuml.core.model.KumlMetaValue
import kotlinx.serialization.EncodeDefault
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

// ─────────────────────────────────────────────────────────────────────────────
// UML 2.x object-diagram building blocks (V1.1).
//
// An object diagram is a snapshot of a runtime configuration: instances of
// classifiers, the values of their slots, and the links between them.
//
// Reference: UML 2.x § 9.5 (InstanceSpecification, Slot, ValueSpecification),
// rendered in UML notation as an underlined `name : ClassName` header with a
// slot compartment `attr = value` below it.
// ─────────────────────────────────────────────────────────────────────────────

/**
 * A UML 2.x `InstanceSpecification` — a runtime instance of one or more classifiers.
 *
 * Rendered as a rectangle with the header `name : ClassifierName` (both
 * underlined per UML convention) and a compartment listing the slot values.
 *
 * An instance realises any number of classifiers (UML-0054): none, one or several. Anonymous instances (empty
 * [name]) are supported via the colon-only header (`: User`); an instance without classifiers is drawn as its bare
 * name.
 *
 * @property name Instance name. Empty string for anonymous instances (`: User`).
 * @property classifierIds IDs of the [UmlClassifier]s this instance realises, in header order.
 * @property classifierNames Human-readable classifier names, parallel to [classifierIds] (denormalised so the
 *  renderer can produce the `name : Type1, Type2` header without a model-wide lookup).
 * @property slots Slot values for the instance's attributes.
 * @property specification Value of the instance as a whole, drawn below the header. `null` means no value is given;
 *  [UmlInstanceValue.Null] is an explicit value shown as `null`.
 * @property deploymentKind Set when the instance is an instance of a node, device, execution environment or artifact
 *  (UML-0055, Figure 9.27); drawn with the node or artifact notation. `null` for an ordinary instance.
 * @property deployedInstances Instances nested inside this node instance (deployment by nesting). Not part of the
 *  enclosing diagram's element list; reached through this instance.
 */
@Serializable
@OptIn(ExperimentalSerializationApi::class)
public data class UmlInstanceSpecification(
    override val id: String,
    override val name: String,
    val classifierIds: List<String> = emptyList(),
    val classifierNames: List<String> = emptyList(),
    override val visibility: Visibility = Visibility.PUBLIC,
    val slots: List<UmlSlot> = emptyList(),
    override val stereotypes: List<String> = emptyList(),
    override val metadata: Map<String, KumlMetaValue> = emptyMap(),
    override val appliedStereotypes: List<AppliedStereotype> = emptyList(),
    val specification: UmlInstanceValue? = null,
    @EncodeDefault(EncodeDefault.Mode.NEVER) val deploymentKind: UmlDeploymentInstanceKind? = null,
    @EncodeDefault(EncodeDefault.Mode.NEVER) val deployedInstances: List<UmlInstanceSpecification> = emptyList(),
) : UmlNamedElement,
    Stereotypable

/** What a deployment-flavoured [UmlInstanceSpecification] is an instance of (UML-0055). */
@Serializable
public enum class UmlDeploymentInstanceKind {
    @SerialName("node")
    NODE,

    @SerialName("device")
    DEVICE,

    @SerialName("executionEnvironment")
    EXECUTION_ENVIRONMENT,

    @SerialName("artifact")
    ARTIFACT,
}

/** True for node, device and execution environment: instances that can be a deployment target. */
public val UmlDeploymentInstanceKind.isNodeLike: Boolean get() = this != UmlDeploymentInstanceKind.ARTIFACT

/** True when this instance is a node, device or execution environment instance (a deployment target). */
public val UmlInstanceSpecification.isDeploymentTarget: Boolean get() = deploymentKind?.isNodeLike == true

/** True when this instance is an artifact instance (a deployable). */
public val UmlInstanceSpecification.isDeployedArtifact: Boolean get() = deploymentKind == UmlDeploymentInstanceKind.ARTIFACT

/**
 * A UML 2.x `Slot` — value(s) assigned to a defining feature of an instance.
 *
 * @property definingFeatureId ID of the [UmlProperty] this slot fills.
 *  Use `""` for slots that just label an ad-hoc attribute name (rare).
 * @property featureName Human-readable feature name (denormalised so the
 *  renderer doesn't have to chase classifier references).
 * @property values The slot values (literal, instance reference, or null), in order. A multi-valued feature has
 *  several, drawn as `phone = 1, 2`.
 * @property featureType Type name of the defining attribute, determined when the DSL builds the slot. Denormalised like
 *  [featureName], because `classifier(...)` is not serialised in an object diagram. `null` means no type is known and the
 *  slot is drawn as `name = value`. Taken verbatim from `UmlTypeRef.name`, qualified names included.
 */
@OptIn(ExperimentalSerializationApi::class)
@Serializable
public data class UmlSlot(
    val definingFeatureId: String,
    val featureName: String,
    val values: List<UmlInstanceValue>,
    @EncodeDefault(EncodeDefault.Mode.NEVER) val featureType: String? = null,
)

/**
 * The value held by a [UmlSlot], by a whole [UmlInstanceSpecification] or a link end.
 *
 * Sealed because UML 2.x permits only a small fixed set of value shapes in an
 * object-diagram context: a literal expression, a reference to another
 * instance, or an explicit `null`.
 */
@Serializable
public sealed interface UmlInstanceValue {
    /** A literal value rendered verbatim (already formatted, e.g. `"42"`, `"\"hi\""`, `"true"`). */
    @Serializable
    public data class Literal(
        val text: String,
    ) : UmlInstanceValue

    /** A reference to another [UmlInstanceSpecification] (by ID). */
    @Serializable
    public data class InstanceRef(
        val instanceId: String,
    ) : UmlInstanceValue

    /** Explicit absence of a value — rendered as `null`. */
    @Serializable
    public data object Null : UmlInstanceValue
}

/**
 * A UML 2.x link — an instance of a [UmlAssociation] connecting two
 * [UmlInstanceSpecification]s.
 *
 * V1.1 supports binary links only (two endpoints). N-ary links are V2.
 *
 * @property associationId Optional ID of the typing [UmlAssociation]. May be
 *  empty if the link is not derived from a named association.
 * @property sourceInstanceId ID of the source [UmlInstanceSpecification].
 * @property targetInstanceId ID of the target [UmlInstanceSpecification].
 * @property sourceRoleName Optional role label rendered at the source end.
 * @property targetRoleName Optional role label rendered at the target end.
 * @property navigable The end at [targetInstanceId] is navigable; it is drawn with an open arrowhead.
 */
@Serializable
public data class UmlLink(
    override val id: String,
    val associationId: String,
    val sourceInstanceId: String,
    val targetInstanceId: String,
    val sourceRoleName: String? = null,
    val targetRoleName: String? = null,
    override val metadata: Map<String, KumlMetaValue> = emptyMap(),
    val navigable: Boolean = false,
) : UmlRelationship

/** Header text of an instance (UML-0054): `name : A, B`, `: A, B` when anonymous, the bare name without classifiers. */
public val UmlInstanceSpecification.headerText: String
    get() {
        val types = classifierNames.filter { it.isNotBlank() }
        return when {
            types.isEmpty() -> name
            name.isEmpty() -> ": ${types.joinToString(", ")}"
            else -> "$name : ${types.joinToString(", ")}"
        }
    }
