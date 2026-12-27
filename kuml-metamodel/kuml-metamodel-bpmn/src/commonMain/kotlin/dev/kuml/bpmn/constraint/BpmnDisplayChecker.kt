package dev.kuml.bpmn.constraint

import dev.kuml.bpmn.model.BpmnDiagram
import dev.kuml.bpmn.model.BpmnFlowNode
import dev.kuml.bpmn.model.BpmnLane
import dev.kuml.bpmn.model.BpmnModel
import dev.kuml.bpmn.model.BpmnProcess
import dev.kuml.bpmn.model.BpmnSubProcess
import dev.kuml.bpmn.model.CollaborationDiagram
import dev.kuml.bpmn.model.DataAssociation
import dev.kuml.bpmn.model.DataScope
import dev.kuml.bpmn.model.ProcessDiagram
import dev.kuml.bpmn.model.dataElements

/** Something of the model that a diagram cannot show. Ids are cleaned, so they are safe to print. */
public data class BpmnDisplayWarning(
    val elementId: String,
    val message: String,
)

/** Longest id that is repeated in a warning; the ids come from the model. */
private const val MAX_ID_LENGTH = 80

/** Default number of warning lines of [displayWarningLines]. */
private const val DEFAULT_WARNING_LIMIT = 20

/**
 * Message flows, lane references and data associations that [diagram] cannot show. Choreography and conversation
 * diagrams give an empty list. In a process diagram only the data associations that [dataElements] does not draw are
 * reported, with the reason; those inside sub-processes are never drawn and always listed as such. What a process
 * diagram hides on purpose through `elementIds` is not reported; unknown ids always are. Collaboration diagrams draw
 * no data associations.
 */
public fun BpmnModel.displayWarnings(diagram: BpmnDiagram): List<BpmnDisplayWarning> =
    when (diagram) {
        is ProcessDiagram -> processWarnings(model = this, diagram = diagram)
        is CollaborationDiagram -> collaborationWarnings(model = this, diagram = diagram)
        else -> emptyList()
    }

/** The warnings of [displayWarnings] as at most [limit] lines `<id>: <message>`, plus one line for the rest. */
public fun BpmnModel.displayWarningLines(
    diagram: BpmnDiagram,
    limit: Int = DEFAULT_WARNING_LIMIT,
): List<String> {
    val warnings = displayWarnings(diagram)
    val lines = warnings.take(limit).map { "${it.elementId}: ${it.message}" }
    val rest = warnings.size - lines.size
    return if (rest > 0) lines + "$rest more elements are not drawn." else lines
}

/** Ids of the model, built once: looking every reference up in the model would be quadratic. */
private class KnownIds(
    model: BpmnModel,
) {
    /** Process of every flow node, data object and flow, at any depth. */
    val processOf = HashMap<String, String>()

    /** Ids that lie inside a sub-process. */
    val nested = HashSet<String>()

    /** Every id an end of a flow or association may name. */
    val all = HashSet<String>()

    val flowNodes = HashSet<String>()
    val dataObjects = HashSet<String>()

    /** Data objects that belong to a sub-process. */
    val innerDataObjects = HashSet<String>()

    /** Flow nodes at depth 2 or deeper. */
    val deepNodes = HashSet<String>()

    /** Direct child of a top-level sub-process to that sub-process. */
    val topSubProcessOf = HashMap<String, String>()

    /** Data inputs and outputs of the processes. */
    val dataIo = HashSet<String>()

    /** Text annotations of processes and collaborations. */
    val annotations = HashSet<String>()

    init {
        model.dataStores.forEach { all.add(it.id) }
        for (process in model.processes) {
            process.textAnnotations.forEach {
                all.add(it.id)
                annotations.add(it.id)
            }
            index(process)
        }
        for (collaboration in model.collaborations) {
            collaboration.textAnnotations.forEach {
                all.add(it.id)
                annotations.add(it.id)
            }
            collaboration.messageFlows.forEach { all.add(it.id) }
            val lanes = ArrayDeque<BpmnLane>()
            for (participant in collaboration.participants) {
                all.add(participant.id)
                lanes.addAll(participant.lanes)
            }
            while (lanes.isNotEmpty()) {
                val lane = lanes.removeLast()
                all.add(lane.id)
                lanes.addAll(lane.childLanes)
            }
        }
    }

    private fun index(process: BpmnProcess) {
        fun own(
            id: String,
            inside: Boolean,
        ) {
            all.add(id)
            processOf.getOrPut(id) { process.id }
            if (inside) nested.add(id)
        }
        process.sequenceFlows.forEach { own(id = it.id, inside = false) }
        process.dataObjects.forEach {
            own(id = it.id, inside = false)
            dataObjects.add(it.id)
        }
        val io = process.ioSpecification
        (io?.dataInputs?.map { it.id }.orEmpty() + io?.dataOutputs?.map { it.id }.orEmpty()).forEach {
            own(id = it, inside = false)
            dataIo.add(it)
        }
        val queue = ArrayDeque<Triple<BpmnFlowNode, Int, String?>>()
        process.flowNodes.forEach { queue.add(Triple(it, 0, null)) }
        while (queue.isNotEmpty()) {
            val (node, depth, topSubProcess) = queue.removeFirst()
            own(id = node.id, inside = depth > 0)
            flowNodes.add(node.id)
            if (depth >= 2) deepNodes.add(node.id)
            if (depth == 1 && topSubProcess != null) topSubProcessOf[node.id] = topSubProcess
            if (node is BpmnSubProcess) {
                node.innerDataObjects.forEach {
                    own(id = it.id, inside = true)
                    dataObjects.add(it.id)
                    innerDataObjects.add(it.id)
                }
                node.innerSequenceFlows.forEach { own(id = it.id, inside = true) }
                val top = if (depth == 0) node.id else topSubProcess
                node.flowElementNodes.forEach { queue.add(Triple(it, depth + 1, top)) }
            }
        }
    }
}

private fun processWarnings(
    model: BpmnModel,
    diagram: ProcessDiagram,
): List<BpmnDisplayWarning> {
    val process = model.processes.firstOrNull { it.id == diagram.processId } ?: return emptyList()
    val known = KnownIds(model)
    val listed = diagram.elementIds.toHashSet()
    val drawn = model.dataElements(diagram).associations.toHashSet()
    val scope = DataScope(model = model, process = process, diagram = diagram)
    val expandedShown =
        process.flowNodes
            .filter { it is BpmnSubProcess && it.expanded && it.id in scope.shownNodes }
            .mapTo(HashSet()) { it.id }

    fun reported(a: DataAssociation): Boolean = listed.isEmpty() || a.id in listed || a.sourceRef !in known.all || a.targetRef !in known.all

    /** Why [id] cannot be an end, or null when it can. */
    fun endReason(
        role: String,
        id: String,
    ): String? {
        if (scope.isEnd(id)) return null
        val subject = "$role '${clean(id)}'"
        val owner = known.processOf[id]
        val parent = known.topSubProcessOf[id]
        return when {
            id !in known.all -> "$subject does not exist in the model"
            id in known.dataIo -> "$subject is a data input or output, which diagrams do not draw yet"
            id in known.annotations -> "$subject is a text annotation, which a data association cannot connect"
            id !in known.flowNodes && id !in known.dataObjects -> "$subject cannot be the end of a data association"
            owner != null && owner != process.id -> "$subject belongs to process '${clean(owner)}'"
            id in known.innerDataObjects || id in known.deepNodes ->
                "$subject is inside a sub-process and diagrams do not draw it yet"
            parent != null && parent !in expandedShown ->
                "$subject is inside a sub-process, which this diagram does not show expanded"
            else -> "$subject is not shown in this diagram"
        }
    }

    fun pairReason(a: DataAssociation): String? {
        val from = scope.alias[a.sourceRef] ?: a.sourceRef
        val to = scope.alias[a.targetRef] ?: a.targetRef
        return when {
            a.sourceRef == a.targetRef -> "both ends are the same element"
            from == to -> "both ends fall on the same activity"
            scope.isSubProcessWithOwnChild(a = from, b = to) -> "it connects a sub-process with one of its own elements"
            else -> null
        }
    }

    val (topLevel, inner) = dataAssociationsOf(process)
    val out = mutableListOf<BpmnDisplayWarning>()
    for (a in topLevel) {
        if (a in drawn || !reported(a)) continue
        val reasons =
            listOfNotNull(endReason(role = "source", id = a.sourceRef), endReason(role = "target", id = a.targetRef))
                .ifEmpty { listOfNotNull(pairReason(a)) }
                .ifEmpty { listOf("it is not listed in this diagram") }
        out += dataAssociationWarning(association = a, reason = reasons.joinToString("; ") + ".")
    }
    for (a in inner) {
        if (!reported(a)) continue
        val unknown =
            listOf("source" to a.sourceRef, "target" to a.targetRef)
                .filter { it.second !in known.all }
                .map { (role, id) -> "$role '${clean(id)}' does not exist in the model" }
        val reasons = listOf("it is declared inside a sub-process, which diagrams do not support yet") + unknown
        out += dataAssociationWarning(association = a, reason = reasons.joinToString("; ") + ".")
    }
    return out
}

private fun collaborationWarnings(
    model: BpmnModel,
    diagram: CollaborationDiagram,
): List<BpmnDisplayWarning> {
    val collaboration = model.collaborations.firstOrNull { it.id == diagram.collaborationId } ?: return emptyList()
    val known = KnownIds(model)
    val processById = model.processes.associateBy { it.id }
    val pooled = collaboration.participants.mapNotNull { p -> p.processRef?.let { processById[it] } }
    val pooledIds = pooled.mapTo(HashSet()) { it.id }
    val drawn = HashSet<String>()
    collaboration.participants.forEach { drawn.add(it.id) }
    pooled.forEach { p -> p.flowNodes.forEach { drawn.add(it.id) } }

    /** Why [id] is not drawn; [subject] names it in the sentence. */
    fun reason(
        subject: String,
        id: String,
    ): String {
        val process = known.processOf[id]
        return when {
            id !in known.all -> "$subject does not exist in the model"
            process != null && process !in pooledIds ->
                "$subject belongs to process '${clean(process)}', which has no pool in this diagram"
            id in known.nested -> "$subject is inside a sub-process, which this diagram does not show"
            else -> "$subject is not shown in this diagram"
        }
    }

    val out = mutableListOf<BpmnDisplayWarning>()
    for (flow in collaboration.messageFlows) {
        val reasons =
            listOf("source" to flow.sourceRef, "target" to flow.targetRef)
                .filter { it.second !in drawn }
                .map { (role, id) -> reason(subject = "$role '${clean(id)}'", id = id) }
        if (reasons.isNotEmpty()) {
            out +=
                BpmnDisplayWarning(
                    elementId = clean(flow.id),
                    message = "Message flow is not drawn: ${reasons.joinToString("; ")}.",
                )
        }
    }
    for (participant in collaboration.participants) {
        val own = participant.processRef?.let { processById[it] }
        val ownNodes = own?.flowNodes?.mapTo(HashSet()) { it.id }.orEmpty()
        val queue = ArrayDeque(participant.lanes)
        while (queue.isNotEmpty()) {
            val lane = queue.removeFirst()
            queue.addAll(lane.childLanes)
            for (ref in lane.flowNodeRefs) {
                if (ref in ownNodes) continue
                val process = known.processOf[ref]
                val why =
                    if (process != null && process != own?.id && process in pooledIds) {
                        "it belongs to another pool"
                    } else {
                        reason(subject = "it", id = ref)
                    }
                out += BpmnDisplayWarning(elementId = clean(lane.id), message = "Lane ignores node '${clean(ref)}': $why.")
            }
        }
    }
    for (process in pooled.distinctBy { it.id }) {
        val (topLevel, inner) = dataAssociationsOf(process)
        for (association in topLevel + inner) {
            val unknown =
                listOf(association.sourceRef, association.targetRef)
                    .distinct()
                    .filter { it !in known.all }
                    .joinToString(separator = "") { " '${clean(it)}' does not exist in the model." }
            out +=
                dataAssociationWarning(
                    association = association,
                    reason = "data associations are not supported in collaboration diagrams yet.$unknown",
                )
        }
    }
    return out
}

/** Data associations of [process] itself and those of all its sub-processes, at every depth. */
private fun dataAssociationsOf(process: BpmnProcess): Pair<List<DataAssociation>, List<DataAssociation>> {
    val inner = mutableListOf<DataAssociation>()
    val queue = ArrayDeque<BpmnFlowNode>(process.flowNodes)
    while (queue.isNotEmpty()) {
        val node = queue.removeFirst()
        if (node is BpmnSubProcess) {
            inner.addAll(node.innerDataAssociations)
            queue.addAll(node.flowElementNodes)
        }
    }
    return process.dataAssociations to inner
}

private fun dataAssociationWarning(
    association: DataAssociation,
    reason: String,
): BpmnDisplayWarning =
    BpmnDisplayWarning(
        elementId = clean(association.id),
        message =
            "Data association '${clean(association.sourceRef)}' -> '${clean(association.targetRef)}' is not drawn: $reason",
    )

/**
 * Removes control and format characters and line breaks (log and terminal injection) and cuts to [MAX_ID_LENGTH].
 * U+DB40 starts the invisible tag characters outside the basic plane.
 */
private fun clean(text: String): String {
    val out = StringBuilder()
    var i = 0
    while (i < text.length && out.length < MAX_ID_LENGTH) {
        val c = text[i]
        if (c == TAG_HIGH_SURROGATE) {
            i += 2
            continue
        }
        val hidden =
            when (c.category) {
                CharCategory.CONTROL,
                CharCategory.FORMAT,
                CharCategory.LINE_SEPARATOR,
                CharCategory.PARAGRAPH_SEPARATOR,
                -> true
                else -> false
            }
        if (!hidden) out.append(c)
        i++
    }
    if (out.isNotEmpty() && out.last().isHighSurrogate()) out.setLength(out.length - 1)
    return out.toString()
}

private const val TAG_HIGH_SURROGATE: Char = '\uDB40'
