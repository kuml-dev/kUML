package dev.kuml.uml

import dev.kuml.core.model.KumlMetaValue
import kotlinx.serialization.EncodeDefault
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.Serializable

// ── Component ─────────────────────────────────────────────────────────────────

/**
 * A UML component — a modular, deployable, and replaceable part of a system.
 *
 * Components expose their services through provided interfaces and require
 * services through required interfaces. Both are referenced by [UmlElement.id].
 *
 * @property ports Ports owned by this component.
 * @property providedInterfaceIds [UmlElement.id]s of interfaces this component realises.
 * @property requiredInterfaceIds [UmlElement.id]s of interfaces this component uses.
 * @property nestedComponents Components nested inside this component.
 */
@Serializable
@OptIn(ExperimentalSerializationApi::class)
public data class UmlComponent(
    override val id: String,
    override val name: String,
    override val visibility: Visibility = Visibility.PUBLIC,
    override val isAbstract: Boolean = false,
    val ports: List<UmlPort> = emptyList(),
    val providedInterfaceIds: List<String> = emptyList(),
    val requiredInterfaceIds: List<String> = emptyList(),
    val nestedComponents: List<UmlComponent> = emptyList(),
    val attributes: List<UmlProperty> = emptyList(),
    val operations: List<UmlOperation> = emptyList(),
    override val stereotypes: List<String> = emptyList(),
    override val metadata: Map<String, KumlMetaValue> = emptyMap(),
    override val appliedStereotypes: List<AppliedStereotype> = emptyList(),
    @EncodeDefault(EncodeDefault.Mode.NEVER) override val isFinalSpecialization: Boolean = false,
    @EncodeDefault(EncodeDefault.Mode.NEVER) override val isLeaf: Boolean = false,
    /** Formal template parameters (UML-0040). */
    @EncodeDefault(EncodeDefault.Mode.NEVER) override val templateParameters: List<UmlTemplateParameter> = emptyList(),
    @EncodeDefault(EncodeDefault.Mode.NEVER) override val collaborationUses: List<UmlCollaborationUse> = emptyList(),
    @EncodeDefault(EncodeDefault.Mode.NEVER) override val representationId: String? = null,
) : UmlClassifier,
    UmlTemplateable,
    UmlCollaborationUseOwner,
    Stereotypable

// ── Port ──────────────────────────────────────────────────────────────────────

/**
 * A UML port — an interaction point of a [UmlComponent].
 *
 * @property type Optional type of the port (the interface it exposes or requires).
 * @property isConjugated `true` if the port's provided and required interfaces are swapped
 *   (i.e. the component is a consumer at this port, not a provider).
 */
@Serializable
public data class UmlPort(
    override val id: String,
    override val name: String,
    override val visibility: Visibility = Visibility.PUBLIC,
    val type: UmlTypeRef? = null,
    val isConjugated: Boolean = false,
    override val stereotypes: List<String> = emptyList(),
    override val metadata: Map<String, KumlMetaValue> = emptyMap(),
    override val appliedStereotypes: List<AppliedStereotype> = emptyList(),
) : UmlNamedElement,
    Stereotypable

// ── Connector ─────────────────────────────────────────────────────────────────

/**
 * A UML connector — a link between two ports or parts.
 *
 * @property end1Id [UmlElement.id] of the first connected port or part.
 * @property end2Id [UmlElement.id] of the second connected port or part.
 * @property name Optional connector name or stereotype label.
 */
@Serializable
public data class UmlConnector(
    override val id: String,
    val end1Id: String,
    val end2Id: String,
    val name: String? = null,
    override val metadata: Map<String, KumlMetaValue> = emptyMap(),
    override val appliedStereotypes: List<AppliedStereotype> = emptyList(),
) : UmlRelationship,
    Stereotypable
