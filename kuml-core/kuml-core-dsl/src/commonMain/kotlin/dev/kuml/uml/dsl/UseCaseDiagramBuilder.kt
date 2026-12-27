package dev.kuml.uml.dsl

import dev.kuml.core.dsl.KumlDsl
import dev.kuml.core.dsl.layout.DiagramLayoutScope
import dev.kuml.core.dsl.layout.LayoutMetadataKeys
import dev.kuml.core.model.ActorStyle
import dev.kuml.core.model.DiagramType
import dev.kuml.core.model.KumlDiagram
import dev.kuml.core.model.KumlMetaValue
import dev.kuml.core.model.UseCaseDiagramConfig
import dev.kuml.core.model.layout.LayoutSpecCollector
import dev.kuml.profile.KumlProfile
import dev.kuml.uml.UmlActor
import dev.kuml.uml.UmlAssociation
import dev.kuml.uml.UmlComment
import dev.kuml.uml.UmlCommentLink
import dev.kuml.uml.UmlElement
import dev.kuml.uml.UmlExtend
import dev.kuml.uml.UmlGeneralization
import dev.kuml.uml.UmlInclude
import dev.kuml.uml.UmlNamedElement
import dev.kuml.uml.UmlRelationship
import dev.kuml.uml.UmlUseCase
import dev.kuml.uml.UmlUseCaseSubject

/**
 * Builder for a UML use-case diagram.
 *
 * Accepts only use-case-relevant elements:
 * - Named: [UmlActor], [UmlUseCase], [UmlUseCaseSubject]
 * - Relationships: [UmlAssociation] (actor ↔ use-case),
 *   [UmlInclude], [UmlExtend], [UmlGeneralization] (actor specialisation,
 *   use-case generalisation).
 *
 * Anything else throws [IllegalArgumentException] at insertion time.
 *
 * Do not instantiate directly — use the [useCaseDiagram] entry-point function.
 */
@KumlDsl
public class UseCaseDiagramBuilder(
    private val name: String,
) : UmlModelScope,
    DiagramLayoutScope {
    override val layoutCollector: LayoutSpecCollector = LayoutSpecCollector()
    override val containerId: String? = null
    override val takenIds: MutableSet<String> = mutableSetOf()

    private val appliedProfilesList = mutableListOf<KumlProfile>()
    private val elements = mutableListOf<UmlElement>()

    // ── Display options ───────────────────────────────────────────────────────

    public var showSubjectBox: Boolean = true
    public var actorStyle: ActorStyle = ActorStyle.STICK_FIGURE

    // ── Layout ────────────────────────────────────────────────────────────────

    /**
     * Override der Layout-Engine für dieses Diagramm.
     *
     * Standard: `null` → Pipeline wählt `"kuml.grid"` als Default für
     * Use-Case-Diagramme. Setze `"elk"` oder `"elk.layered"` um zur
     * ELK-Engine zurückzukehren.
     */
    public var layoutEngine: String? = null

    // ── UmlModelScope ─────────────────────────────────────────────────────────

    override fun addNamedElement(element: UmlNamedElement) {
        requireUseCaseDiagramElement(element)
        elements += element
        takenIds += element.id
    }

    override fun addRelationship(relationship: UmlRelationship) {
        requireUseCaseDiagramRelationship(relationship)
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

    // ── Validation ────────────────────────────────────────────────────────────

    /**
     * Rejects element types that do not belong in a use-case diagram.
     *
     * Accepted: [UmlActor], [UmlUseCase], [UmlUseCaseSubject].
     * Rejected: everything else.
     */
    private fun requireUseCaseDiagramElement(element: UmlNamedElement) {
        val ok = element is UmlActor || element is UmlUseCase || element is UmlUseCaseSubject
        require(ok) {
            "[$name] ${element::class.simpleName} is not a valid element for a use-case diagram. " +
                "Allowed: UmlActor, UmlUseCase, UmlUseCaseSubject."
        }
    }

    /**
     * Rejects relationship types that do not belong in a use-case diagram.
     *
     * Accepted: [UmlAssociation], [UmlInclude], [UmlExtend], [UmlGeneralization],
     * [UmlCommentLink].
     * Rejected: everything else.
     */
    private fun requireUseCaseDiagramRelationship(rel: UmlRelationship) {
        val ok =
            rel is UmlAssociation ||
                rel is UmlInclude ||
                rel is UmlExtend ||
                rel is UmlGeneralization ||
                rel is UmlCommentLink
        require(ok) {
            "[$name] ${rel::class.simpleName} is not a valid relationship for a use-case diagram. " +
                "Allowed: UmlAssociation, UmlInclude, UmlExtend, UmlGeneralization, UmlCommentLink."
        }
    }

    // ── Build ─────────────────────────────────────────────────────────────────

    /** Builds the immutable [KumlDiagram] with [UseCaseDiagramConfig] attached. */
    override fun addAppliedProfile(profile: KumlProfile) {
        appliedProfilesList += profile
    }

    override fun appliedProfiles(): List<KumlProfile> = appliedProfilesList.toList()

    public fun build(): KumlDiagram {
        val meta: Map<String, KumlMetaValue> =
            if (layoutEngine != null) {
                mapOf(LayoutMetadataKeys.ENGINE to KumlMetaValue.Text(layoutEngine!!))
            } else {
                emptyMap()
            }
        return KumlDiagram(
            layout = layoutCollector.result(),
            name = name,
            type = DiagramType.USE_CASE,
            elements = elements.toList(),
            metadata = meta,
            config =
                UseCaseDiagramConfig(
                    showSubjectBox = showSubjectBox,
                    actorStyle = actorStyle,
                ),
        )
    }
}
