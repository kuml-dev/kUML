package dev.kuml.bpmn.model

/**
 * The data elements a process diagram draws.
 *
 * @property associations The data associations that are drawn, in model order.
 * @property stores The data stores that are drawn, in model order and without duplicates.
 */
public data class ProcessDataElements(
    val associations: List<DataAssociation>,
    val stores: List<BpmnDataStore>,
)

/**
 * The single place that decides which data associations and data stores a process diagram draws; the layout bridge,
 * the renderable elements and the warnings all follow it.
 *
 * An association of the process is drawn when it is listed (or nothing is listed), both ends are shown (a flow node of
 * the diagram, a data object of the process or any data store) and the ends are different elements that stay different
 * after a boundary event is replaced by its host, without connecting a sub-process with one of its own elements. A data
 * store is drawn when it is listed or is the end of a drawn association. An unknown process gives nothing.
 */
public fun BpmnModel.dataElements(diagram: ProcessDiagram): ProcessDataElements {
    val process =
        processes.firstOrNull { it.id == diagram.processId }
            ?: return ProcessDataElements(associations = emptyList(), stores = emptyList())
    val scope = DataScope(model = this, process = process, diagram = diagram)
    val listed = diagram.elementIds.toHashSet()
    val associations = process.dataAssociations.filter { (listed.isEmpty() || it.id in listed) && scope.canConnect(it) }
    val ends = HashSet<String>()
    associations.forEach {
        ends.add(it.sourceRef)
        ends.add(it.targetRef)
    }
    val seen = HashSet<String>()
    val stores = dataStores.filter { (it.id in listed || it.id in ends) && seen.add(it.id) }
    return ProcessDataElements(associations = associations, stores = stores)
}

/** Which elements of [process] the [diagram] offers as ends of data associations. */
internal class DataScope(
    model: BpmnModel,
    process: BpmnProcess,
    diagram: ProcessDiagram,
) {
    /** Top-level flow nodes of the diagram and the shown direct children of its expanded sub-processes. */
    val shownNodes: Set<String>

    /** Data objects of the process that the diagram shows. */
    val shownDataObjects: Set<String>

    /** Shown boundary event to its shown host activity (same rule as the layout bridge). */
    val alias: Map<String, String>

    private val storeIds: Set<String> = model.dataStores.mapTo(HashSet()) { it.id }
    private val parentOfChild = HashMap<String, String>()

    init {
        val listed = diagram.elementIds.toHashSet()

        fun shown(id: String) = listed.isEmpty() || id in listed

        val nodes = mutableListOf<BpmnFlowNode>()
        for (node in process.flowNodes) {
            if (!shown(node.id)) continue
            nodes.add(node)
            if (node is BpmnSubProcess && node.expanded) {
                for (child in node.flowElementNodes) {
                    if (!shown(child.id)) continue
                    nodes.add(child)
                    parentOfChild[child.id] = node.id
                }
            }
        }
        shownNodes = nodes.mapTo(HashSet()) { it.id }
        shownDataObjects = process.dataObjects.filter { shown(it.id) }.mapTo(HashSet()) { it.id }
        val activities = nodes.filterIsInstance<BpmnActivity>().mapTo(HashSet()) { it.id }
        alias =
            buildMap {
                for (event in nodes.filterIsInstance<BpmnEvent>()) {
                    val host = event.attachedToRef ?: continue
                    if (host in activities && event.id !in activities) put(event.id, host)
                }
            }
    }

    fun isEnd(id: String): Boolean = id in shownNodes || id in shownDataObjects || id in storeIds

    /** Whether one of [a] and [b] is a shown sub-process and the other one of its shown children. */
    fun isSubProcessWithOwnChild(
        a: String,
        b: String,
    ): Boolean = parentOfChild[a] == b || parentOfChild[b] == a

    fun canConnect(association: DataAssociation): Boolean {
        val source = association.sourceRef
        val target = association.targetRef
        if (!isEnd(source) || !isEnd(target) || source == target) return false
        val from = alias[source] ?: source
        val to = alias[target] ?: target
        return from != to && !isSubProcessWithOwnChild(a = from, b = to)
    }
}
