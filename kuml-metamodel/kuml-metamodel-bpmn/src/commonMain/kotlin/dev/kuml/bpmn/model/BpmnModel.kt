package dev.kuml.bpmn.model

import dev.kuml.core.model.KumlElement
import dev.kuml.core.model.KumlMetaValue
import kotlinx.serialization.Serializable

/**
 * Top-level BPMN model — contains one or more processes and associated diagrams.
 *
 * In BPMN 2.0, [BpmnDataStore] is a root-level element (RootElement) belonging to the
 * Definitions container, not to a particular process. Accordingly, [dataStores] lives here
 * on [BpmnModel] rather than on [BpmnProcess].
 *
 * @property name Human-readable model name.
 * @property processes All processes defined in this model.
 * @property dataStores All data stores defined at model (root) level.
 * @property collaborations All collaborations (multi-pool containers) defined in this model.
 * @property choreographies All choreographies defined in this model.
 * @property conversations All conversations (simplified interaction views) defined in this model.
 * @property diagrams All diagram views for the model.
 * @property metadata Arbitrary additional metadata.
 */
@Serializable
public data class BpmnModel(
    val name: String,
    val processes: List<BpmnProcess> = emptyList(),
    val dataStores: List<BpmnDataStore> = emptyList(),
    val collaborations: List<BpmnCollaboration> = emptyList(),
    val choreographies: List<BpmnChoreography> = emptyList(),
    val conversations: List<BpmnConversation> = emptyList(),
    val diagrams: List<BpmnDiagram> = emptyList(),
    val metadata: Map<String, KumlMetaValue> = emptyMap(),
) {
    /**
     * Looks up any element by ID across all processes, root-level data stores,
     * collaborations (including their participants, lanes, and message flows),
     * choreographies, and conversations in this model.
     *
     * @param id The element ID to look up.
     * @return The matching [BpmnElement], or `null` if not found.
     */
    public fun elementById(id: String): BpmnElement? =
        dataStores.firstOrNull { it.id == id }
            ?: processes.firstNotNullOfOrNull { it.elementById(id) }
            ?: collaborations.firstOrNull { it.id == id }
            ?: collaborations.firstNotNullOfOrNull { collab -> collab.elementById(id) }
            ?: choreographies.firstOrNull { it.id == id }
            ?: choreographies.firstNotNullOfOrNull { it.elementById(id) }
            ?: conversations.firstOrNull { it.id == id }
            ?: conversations.firstNotNullOfOrNull { it.elementById(id) }

    /**
     * Ids a text annotation may be associated with: flow nodes (including those
     * nested in sub-processes), data objects and data stores. Pools, lanes and
     * sequence flows are not valid anchors.
     */
    public fun allAnchorableIds(): Set<String> =
        buildSet {
            dataStores.forEach { add(it.id) }
            processes.forEach { p ->
                p.dataObjects.forEach { add(it.id) }
                p.flowNodes.forEach { addFlowNode(it) }
            }
        }

    private fun MutableSet<String>.addFlowNode(node: BpmnFlowNode) {
        add(node.id)
        if (node is BpmnSubProcess) {
            node.flowElementNodes.forEach { addFlowNode(it) }
            node.innerDataObjects.forEach { add(it.id) }
        }
    }

    /** Looks up an element within a specific collaboration by ID. */

    private fun BpmnCollaboration.elementById(id: String): BpmnElement? =
        participants.firstOrNull { it.id == id }
            ?: messageFlows.firstOrNull { it.id == id }
            ?: textAnnotations.firstOrNull { it.id == id }
            ?: associations.firstOrNull { it.id == id }
            ?: participants.firstNotNullOfOrNull { participant -> participant.laneById(id) }

    private fun BpmnParticipant.laneById(id: String): BpmnElement? =
        lanes.firstOrNull { it.id == id }
            ?: lanes.firstNotNullOfOrNull { lane -> lane.laneById(id) }

    private fun BpmnLane.laneById(id: String): BpmnElement? =
        childLanes.firstOrNull { it.id == id }
            ?: childLanes.firstNotNullOfOrNull { child -> child.laneById(id) }
}

/** A named diagram view that references elements from one or more processes. */
@Serializable
public sealed interface BpmnDiagram {
    public val name: String
    public val elementIds: List<String>
}

/**
 * A diagram view scoped to a single process.
 *
 * @property name Diagram name / title.
 * @property processId ID of the process this diagram visualises.
 * @property elementIds IDs of the elements rendered in this diagram.
 */
@Serializable
public data class ProcessDiagram(
    override val name: String,
    val processId: String,
    override val elementIds: List<String> = emptyList(),
) : BpmnDiagram

/**
 * The elements of the process of [diagram] that the diagram shows, as a flat list for the renderers and the layout
 * refinement. With a non-empty [ProcessDiagram.elementIds] the boundary events and sequence flows that are not listed
 * are left out (the bridge leaves them out of the layout too, and the refinement would otherwise add them back).
 * Everything else of the process is unfiltered. The data stores and data associations of [dataElements] follow at the
 * end; one whose id is already taken by an element of the process is left out. An unknown process gives an empty list.
 */
public fun BpmnModel.renderableElements(diagram: ProcessDiagram): List<KumlElement> {
    val process = processes.firstOrNull { it.id == diagram.processId } ?: return emptyList()
    val all = process.renderableElements()
    val listed = diagram.elementIds.toHashSet()
    val base =
        if (listed.isEmpty()) {
            all
        } else {
            all.filter { element ->
                val optional = element is SequenceFlow || (element is BpmnEvent && element.attachedToRef != null)
                !optional || element.id in listed
            }
        }
    val data = dataElements(diagram)
    val taken = base.mapTo(HashSet()) { it.id }
    return base + data.stores.filter { taken.add(it.id) } + data.associations.filter { taken.add(it.id) }
}
