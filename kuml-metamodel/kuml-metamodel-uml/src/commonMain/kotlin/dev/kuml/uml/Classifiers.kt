package dev.kuml.uml

import dev.kuml.core.model.KumlMetaValue
import kotlinx.serialization.EncodeDefault
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.Serializable

/**
 * A UML classifier — a type that can own features and participate in relationships.
 *
 * Sealed subtypes cover all V1-relevant structural classifiers:
 * [UmlClass], [UmlInterface], [UmlDataType], [UmlEnumeration], [UmlActor], [UmlUseCase], [UmlComponent].
 */
@Serializable
public sealed interface UmlClassifier : UmlNamedElement {
    /** `true` for an abstract classifier (UML-0043); shown in italics. */
    public val isAbstract: Boolean

    /** `true` if no classifier may specialize this one (UML-0043); not drawn, checked by validation. */
    public val isFinalSpecialization: Boolean

    /** `true` if this classifier may not be redefined in a specialization (UML-0043); not drawn. */
    public val isLeaf: Boolean
}

// ── Class ─────────────────────────────────────────────────────────────────────

/**
 * A UML class.
 *
 * @property isAbstract `true` for abstract classes.
 * @property attributes Owned properties (attributes).
 * @property operations Owned operations.
 * @property constraints OCL or other constraints attached to this class.
 *   Structural placeholder — interpretation is Phase 2 ([kuml-core-ocl]).
 */
@Serializable
@OptIn(ExperimentalSerializationApi::class)
public data class UmlClass(
    override val id: String,
    override val name: String,
    override val visibility: Visibility = Visibility.PUBLIC,
    override val isAbstract: Boolean = false,
    val attributes: List<UmlProperty> = emptyList(),
    val operations: List<UmlOperation> = emptyList(),
    val constraints: List<UmlConstraint> = emptyList(),
    override val stereotypes: List<String> = emptyList(),
    override val metadata: Map<String, KumlMetaValue> = emptyMap(),
    override val appliedStereotypes: List<AppliedStereotype> = emptyList(),
    /** Parts of the internal structure (UML-0009), drawn as nested boxes. */
    @EncodeDefault(EncodeDefault.Mode.NEVER) val parts: List<UmlPart> = emptyList(),
    /** Formal template parameters (UML-0003); a class with parameters is a template. */
    @EncodeDefault(EncodeDefault.Mode.NEVER) override val templateParameters: List<UmlTemplateParameter> = emptyList(),
    @EncodeDefault(EncodeDefault.Mode.NEVER) override val isFinalSpecialization: Boolean = false,
    @EncodeDefault(EncodeDefault.Mode.NEVER) override val isLeaf: Boolean = false,
    /** IDs of the classifiers this one redefines (UML-0044, `redefinedClassifier`); checked by validation. */
    @EncodeDefault(EncodeDefault.Mode.NEVER) val redefinedClassifierIds: List<String> = emptyList(),
    @EncodeDefault(EncodeDefault.Mode.NEVER) override val collaborationUses: List<UmlCollaborationUse> = emptyList(),
    @EncodeDefault(EncodeDefault.Mode.NEVER) override val representationId: String? = null,
) : UmlClassifier,
    UmlTemplateable,
    UmlCollaborationUseOwner,
    Stereotypable

// ── Interface ─────────────────────────────────────────────────────────────────

/**
 * A UML interface — a classifier that declares a contract without implementation.
 *
 * @property attributes Owned properties (rare in interfaces but permitted by UML 2.x).
 * @property operations Owned operation specifications.
 */
@Serializable
@OptIn(ExperimentalSerializationApi::class)
public data class UmlInterface(
    override val id: String,
    override val name: String,
    override val visibility: Visibility = Visibility.PUBLIC,
    val attributes: List<UmlProperty> = emptyList(),
    val operations: List<UmlOperation> = emptyList(),
    val constraints: List<UmlConstraint> = emptyList(),
    override val stereotypes: List<String> = emptyList(),
    override val metadata: Map<String, KumlMetaValue> = emptyMap(),
    override val appliedStereotypes: List<AppliedStereotype> = emptyList(),
    @EncodeDefault(EncodeDefault.Mode.NEVER) override val isAbstract: Boolean = false,
    @EncodeDefault(EncodeDefault.Mode.NEVER) override val isFinalSpecialization: Boolean = false,
    @EncodeDefault(EncodeDefault.Mode.NEVER) override val isLeaf: Boolean = false,
    /** IDs of the classifiers this one redefines (UML-0044, `redefinedClassifier`); checked by validation. */
    @EncodeDefault(EncodeDefault.Mode.NEVER) val redefinedClassifierIds: List<String> = emptyList(),
    /** Formal template parameters (UML-0040); an interface with parameters is a template. */
    @EncodeDefault(EncodeDefault.Mode.NEVER) override val templateParameters: List<UmlTemplateParameter> = emptyList(),
    @EncodeDefault(EncodeDefault.Mode.NEVER) override val collaborationUses: List<UmlCollaborationUse> = emptyList(),
    @EncodeDefault(EncodeDefault.Mode.NEVER) override val representationId: String? = null,
) : UmlClassifier,
    UmlTemplateable,
    UmlCollaborationUseOwner,
    Stereotypable

// ── DataType ──────────────────────────────────────────────────────────────────

/**
 * A UML data type (UML 2.5.1 §10.2): a classifier whose instances are identified only by their value.
 * It may own attributes and operations. A data type may only generalize another data type.
 */
@Serializable
@OptIn(ExperimentalSerializationApi::class)
public data class UmlDataType(
    override val id: String,
    override val name: String,
    override val visibility: Visibility = Visibility.PUBLIC,
    val attributes: List<UmlProperty> = emptyList(),
    val operations: List<UmlOperation> = emptyList(),
    val constraints: List<UmlConstraint> = emptyList(),
    override val stereotypes: List<String> = emptyList(),
    override val metadata: Map<String, KumlMetaValue> = emptyMap(),
    override val appliedStereotypes: List<AppliedStereotype> = emptyList(),
    @EncodeDefault(EncodeDefault.Mode.NEVER) override val isAbstract: Boolean = false,
    @EncodeDefault(EncodeDefault.Mode.NEVER) override val isFinalSpecialization: Boolean = false,
    @EncodeDefault(EncodeDefault.Mode.NEVER) override val isLeaf: Boolean = false,
    /** IDs of the classifiers this one redefines (UML-0044, `redefinedClassifier`); checked by validation. */
    @EncodeDefault(EncodeDefault.Mode.NEVER) val redefinedClassifierIds: List<String> = emptyList(),
    /** Formal template parameters (UML-0040); a data type with parameters is a template. */
    @EncodeDefault(EncodeDefault.Mode.NEVER) override val templateParameters: List<UmlTemplateParameter> = emptyList(),
) : UmlClassifier,
    UmlTemplateable,
    Stereotypable

// ── Enumeration ───────────────────────────────────────────────────────────────

/** A UML enumeration. */
@Serializable
@OptIn(ExperimentalSerializationApi::class)
public data class UmlEnumeration(
    override val id: String,
    override val name: String,
    override val visibility: Visibility = Visibility.PUBLIC,
    val literals: List<UmlEnumerationLiteral> = emptyList(),
    override val stereotypes: List<String> = emptyList(),
    override val metadata: Map<String, KumlMetaValue> = emptyMap(),
    override val appliedStereotypes: List<AppliedStereotype> = emptyList(),
    @EncodeDefault(EncodeDefault.Mode.NEVER) override val isAbstract: Boolean = false,
    @EncodeDefault(EncodeDefault.Mode.NEVER) override val isFinalSpecialization: Boolean = false,
    @EncodeDefault(EncodeDefault.Mode.NEVER) override val isLeaf: Boolean = false,
    /** Formal template parameters (UML-0040). */
    @EncodeDefault(EncodeDefault.Mode.NEVER) override val templateParameters: List<UmlTemplateParameter> = emptyList(),
) : UmlClassifier,
    UmlTemplateable,
    Stereotypable

/** A single literal value of a [UmlEnumeration]. */
@Serializable
public data class UmlEnumerationLiteral(
    override val id: String,
    override val name: String,
    override val visibility: Visibility = Visibility.PUBLIC,
    override val stereotypes: List<String> = emptyList(),
    override val metadata: Map<String, KumlMetaValue> = emptyMap(),
) : UmlNamedElement

// ── Package ───────────────────────────────────────────────────────────────────

/**
 * A UML package that groups named elements.
 *
 * Packages can be nested — [members] may contain other [UmlPackage] instances.
 */
@Serializable
public data class UmlPackage(
    override val id: String,
    override val name: String,
    override val visibility: Visibility = Visibility.PUBLIC,
    val members: List<UmlNamedElement> = emptyList(),
    override val stereotypes: List<String> = emptyList(),
    override val metadata: Map<String, KumlMetaValue> = emptyMap(),
    override val appliedStereotypes: List<AppliedStereotype> = emptyList(),
) : UmlNamedElement,
    Stereotypable
