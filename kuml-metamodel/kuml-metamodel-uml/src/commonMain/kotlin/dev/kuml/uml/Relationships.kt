package dev.kuml.uml

import dev.kuml.core.model.KumlMetaValue
import kotlinx.serialization.EncodeDefault
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.Serializable

/**
 * A UML relationship between two or more elements.
 *
 * Relationships reference their endpoints by [UmlElement.id] (String),
 * not by object reference. This keeps the model tree-shaped, serializable,
 * and diff-friendly. Resolution of id → element is handled by a later
 * index / resolver layer.
 */
@Serializable
public sealed interface UmlRelationship : UmlElement

// ── Association ───────────────────────────────────────────────────────────────

/**
 * A UML association between two classifiers.
 *
 * V1 assumes exactly two [ends]. The [aggregation] kind applies to the
 * whole association (COMPOSITE or SHARED on the owning end).
 *
 * @property name Optional association name (shown on the line label).
 * @property ends Exactly two [UmlAssociationEnd] values.
 * @property aggregation Aggregation kind for the source end (default: none).
 * @property stereotypes Simple display-label stereotype names (unvalidated), analog zu
 *   `UmlNamedElement.stereotypes`.
 */
@Serializable
public data class UmlAssociation(
    override val id: String,
    val name: String? = null,
    val ends: List<UmlAssociationEnd>,
    val aggregation: AggregationKind = AggregationKind.NONE,
    val stereotypes: List<String> = emptyList(),
    override val metadata: Map<String, KumlMetaValue> = emptyMap(),
    override val appliedStereotypes: List<AppliedStereotype> = emptyList(),
) : UmlRelationship,
    Stereotypable

/**
 * One end of a [UmlAssociation].
 *
 * @property typeId The [UmlElement.id] of the classifier at this end.
 * @property role Optional role name shown near the end.
 * @property multiplicity Multiplicity of this end (default: `1`).
 * @property navigable Whether this end is navigable from the other end.
 * @property multiplicityExplicit `true` when the author set [multiplicity] explicitly (DSL
 *   `multiplicity("1")` or `multiplicity = ...`). An explicit `1` is drawn as a label; the
 *   implicit default `1` is not. Omitted from JSON when `false`, so older documents still load.
 * @property ownedByClassifier `true` when the property of this end (typed by the classifier at this end) is
 *   owned by the classifier at the **opposite** end (the UML 2.5.1 ownership dot). The dot is drawn at this
 *   end. `false` means the end is owned by the association. In UML a classifier-owned end is navigable;
 *   kUML does not derive [navigable] from this flag. Omitted from JSON when `false`.
 * @property qualifiers Qualifiers of the property of this end (UML 2.5.1, 9.5.3), in declaration order. A qualifier
 *   narrows the lookup across the association: for a `Bank` with `accountNumber : Int` as qualifier at the `Person`
 *   end, a `Bank` and an account number identify at most one `Person`. The qualifier box is drawn at the classifier of
 *   the **opposite** end (the `Bank`). Only binary associations carry qualifiers (`KUML-UML-E017`). Omitted from JSON
 *   when empty, so older documents still load.
 */
@Serializable
@OptIn(ExperimentalSerializationApi::class)
public data class UmlAssociationEnd(
    val typeId: String,
    val role: String? = null,
    val multiplicity: Multiplicity = Multiplicity(),
    val navigable: Boolean = true,
    val multiplicityExplicit: Boolean = false,
    val ownedByClassifier: Boolean = false,
    @EncodeDefault(EncodeDefault.Mode.NEVER) val qualifiers: List<UmlProperty> = emptyList(),
)

// ── Generalization ────────────────────────────────────────────────────────────

/**
 * A UML generalization (inheritance) from a specific to a general classifier.
 *
 * @property specificId [UmlElement.id] of the more specific (child) classifier.
 * @property generalId [UmlElement.id] of the more general (parent) classifier.
 * @property isSubstitutable `false` if the specific classifier is not substitutable for the general one.
 */
@Serializable
@OptIn(ExperimentalSerializationApi::class)
public data class UmlGeneralization(
    override val id: String,
    val specificId: String,
    val generalId: String,
    override val metadata: Map<String, KumlMetaValue> = emptyMap(),
    override val appliedStereotypes: List<AppliedStereotype> = emptyList(),
    /** `false` if the specific classifier is not substitutable for the general one (UML-0043); not drawn. */
    @EncodeDefault(EncodeDefault.Mode.NEVER) val isSubstitutable: Boolean = true,
) : UmlRelationship,
    Stereotypable

// ── Interface Realization ─────────────────────────────────────────────────────

/**
 * A UML interface realization — a class implements an interface contract.
 *
 * @property implementingId [UmlElement.id] of the implementing class.
 * @property interfaceId [UmlElement.id] of the realized interface.
 */
@Serializable
public data class UmlInterfaceRealization(
    override val id: String,
    val implementingId: String,
    val interfaceId: String,
    override val metadata: Map<String, KumlMetaValue> = emptyMap(),
    override val appliedStereotypes: List<AppliedStereotype> = emptyList(),
) : UmlRelationship,
    Stereotypable

/**
 * A UML `Realization` between any two named elements (UML-0046): a specification is realized by an implementation,
 * for example a class by another class or a component by a class. Drawn like [UmlInterfaceRealization]: dashed line,
 * hollow triangle at the supplier. An [UmlInterfaceRealization] stays the dedicated form for class to interface.
 *
 * @property clientId [UmlElement.id] of the realizing element (the implementation).
 * @property supplierId [UmlElement.id] of the realized element (the specification).
 */
@Serializable
@OptIn(ExperimentalSerializationApi::class)
public data class UmlRealization(
    override val id: String,
    val clientId: String,
    val supplierId: String,
    @EncodeDefault(EncodeDefault.Mode.NEVER) override val metadata: Map<String, KumlMetaValue> = emptyMap(),
    @EncodeDefault(EncodeDefault.Mode.NEVER) override val appliedStereotypes: List<AppliedStereotype> = emptyList(),
) : UmlRelationship,
    Stereotypable

// ── Dependency ────────────────────────────────────────────────────────────────

/**
 * A UML dependency — the client element uses or depends on the supplier.
 *
 * @property clientId [UmlElement.id] of the dependent (client) element.
 * @property supplierId [UmlElement.id] of the element being depended upon (supplier).
 * @property name Optional stereotype or label (e.g. `"<<use>>"`, `"<<call>>"`).
 */
@Serializable
public data class UmlDependency(
    override val id: String,
    val clientId: String,
    val supplierId: String,
    val name: String? = null,
    override val metadata: Map<String, KumlMetaValue> = emptyMap(),
    override val appliedStereotypes: List<AppliedStereotype> = emptyList(),
) : UmlRelationship,
    Stereotypable

// ── Substitution ──────────────────────────────────────────────────────────────

/**
 * A UML substitution (UML-0017, UML 2.5.1 chapter 9.2): instances of the substituting classifier
 * [clientId] can be used where instances of the contract classifier [supplierId] are expected, without
 * a generalization. Drawn as a dashed line with an open arrowhead from client to supplier, labelled
 * `«substitute»`.
 */
@Serializable
@OptIn(ExperimentalSerializationApi::class)
public data class UmlSubstitution(
    override val id: String,
    val clientId: String,
    val supplierId: String,
    @EncodeDefault(EncodeDefault.Mode.NEVER) override val metadata: Map<String, KumlMetaValue> = emptyMap(),
    @EncodeDefault(EncodeDefault.Mode.NEVER) override val appliedStereotypes: List<AppliedStereotype> = emptyList(),
) : UmlRelationship,
    Stereotypable

// ── Manifestation ─────────────────────────────────────────────────────────────

/**
 * A UML manifestation (UML 2.5.1, 19.3.3, wave 80): an [UmlArtifact] ([artifactId]) physically embodies
 * a model element ([utilizedElementId], for example a component). Drawn as a dashed line with an open
 * arrowhead at the utilized element, labelled `«manifest»`.
 *
 * Deployment of an artifact stays a [UmlDependency] named `«deploy»` (a legacy shape kept so the JSON of
 * existing models does not change); the manifestation is a dedicated type.
 *
 * @property artifactId [UmlElement.id] of the artifact that manifests the element.
 * @property utilizedElementId [UmlElement.id] of the manifested element.
 * @property name Optional label, drawn after `«manifest»`.
 */
@Serializable
@OptIn(ExperimentalSerializationApi::class)
public data class UmlManifestation(
    override val id: String,
    val artifactId: String,
    val utilizedElementId: String,
    @EncodeDefault(EncodeDefault.Mode.NEVER) val name: String? = null,
    @EncodeDefault(EncodeDefault.Mode.NEVER) override val metadata: Map<String, KumlMetaValue> = emptyMap(),
    @EncodeDefault(EncodeDefault.Mode.NEVER) override val appliedStereotypes: List<AppliedStereotype> = emptyList(),
) : UmlRelationship,
    Stereotypable

// ── Deployment specification link ─────────────────────────────────────────────

/**
 * The dashed arrow from a [UmlDeploymentSpecification] ([specId]) to the artifact it configures ([clientId]),
 * labelled with the specification keyword. The DSL creates it together with the specification; it carries no
 * information beyond the specification's `deploymentId`, so the checks report a mismatch (`KUML-UML-E067`).
 *
 * @property specId [UmlElement.id] of the deployment specification.
 * @property clientId [UmlElement.id] of the deployed artifact (the client of the `«deploy»` dependency).
 */
@Serializable
@OptIn(ExperimentalSerializationApi::class)
public data class UmlDeploymentSpecLink(
    override val id: String,
    val specId: String,
    val clientId: String,
    @EncodeDefault(EncodeDefault.Mode.NEVER) override val metadata: Map<String, KumlMetaValue> = emptyMap(),
    @EncodeDefault(EncodeDefault.Mode.NEVER) override val appliedStereotypes: List<AppliedStereotype> = emptyList(),
) : UmlRelationship,
    Stereotypable

// ── Communication Path ────────────────────────────────────────────────────────

/**
 * A UML communication path — an association between two deployment [UmlNode]s over
 * which signals and messages are exchanged (UML 2.5, 19.3.3).
 *
 * Rendered as a plain solid line without arrowheads and without a stereotype label;
 * only an explicit [name] is drawn. Older models stored communication paths as a
 * [UmlDependency] named `«communicationPath»`; those are still read and drawn as before.
 *
 * @property end1Id [UmlElement.id] of the first connected node.
 * @property end2Id [UmlElement.id] of the second connected node.
 * @property name Optional label (drawn only when set).
 */
@Serializable
public data class UmlCommunicationPath(
    override val id: String,
    val end1Id: String,
    val end2Id: String,
    val name: String? = null,
    override val metadata: Map<String, KumlMetaValue> = emptyMap(),
    override val appliedStereotypes: List<AppliedStereotype> = emptyList(),
) : UmlRelationship,
    Stereotypable
