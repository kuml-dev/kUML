package dev.kuml.bpmn.constraint

import dev.kuml.bpmn.model.BpmnDiagram
import dev.kuml.bpmn.model.BpmnFlowNode
import dev.kuml.bpmn.model.BpmnLane
import dev.kuml.bpmn.model.BpmnModel
import dev.kuml.bpmn.model.BpmnProcess
import dev.kuml.bpmn.model.BpmnSubProcess
import dev.kuml.bpmn.model.CollaborationDiagram
import dev.kuml.bpmn.model.DataAssociation
import dev.kuml.bpmn.model.ProcessDiagram

/** Something of the model that a diagram cannot show. Ids are cleaned, so they are safe to print. */
data class BpmnDisplayWarning(
    val elementId: String,
    val message: String,
)

/** Longest id that is repeated in a warning; the ids come from the model. */
private const val MAX_ID_LENGTH = 80

/** Default number of warning lines of [displayWarningLines]. */
private const val DEFAULT_WARNING_LIMIT = 20

/**
 * Message flows, lane references and data associations that [diagram] cannot show. Choreography and conversation
 * diagrams give an empty list. What a process diagram hides on purpose through `elementIds` is not reported; unknown
 * ids always are.
 */
fun BpmnModel.displayWarnings(diagram: BpmnDiagram): List<BpmnDisplayWarning> =
    when (diagram) {
        is ProcessDiagram -> processWarnings(model = this, diagram = diagram)
        is CollaborationDiagram -> collaborationWarnings(model = this, diagram = diagram)
        else -> emptyList()
    }

/** The warnings of [displayWarnings] as at most [limit] lines `<id>: <message>`, plus one line for the rest. */
fun BpmnModel.displayWarningLines(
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

    init {
        model.dataStores.forEach { all.add(it.id) }
        for (process in model.processes) {
            process.textAnnotations.forEach { all.add(it.id) }
            index(process)
        }
        for (collaboration in model.collaborations) {
            collaboration.textAnnotations.forEach { all.add(it.id) }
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
        process.dataObjects.forEach { own(id = it.id, inside = false) }
        process.ioSpecification?.dataInputs?.forEach { own(id = it.id, inside = false) }
        process.ioSpecification?.dataOutputs?.forEach { own(id = it.id, inside = false) }
        val queue = ArrayDeque<Pair<BpmnFlowNode, Boolean>>()
        process.flowNodes.forEach { queue.add(it to false) }
        while (queue.isNotEmpty()) {
            val (node, inside) = queue.removeFirst()
            own(id = node.id, inside = inside)
            if (node is BpmnSubProcess) {
                node.innerDataObjects.forEach { own(id = it.id, inside = true) }
                node.innerSequenceFlows.forEach { own(id = it.id, inside = true) }
                node.flowElementNodes.forEach { queue.add(it to true) }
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
    return dataAssociationsOf(process)
        .filter { a -> listed.isEmpty() || a.id in listed || a.sourceRef !in known.all || a.targetRef !in known.all }
        .map { dataAssociationWarning(association = it, known = known) }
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
        dataAssociationsOf(process).forEach { out += dataAssociationWarning(association = it, known = known) }
    }
    return out
}

/** Data associations of [process] and of its expanded sub-processes. */
private fun dataAssociationsOf(process: BpmnProcess): List<DataAssociation> {
    val out = process.dataAssociations.toMutableList()
    val queue = ArrayDeque<BpmnFlowNode>(process.flowNodes)
    while (queue.isNotEmpty()) {
        val node = queue.removeFirst()
        if (node is BpmnSubProcess && node.expanded) {
            out.addAll(node.innerDataAssociations)
            queue.addAll(node.flowElementNodes)
        }
    }
    return out
}

private fun dataAssociationWarning(
    association: DataAssociation,
    known: KnownIds,
): BpmnDisplayWarning {
    val unknown =
        listOf(association.sourceRef, association.targetRef)
            .distinct()
            .filter { it !in known.all }
            .joinToString(separator = "") { " '${clean(it)}' does not exist in the model." }
    return BpmnDisplayWarning(
        elementId = clean(association.id),
        message =
            "Data association '${clean(association.sourceRef)}' -> '${clean(association.targetRef)}' is not drawn: " +
                "data associations are not supported in diagrams yet.$unknown",
    )
}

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
