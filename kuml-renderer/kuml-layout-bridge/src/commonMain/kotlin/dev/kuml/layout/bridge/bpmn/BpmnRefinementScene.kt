package dev.kuml.layout.bridge.bpmn

import dev.kuml.bpmn.model.BpmnAssociation
import dev.kuml.bpmn.model.BpmnEvent
import dev.kuml.bpmn.model.BpmnFlowNode
import dev.kuml.bpmn.model.BpmnGateway
import dev.kuml.bpmn.model.BpmnLane
import dev.kuml.bpmn.model.BpmnModel
import dev.kuml.bpmn.model.BpmnSubProcess
import dev.kuml.bpmn.model.BpmnTextAnnotation
import dev.kuml.bpmn.model.CollaborationDiagram
import dev.kuml.bpmn.model.MessageFlow
import dev.kuml.bpmn.model.SequenceFlow
import dev.kuml.core.model.KumlElement
import dev.kuml.layout.GroupId
import dev.kuml.layout.LayoutResult
import dev.kuml.layout.NodeId
import dev.kuml.layout.Point
import dev.kuml.layout.Rect
import dev.kuml.layout.bridge.note.contains
import dev.kuml.layout.bridge.note.cx
import dev.kuml.layout.bridge.note.cy

internal enum class ContainerKind { SUBPROCESS, POOL, LANE }

/** A container that has a group in the layout: expanded sub-process, pool or lane. */
internal data class RefineContainer(
    val id: String,
    val parentId: String?,
    val kind: ContainerKind,
    val horizontal: Boolean,
    val transactional: Boolean,
    val title: String?,
    val hasLanes: Boolean,
)

/** An event or gateway: it has a contour and an external label. */
internal data class RefineSymbol(
    val nodeId: String,
    val label: String?,
    val isGateway: Boolean,
    val containerId: String?,
)

internal data class RefineScene(
    val containers: List<RefineContainer>,
    val symbols: List<RefineSymbol>,
    val edgeEnds: Map<String, Pair<String, String>>,
    val noteIds: Set<String>,
    /** Innermost container of every flow node that lies inside one. */
    val memberOf: Map<String, String>,
    /** Ids of the message flows among [edgeEnds]. */
    val messageFlowIds: Set<String> = emptySet(),
) {
    /*
     * Indexes over the containers, built once per scene: the refinement asks for them inside its innermost loops. They
     * are lazy, so a scene above the limits of [fitsFullRefinement] never builds the quadratically sized ones.
     */
    private val containerById: Map<String, RefineContainer> by lazy { containers.associateBy { it.id } }
    private val chains = HashMap<String, Set<String>>()
    private val descendants = HashMap<String, Set<String>>()
    private val subtreeMembers = HashMap<String, Set<String>>()

    /** Direct members of every container. */
    val directMembers: Map<String, List<String>> by lazy {
        memberOf.entries.groupBy(
            keySelector = { it.value },
            valueTransform = { it.key },
        )
    }

    /** Direct child containers of every container. */
    val childrenOf: Map<String?, List<RefineContainer>> by lazy { containers.groupBy { it.parentId } }

    fun container(id: String): RefineContainer? = containerById[id]

    /** [id] and all containers around it, innermost first; a cycle in the input stops the walk. */
    fun chainOf(id: String?): Set<String> {
        if (id == null) return emptySet()
        return chains.getOrPut(id) {
            val out = LinkedHashSet<String>()
            var current: String? = id
            while (current != null && out.add(current)) current = containerById[current]?.parentId
            out
        }
    }

    /** [id] (if it is a container) and all containers inside it. */
    fun descendantsOf(id: String): Set<String> =
        descendants.getOrPut(id) { containers.mapNotNullTo(HashSet()) { c -> c.id.takeIf { id in chainOf(it) } } }

    /** Flow nodes of [id] and of all containers inside it. */
    fun subtreeMembersOf(id: String): Set<String> =
        subtreeMembers.getOrPut(id) { descendantsOf(id).flatMapTo(HashSet()) { directMembers[it].orEmpty() } }

    /** Deepest nesting of containers; parents come before their children in [containers]. */
    fun maxDepth(): Int {
        val depth = HashMap<String, Int>()
        var max = 0
        for (c in containers) {
            val own = (c.parentId?.let { depth[it] } ?: 0) + 1
            depth[c.id] = own
            max = maxOf(max, own)
        }
        return max
    }
}

internal fun processScene(
    elements: List<KumlElement>,
    layout: LayoutResult,
): RefineScene {
    val expanded = elements.filterIsInstance<BpmnSubProcess>().filter { it.expanded && layout.groups.containsKey(GroupId(it.id)) }
    val containers =
        expanded.map {
            RefineContainer(
                id = it.id,
                parentId = null,
                kind = ContainerKind.SUBPROCESS,
                horizontal = true,
                transactional = it.transactional,
                title = it.name,
                hasLanes = false,
            )
        }
    val declared = buildMap { for (sp in expanded) for (child in sp.flowElementNodes) put(child.id, sp.id) }
    val nodes = elements.filterIsInstance<BpmnFlowNode>()
    val memberOf = membersInside(declared = declared, layout = layout)
    return RefineScene(
        containers = containers,
        symbols = symbolsOf(nodes = nodes, memberOf = memberOf, layout = layout),
        edgeEnds = edgeEndsOf(elements),
        noteIds = elements.filterIsInstance<BpmnTextAnnotation>().map { it.id }.toSet(),
        memberOf = memberOf,
    )
}

internal fun collaborationScene(
    model: BpmnModel,
    diagram: CollaborationDiagram,
    layout: LayoutResult,
): RefineScene? {
    val collaboration = model.collaborations.firstOrNull { it.id == diagram.collaborationId } ?: return null
    val processes =
        collaboration.participants.mapNotNull { p -> p.processRef?.let { ref -> model.processes.firstOrNull { it.id == ref } } }
    val containers = mutableListOf<RefineContainer>()
    val declared = LinkedHashMap<String, String>()

    fun lanes(
        list: List<BpmnLane>,
        parentId: String,
        horizontal: Boolean,
    ) {
        for (lane in list) {
            if (!layout.groups.containsKey(GroupId(lane.id))) continue
            containers +=
                RefineContainer(
                    id = lane.id,
                    parentId = parentId,
                    kind = ContainerKind.LANE,
                    horizontal = horizontal,
                    transactional = false,
                    title = lane.name,
                    hasLanes = lane.childLanes.isNotEmpty(),
                )
            // Child lanes come after their parent, so they overwrite the parent's claim.
            for (ref in lane.flowNodeRefs) declared[ref] = lane.id
            lanes(list = lane.childLanes, parentId = lane.id, horizontal = horizontal)
        }
    }

    for (p in collaboration.participants) {
        if (!layout.groups.containsKey(GroupId(p.id))) continue
        containers +=
            RefineContainer(
                id = p.id,
                parentId = null,
                kind = ContainerKind.POOL,
                horizontal = p.horizontal,
                transactional = false,
                title = p.name,
                hasLanes = p.lanes.isNotEmpty(),
            )
        val process = p.processRef?.let { ref -> model.processes.firstOrNull { it.id == ref } } ?: continue
        for (node in process.flowNodes) declared[node.id] = p.id
        lanes(list = p.lanes, parentId = p.id, horizontal = p.horizontal)
    }
    val memberOf = membersInside(declared = declared, layout = layout)
    val elements: List<KumlElement> =
        collaboration.messageFlows + collaboration.associations + processes.flatMap { it.sequenceFlows + it.associations }
    return RefineScene(
        containers = containers,
        symbols = symbolsOf(nodes = processes.flatMap { it.flowNodes }, memberOf = memberOf, layout = layout),
        edgeEnds = edgeEndsOf(elements),
        noteIds = (collaboration.textAnnotations + processes.flatMap { it.textAnnotations }).map { it.id }.toSet(),
        memberOf = memberOf,
        messageFlowIds = collaboration.messageFlows.map { it.id }.toSet(),
    )
}

/** Only containers that really hold the node's centre count; the model alone can be wrong (unknown ids, filtered views). */
private fun membersInside(
    declared: Map<String, String>,
    layout: LayoutResult,
): Map<String, String> =
    declared.filter { (nodeId, containerId) ->
        val node = layout.nodes[NodeId(nodeId)] ?: return@filter false
        val frame: Rect = layout.groups[GroupId(containerId)]?.bounds ?: return@filter false
        frame.contains(Point(x = node.bounds.cx, y = node.bounds.cy))
    }

private fun symbolsOf(
    nodes: List<BpmnFlowNode>,
    memberOf: Map<String, String>,
    layout: LayoutResult,
): List<RefineSymbol> {
    val byId = nodes.associateBy { it.id }
    // Order of the layout nodes: the placement order of the labels must not depend on the model's order.
    return layout.nodes.keys.mapNotNull { id ->
        when (val node = byId[id.value]) {
            is BpmnEvent -> RefineSymbol(nodeId = node.id, label = node.name, isGateway = false, containerId = memberOf[node.id])
            is BpmnGateway -> RefineSymbol(nodeId = node.id, label = node.name, isGateway = true, containerId = memberOf[node.id])
            else -> null
        }
    }
}

private fun edgeEndsOf(elements: List<KumlElement>): Map<String, Pair<String, String>> =
    buildMap {
        for (e in elements) {
            when (e) {
                is SequenceFlow -> put(e.id, e.sourceRef to e.targetRef)
                is MessageFlow -> put(e.id, e.sourceRef to e.targetRef)
                is BpmnAssociation -> put(e.id, e.link.noteId to e.link.targetId)
                else -> Unit
            }
        }
    }
