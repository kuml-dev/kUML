package dev.kuml.c4.dsl

import dev.kuml.c4.model.C4DeploymentNode
import dev.kuml.c4.model.C4Element
import dev.kuml.c4.model.C4Model
import dev.kuml.c4.model.DeploymentDiagram
import dev.kuml.c4.model.ElementId
import dev.kuml.core.dsl.KumlDsl
import dev.kuml.core.model.note.NoteKind
import dev.kuml.core.model.note.NotePin
import dev.kuml.core.model.note.NotePlacement

/**
 * Scope for building a Deployment Diagram.
 *
 * Deployment Diagrams show how the software system is deployed across
 * infrastructure nodes and which containers run on which nodes.
 * Automatically includes all top-level deployment nodes and their children,
 * along with any deployed container instances.
 */
@KumlDsl
public interface DeploymentDiagramBuilder {
    /** Layout steering hints (`layout { direction = Right }`); several blocks merge. */
    public fun layout(block: C4LayoutBuilder.() -> Unit)

    public var description: String?

    public fun include(vararg nodes: C4DeploymentNode)

    public fun exclude(vararg nodes: C4DeploymentNode)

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
 * Implementation of DeploymentDiagramBuilder.
 *
 * Builds deployment diagrams by collecting deployment nodes and all their descendants,
 * along with container instances deployed on those nodes.
 */
@KumlDsl
public class DeploymentDiagramBuilderImpl(
    private val parentModel: C4Model,
    private val noteRegistry: C4NoteRegistry = C4NoteRegistry(),
) : DeploymentDiagramBuilder {
    override var description: String? = null

    private val includedNodes = mutableSetOf<ElementId>()
    private val excludedNodes = mutableSetOf<ElementId>()
    private val annotations = mutableListOf<String>()

    override fun include(vararg nodes: C4DeploymentNode) {
        nodes.forEach { includedNodes.add(it.id) }
    }

    override fun exclude(vararg nodes: C4DeploymentNode) {
        nodes.forEach { excludedNodes.add(it.id) }
    }

    override fun title(text: String) {
        annotations.add("TITLE: $text")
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
        annotations.add("NOTE: $text")
        diagramNoteIds += noteRegistry.add(text = text, anchors = anchors.toList(), id = id, kind = kind, placement = placement, pin = pin)
    }

    /**
     * Builds the DeploymentDiagram from the current state.
     *
     * @return The constructed diagram with filtered elements and relationships
     */
    public fun build(): DeploymentDiagram {
        // Get all deployment nodes from the model
        val allDeploymentNodes =
            parentModel.elements
                .filterIsInstance<C4DeploymentNode>()

        // Determine which root nodes to include
        val rootNodesToInclude =
            if (includedNodes.isNotEmpty()) {
                allDeploymentNodes
                    .filter { node -> node.id in includedNodes }
            } else {
                // If no nodes explicitly included, include all root nodes (nodes with no parent)
                allDeploymentNodes
                    .filter { node ->
                        !allDeploymentNodes.any { parent ->
                            node.id in parent.children
                        }
                    }
            }

        // Recursively collect all node IDs (root + descendants)
        val allCollectedNodeIds =
            rootNodesToInclude
                .flatMap { node -> collectNodeAndChildren(node = node, allNodes = allDeploymentNodes) }
                .filter { nodeId -> nodeId !in excludedNodes }
                .distinct()

        // Collect all container instances on these nodes
        val containerInstanceIds =
            allDeploymentNodes
                .filter { node -> node.id in allCollectedNodeIds }
                .flatMap { node -> node.containerInstances }
                .distinct()

        val allElements = (allCollectedNodeIds + containerInstanceIds).distinct()

        // Filter relationships
        val filteredRelationships =
            parentModel.relationships
                .filter { rel -> rel.source in allElements && rel.target in allElements }
                .map { it.id }

        return DeploymentDiagram(
            id = C4Ids.generateId(),
            name = "",
            description = description,
            elements = allElements,
            relationships = filteredRelationships,
            noteIds = diagramNoteIds.toList(),
            layout = layoutCollector.result(),
        )
    }

    private fun collectNodeAndChildren(
        node: C4DeploymentNode,
        allNodes: List<C4DeploymentNode>,
    ): List<ElementId> {
        val ids = mutableListOf(node.id)
        for (childId in node.children) {
            val childNode = allNodes.find { it.id == childId }
            if (childNode != null) {
                ids.addAll(collectNodeAndChildren(node = childNode, allNodes = allNodes))
            }
        }
        return ids
    }
}
