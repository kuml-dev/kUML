package dev.kuml.c4.dsl

import dev.kuml.c4.model.C4Component
import dev.kuml.c4.model.C4Container
import dev.kuml.c4.model.C4Element
import dev.kuml.c4.model.C4Model
import dev.kuml.c4.model.C4Person
import dev.kuml.c4.model.C4SoftwareSystem
import dev.kuml.c4.model.ComponentDiagram
import dev.kuml.c4.model.ElementId
import dev.kuml.core.dsl.KumlDsl
import dev.kuml.core.model.note.NoteKind
import dev.kuml.core.model.note.NotePin
import dev.kuml.core.model.note.NotePlacement

/**
 * Scope for building a Component Diagram.
 *
 * Component Diagrams decompose a single container to show its components
 * (classes, services, modules) and their relationships.
 * External containers can optionally be shown.
 */
@KumlDsl
public interface ComponentDiagramBuilder {
    /** Layout steering hints (`layout { direction = Right }`); several blocks merge. */
    public fun layout(block: C4LayoutBuilder.() -> Unit)

    public var container: C4Container?

    public var description: String?

    public var showExternalReferences: Boolean

    public var showRelationships: Boolean

    /**
     * Adds specific elements to the diagram regardless of [showExternalReferences] — for
     * elements the coarse show*-flags/exclude() flags cannot reach on their own (e.g. one external
     * container not connected by any modeled relationship). Accepts [C4Person],
     * [C4SoftwareSystem], [C4Container], [C4Component].
     */
    public fun include(vararg elements: C4Element)

    public fun exclude(vararg components: C4Component)

    public fun title(text: String)

    public fun note(
        text: String,
        vararg anchors: C4Element,
        id: String? = null,
        kind: NoteKind = NoteKind.NOTE,
        placement: NotePlacement? = null,
        pin: NotePin? = null,
    )
}

/**
 * Implementation of ComponentDiagramBuilder.
 *
 * Automatically includes all components of the target container and optionally
 * includes external containers that communicate with these components.
 */
@KumlDsl
public class ComponentDiagramBuilderImpl(
    private val parentModel: C4Model,
    private val noteRegistry: C4NoteRegistry = C4NoteRegistry(),
) : ComponentDiagramBuilder {
    override var container: C4Container? = null
    override var description: String? = null
    override var showExternalReferences: Boolean = true
    override var showRelationships: Boolean = true

    private val excludedComponents = mutableSetOf<ElementId>()
    private val includedElements = mutableSetOf<ElementId>()

    override fun include(vararg elements: C4Element) {
        elements.forEach { elem ->
            validateElementType(elem)
            includedElements.add(elem.id)
        }
    }

    override fun exclude(vararg components: C4Component) {
        components.forEach { excludedComponents.add(it.id) }
    }

    private fun validateElementType(elem: C4Element) {
        if (elem !is C4Person && elem !is C4SoftwareSystem && elem !is C4Container && elem !is C4Component) {
            throw IllegalArgumentException(
                "Component Diagram include() only accepts C4Person, C4SoftwareSystem, C4Container or C4Component, " +
                    "but received: ${elem::class.simpleName}",
            )
        }
    }

    override fun title(text: String) {
        // Future: store title annotation
    }

    private val layoutCollector =
        dev.kuml.core.model.layout
            .LayoutSpecCollector()

    override fun layout(block: C4LayoutBuilder.() -> Unit) {
        layoutCollector.add(C4LayoutBuilder().apply(block).build())
    }

    private val diagramNoteIds = mutableListOf<String>()

    override fun note(
        text: String,
        vararg anchors: C4Element,
        id: String?,
        kind: NoteKind,
        placement: NotePlacement?,
        pin: NotePin?,
    ) {
        diagramNoteIds += noteRegistry.add(text = text, anchors = anchors.toList(), id = id, kind = kind, placement = placement, pin = pin)
    }

    /**
     * Builds the ComponentDiagram from the current state.
     *
     * @return The constructed diagram with filtered elements and relationships
     * @throws IllegalArgumentException if container is not set
     */
    public fun build(): ComponentDiagram {
        val targetContainer =
            container
                ?: throw IllegalArgumentException("Component diagram requires a container to be set")

        // 1. Sammle alle Komponenten dieses Containers
        val containerComponents =
            parentModel.elements
                .filterIsInstance<C4Component>()
                .filter { component ->
                    val isInContainer = component.container == targetContainer.id
                    val notExcluded = component.id !in excludedComponents
                    isInContainer && notExcluded
                }.map { it.id }

        // 2. Sammle externe Container (falls showExternalReferences = true)
        val externalContainers = findExternalContainers(containerId = targetContainer.id, containerComponents = containerComponents)

        // 3. Kombiniere alle Elemente (Container + seine Komponenten + externe Container)
        val allElements =
            listOf(targetContainer.id)
                .plus(containerComponents)
                .plus(externalContainers)
                .plus(includedElements)
                .distinct()

        // 4. Filtere Relationships
        val filteredRelationships =
            if (showRelationships) {
                parentModel.relationships
                    .filter { rel ->
                        val fromIncluded = rel.source in allElements
                        val toIncluded = rel.target in allElements
                        fromIncluded && toIncluded
                    }.map { it.id }
            } else {
                emptyList()
            }

        return ComponentDiagram(
            id = C4Ids.generateId(),
            name = "",
            // Set by caller via copy()
            description = description,
            container = targetContainer.id,
            elements = allElements,
            relationships = filteredRelationships,
            noteIds = diagramNoteIds.toList(),
            layout = layoutCollector.result(),
        )
    }

    private fun findExternalContainers(
        containerId: ElementId,
        containerComponents: List<ElementId>,
    ): List<ElementId> {
        if (!showExternalReferences) {
            return emptyList()
        }

        val relatedIds = mutableSetOf<ElementId>()

        for (rel in parentModel.relationships) {
            // From this container or its components to other containers
            val fromThisContainer =
                (rel.source == containerId) || (rel.source in containerComponents)
            val targetIsContainer =
                parentModel.elements
                    .filterIsInstance<C4Container>()
                    .any { it.id == rel.target }
            val toOtherContainer = targetIsContainer && (rel.target != containerId)

            if (fromThisContainer && toOtherContainer) {
                relatedIds.add(rel.target)
            }

            // From other containers to this container or its components
            val sourceIsContainer =
                parentModel.elements
                    .filterIsInstance<C4Container>()
                    .any { it.id == rel.source }
            val fromOtherContainer = sourceIsContainer && (rel.source != containerId)
            val toThisContainer = (rel.target == containerId) || (rel.target in containerComponents)

            if (fromOtherContainer && toThisContainer) {
                relatedIds.add(rel.source)
            }
        }

        return relatedIds.toList()
    }
}
