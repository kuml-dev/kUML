package dev.kuml.io.bpmn

import dev.kuml.bpmn.model.BpmnAssociation
import dev.kuml.bpmn.model.BpmnAssociationDirection
import dev.kuml.bpmn.model.BpmnCallActivity
import dev.kuml.bpmn.model.BpmnCollaboration
import dev.kuml.bpmn.model.BpmnDataObject
import dev.kuml.bpmn.model.BpmnDataStore
import dev.kuml.bpmn.model.BpmnEvent
import dev.kuml.bpmn.model.BpmnFlowNode
import dev.kuml.bpmn.model.BpmnGateway
import dev.kuml.bpmn.model.BpmnInputOutputSpecification
import dev.kuml.bpmn.model.BpmnLane
import dev.kuml.bpmn.model.BpmnModel
import dev.kuml.bpmn.model.BpmnParticipant
import dev.kuml.bpmn.model.BpmnProcess
import dev.kuml.bpmn.model.BpmnSubProcess
import dev.kuml.bpmn.model.BpmnTask
import dev.kuml.bpmn.model.BpmnTextAnnotation
import dev.kuml.bpmn.model.DataAssociation
import dev.kuml.bpmn.model.EventBehaviour
import dev.kuml.bpmn.model.EventDefinition
import dev.kuml.bpmn.model.EventPosition
import dev.kuml.bpmn.model.GatewayDirection
import dev.kuml.bpmn.model.GatewayType
import dev.kuml.bpmn.model.LoopCharacteristics
import dev.kuml.bpmn.model.MessageFlow
import dev.kuml.bpmn.model.MultiInstanceLoop
import dev.kuml.bpmn.model.SequenceFlow
import dev.kuml.bpmn.model.StandardLoop
import dev.kuml.bpmn.model.TaskType
import dev.kuml.core.model.note.NoteKind

/**
 * Serializes a [BpmnModel] to a valid BPMN 2.0 XML string.
 *
 * Uses the OMG BPMN namespace `http://www.omg.org/spec/BPMN/20100524/MODEL`.
 * No external dependencies — pure Kotlin stdlib with [StringBuilder].
 *
 * V3.1.7 — BPMN 2.0 XML Export
 */
public class BpmnXmlExporter {
    /** Exports [model] to a BPMN 2.0 XML string. */
    public fun export(model: BpmnModel): String = exportWithWarnings(model).xml

    /**
     * Like [export], and reports what of [model] is not in the XML. No diagram interchange (BPMNDI) is written,
     * and there is always one warning that says so.
     *
     * Ids are unique in the written document: a pool or lane whose id is already in use is written under a new id
     * (with a warning; message flows and note links of the collaboration follow the pool).
     *
     * @throws IllegalArgumentException if two other elements share an id, or a pool id is also the id of a flow node
     *   or of another pool of the same collaboration, so that references could not be told apart.
     */
    public fun exportWithWarnings(model: BpmnModel): BpmnXmlExportResult {
        val warnings = BpmnXmlWarnings(max = BpmnXmlReadLimits().maxWarnings, verb = "written")
        val xml = ExportSession(model = model, warnings = warnings).write()
        return BpmnXmlExportResult(xml = xml, warnings = warnings.result())
    }
}

/** The state of one export: warnings, ids in use and the lanes of each process. */
private class ExportSession(
    private val model: BpmnModel,
    private val warnings: BpmnXmlWarnings,
) {
    private val ids = HashSet<String>()
    private val lanesByProcess = HashMap<String, List<BpmnLane>>()
    private val flowNodeIds = HashSet<String>()

    /** Per collaboration (by index): old to new id of the pools that are written under a new id. */
    private val renamedPools = HashMap<Int, Map<String, String>>()

    fun write(): String {
        inspect()
        return buildString {
            appendLine("""<?xml version="1.0" encoding="UTF-8"?>""")
            append("""<definitions xmlns="http://www.omg.org/spec/BPMN/20100524/MODEL"""")
            appendLine()
            append("""             xmlns:xsi="http://www.w3.org/2001/XMLSchema-instance"""")
            appendLine()
            append("""             xmlns:bpmndi="http://www.omg.org/spec/BPMN/20100524/DI"""")
            appendLine()
            append("""             xmlns:dc="http://www.omg.org/spec/DD/20100524/DC"""")
            appendLine()
            // Notes N2: the kuml namespace is declared only when a note really has a kind, so other exports stay as they were.
            if (hasKindedNote(model)) {
                append("""             xmlns:kuml="$KUML_NS"""")
                appendLine()
            }
            append("""             targetNamespace="http://kuml.dev/bpmn"""")
            appendLine()
            append("""             name=""")
            append(xmlAttr(model.name))
            appendLine(">")

            // Root-level data stores (BPMN 2.0: DataStore is a RootElement under Definitions)
            model.dataStores.forEach { ds -> appendDataStore(ds = ds, sb = this, indent = "  ") }
            model.processes.forEach { process -> appendProcess(process = process, sb = this) }
            model.collaborations.forEachIndexed { index, collab ->
                appendCollaboration(collab = collab, renamed = renamedPools[index].orEmpty(), sb = this)
            }

            appendLine("</definitions>")
        }
    }

    // ── what is not written ─────────────────────────────────────────────────

    /** Collects ids and lanes and warns about everything of the model that has no place in the XML. */
    private fun inspect() {
        warnings.warn(
            "diagram views are not written (no BPMN diagram interchange); tools that need positions, such as bpmn.io, " +
                "cannot display the file without laying it out",
        )
        repeat(model.choreographies.size) { warnings.leftOut("choreography") }
        repeat(model.conversations.size) { warnings.leftOut("conversation") }
        if (model.metadata.isNotEmpty()) warnings.leftOut("model metadata")
        model.dataStores.forEach { element(id = it.id, metadata = it.metadata.isNotEmpty()) }
        model.processes.forEach { process ->
            element(id = process.id, metadata = process.metadata.isNotEmpty())
            repeat(process.constraints.size) { warnings.leftOut("constraint") }
            inspectNodes(process.flowNodes)
            process.sequenceFlows.forEach { element(id = it.id, metadata = it.metadata.isNotEmpty()) }
            process.dataObjects.forEach { element(id = it.id, metadata = it.metadata.isNotEmpty()) }
            process.dataAssociations.forEach { element(id = it.id, metadata = it.metadata.isNotEmpty()) }
            process.ioSpecification?.dataInputs?.forEach { element(id = it.id, metadata = it.metadata.isNotEmpty()) }
            process.ioSpecification?.dataOutputs?.forEach { element(id = it.id, metadata = it.metadata.isNotEmpty()) }
            process.textAnnotations.forEach { note(it) }
            process.associations.forEach { element(id = it.id, metadata = it.metadata.isNotEmpty()) }
        }
        model.collaborations.forEach { collaboration ->
            element(id = collaboration.id, metadata = collaboration.metadata.isNotEmpty())
            collaboration.messageFlows.forEach { element(id = it.id, metadata = it.metadata.isNotEmpty()) }
            collaboration.textAnnotations.forEach { note(it) }
            collaboration.associations.forEach { element(id = it.id, metadata = it.metadata.isNotEmpty()) }
        }
        // Pools and their lanes come last: they are the ones that can be written under another id.
        model.collaborations.forEachIndexed { index, collaboration -> pools(index = index, collaboration = collaboration) }
        val processIds = model.processes.mapTo(HashSet()) { it.id }
        val seen = HashSet<String>()
        model.collaborations.forEach { collaboration ->
            collaboration.participants.forEach { participant(p = it, processIds = processIds, seen = seen) }
        }
    }

    private fun pools(
        index: Int,
        collaboration: BpmnCollaboration,
    ) {
        val own = HashSet<String>()
        val renamed = HashMap<String, String>()
        collaboration.participants.forEach { p ->
            require(own.add(p.id)) { duplicate(p.id) }
            if (p.id !in ids) {
                element(id = p.id, metadata = p.metadata.isNotEmpty())
                return@forEach
            }
            require(p.id !in flowNodeIds) { duplicate(p.id) }
            val newId = syntheticId("${p.id}_pool")
            renamed[p.id] = newId
            warnRenamed(kind = "pool", old = p.id, new = newId)
            if (p.metadata.isNotEmpty()) warnings.tally("element metadata set(s) not written")
        }
        if (renamed.isNotEmpty()) renamedPools[index] = renamed
    }

    private fun warnRenamed(
        kind: String,
        old: String,
        new: String,
    ) {
        warnings.warn(
            "the $kind id '${warnings.safe(text = old)}' is already in use; the $kind is written with the id " +
                "'${warnings.safe(text = new)}'",
        )
    }

    private fun duplicate(id: String): String =
        "duplicate id '${warnings.safe(text = id)}': XML ids must be unique in a BPMN document; give one of the elements another id"

    private fun participant(
        p: BpmnParticipant,
        processIds: Set<String>,
        seen: MutableSet<String>,
    ) {
        if (!p.horizontal) warnings.tally("vertical pool orientation(s) not written")
        val processRef = p.processRef
        val first = processRef != null && processRef in processIds && seen.add(processRef)
        if (first && p.lanes.isNotEmpty()) {
            lanesByProcess[processRef] = p.lanes.map { lane(it) }
        } else if (p.lanes.isNotEmpty()) {
            warnings.warn(
                "the lanes of pool '${warnings.safe(text = p.id)}' are not written: BPMN keeps lanes on a process, " +
                    "and only the first pool of a process provides them",
            )
        }
    }

    /** [lane] as it is written; nothing refers to a lane, so a lane with a used id simply gets another one. */
    private fun lane(lane: BpmnLane): BpmnLane {
        val id =
            if (lane.id in ids) {
                syntheticId("${lane.id}_lane").also { warnRenamed(kind = "lane", old = lane.id, new = it) }
            } else {
                lane.id
            }
        if (id == lane.id) element(id = id, metadata = false)
        if (lane.metadata.isNotEmpty()) warnings.tally("element metadata set(s) not written")
        return lane.copy(id = id, childLanes = lane.childLanes.map { lane(it) })
    }

    private fun inspectNodes(nodes: List<BpmnFlowNode>) {
        nodes.forEach { node ->
            element(id = node.id, metadata = node.metadata.isNotEmpty())
            flowNodeIds += node.id
            if (node is BpmnSubProcess) {
                if (node.expanded != node.flowElementNodes.isNotEmpty()) {
                    warnings.tally("sub-process expansion state(s) not written")
                }
                inspectNodes(node.flowElementNodes)
                node.innerSequenceFlows.forEach { element(id = it.id, metadata = it.metadata.isNotEmpty()) }
                node.innerDataObjects.forEach { element(id = it.id, metadata = it.metadata.isNotEmpty()) }
                node.innerDataAssociations.forEach { element(id = it.id, metadata = it.metadata.isNotEmpty()) }
            }
        }
    }

    private fun note(annotation: BpmnTextAnnotation) {
        element(id = annotation.id, metadata = annotation.metadata.isNotEmpty())
        if (annotation.note.placement != null || annotation.note.pin != null) {
            warnings.tally("note placement hint(s) not written")
        }
    }

    private fun element(
        id: String,
        metadata: Boolean,
    ) {
        require(ids.add(id)) { duplicate(id) }
        if (!isXmlName(id)) warnings.tally("id(s) that are no valid XML name written as they are")
        if (metadata) warnings.tally("element metadata set(s) not written")
    }

    private fun isXmlName(id: String): Boolean =
        id.isNotEmpty() &&
            (id[0].isLetter() || id[0] == '_') &&
            id.all { it.isLetterOrDigit() || it == '_' || it == '-' || it == '.' || Character.getType(it).toByte() in MARKS }

    /** An id for an element that exists only in the XML; [base] itself unless the model already uses it. */
    private fun syntheticId(base: String): String {
        var candidate = base
        var n = 2
        while (!ids.add(candidate)) candidate = "${base}_${n++}"
        return candidate
    }

    private fun hasKindedNote(model: BpmnModel): Boolean =
        model.processes.any { p -> p.textAnnotations.any { it.note.kind != NoteKind.NOTE } } ||
            model.collaborations.any { c -> c.textAnnotations.any { it.note.kind != NoteKind.NOTE } }

    private fun appendProcess(
        process: BpmnProcess,
        sb: StringBuilder,
    ) {
        sb.append("""  <process id=""")
        sb.append(xmlAttr(process.id))
        process.name?.let {
            sb.append(""" name=""")
            sb.append(xmlAttr(it))
        }
        sb.appendLine(">")

        process.ioSpecification?.let { appendProcessIoSpecification(ownerId = process.id, io = it, sb = sb) }
        // BPMN schema order: ioSpecification, laneSet, flow elements.
        lanesByProcess[process.id]?.let { lanes ->
            sb.appendLine("    <laneSet id=" + xmlAttr(syntheticId("${process.id}_lanes")) + ">")
            lanes.forEach { appendLane(lane = it, sb = sb, indent = "      ") }
            sb.appendLine("    </laneSet>")
        }
        // UML-0088 / UML-0092: associations at a task, call activity or sub-process (at any depth) go into that
        // activity (BPMN standard form).
        val nodes = allNodes(process.flowNodes)
        val activityIds =
            nodes
                .filter { it is BpmnTask || it is BpmnCallActivity || it is BpmnSubProcess }
                .map { it.id }
                .toSet()
        val inputByTask = mutableMapOf<String, MutableList<DataAssociation>>()
        val outputByTask = mutableMapOf<String, MutableList<DataAssociation>>()
        val processLevel = mutableListOf<DataAssociation>()

        fun attach(da: DataAssociation): Boolean {
            when {
                da.targetRef in activityIds -> inputByTask.getOrPut(da.targetRef) { mutableListOf() } += da
                da.sourceRef in activityIds -> outputByTask.getOrPut(da.sourceRef) { mutableListOf() } += da
                else -> return false
            }
            return true
        }
        process.dataAssociations.forEach { da -> if (!attach(da)) processLevel += da }
        // Associations held by a sub-process (XML import): only those with an activity endpoint are written.
        nodes.filterIsInstance<BpmnSubProcess>().forEach { sp ->
            sp.innerDataAssociations.forEach { if (!attach(it)) warnings.tally("inner data association(s) not written") }
        }
        repeat((inputByTask.values + outputByTask.values).sumOf { list -> list.count { it.name != null } }) {
            warnings.tally("data association name(s) not written")
        }
        repeat(processLevel.size) { warnings.tally("data association(s) without an activity written in a non-standard form") }
        val flows = process.sequenceFlows + nodes.filterIsInstance<BpmnSubProcess>().flatMap { it.innerSequenceFlows }
        val taskIo = TaskIo(inputs = inputByTask, outputs = outputByTask, defaults = defaultFlows(nodes = nodes, flows = flows))
        process.flowNodes.forEach { node -> appendFlowNode(node = node, sb = sb, indent = "    ", taskIo = taskIo) }
        process.sequenceFlows.forEach { flow -> appendSequenceFlow(flow = flow, sb = sb, indent = "    ", taskIo = taskIo) }
        process.dataObjects.forEach { obj -> appendDataObject(obj = obj, sb = sb, indent = "    ") }
        processLevel.forEach { da ->
            sb.append("""    <dataAssociation id=""")
            sb.append(xmlAttr(da.id))
            da.name?.let {
                sb.append(""" name=""")
                sb.append(xmlAttr(it))
            }
            sb.append(""" sourceRef=""")
            sb.append(xmlAttr(da.sourceRef))
            sb.append(""" targetRef=""")
            sb.append(xmlAttr(da.targetRef))
            sb.appendLine("/>")
        }
        process.textAnnotations.forEach { appendTextAnnotation(annotation = it, sb = sb) }
        process.associations.forEach { appendAssociation(association = it, sb = sb) }

        sb.appendLine("  </process>")
    }

    /** [nodes] and the content of their sub-processes. */
    private fun allNodes(nodes: List<BpmnFlowNode>): List<BpmnFlowNode> =
        nodes.flatMap { node ->
            if (node is BpmnSubProcess) listOf(node) + allNodes(node.flowElementNodes) else listOf(node)
        }

    private class TaskIo(
        val inputs: Map<String, List<DataAssociation>>,
        val outputs: Map<String, List<DataAssociation>>,
        /** Node id to the id of the flow named by its `default` attribute. */
        val defaults: Map<String, String>,
    )

    /**
     * The `default` attribute per node: an explicit gateway default, else the first default flow leaving an activity
     * or an exclusive, inclusive or complex gateway.
     */
    private fun defaultFlows(
        nodes: List<BpmnFlowNode>,
        flows: List<SequenceFlow>,
    ): Map<String, String> {
        val marked = HashMap<String, String>()
        flows.filter { it.isDefault }.forEach { marked.putIfAbsent(it.sourceRef, it.id) }
        return buildMap {
            nodes.forEach { node ->
                val explicit = (node as? BpmnGateway)?.defaultFlow
                val canCarry =
                    when (node) {
                        is BpmnTask, is BpmnCallActivity, is BpmnSubProcess -> true
                        is BpmnGateway -> node.gatewayType in DEFAULT_GATEWAYS
                        is BpmnEvent -> false
                    }
                val flow = explicit ?: if (canCarry) marked[node.id] else null
                if (flow != null) put(node.id, flow)
            }
        }
    }

    private fun appendLane(
        lane: BpmnLane,
        sb: StringBuilder,
        indent: String,
    ) {
        sb.append("$indent<lane id=" + xmlAttr(lane.id))
        lane.name?.let { sb.append(" name=" + xmlAttr(it)) }
        if (lane.flowNodeRefs.isEmpty() && lane.childLanes.isEmpty()) {
            sb.appendLine("/>")
            return
        }
        sb.appendLine(">")
        lane.flowNodeRefs.forEach { sb.appendLine("$indent  <flowNodeRef>" + xmlText(it) + "</flowNodeRef>") }
        if (lane.childLanes.isNotEmpty()) {
            sb.appendLine("$indent  <childLaneSet id=" + xmlAttr(syntheticId("${lane.id}_children")) + ">")
            lane.childLanes.forEach { appendLane(lane = it, sb = sb, indent = "$indent    ") }
            sb.appendLine("$indent  </childLaneSet>")
        }
        sb.appendLine("$indent</lane>")
    }

    private fun appendProcessIoSpecification(
        ownerId: String,
        io: BpmnInputOutputSpecification,
        sb: StringBuilder,
    ) {
        sb.append("    <ioSpecification id=")
        sb.appendLine(xmlAttr(syntheticId("${ownerId}_io")) + ">")
        io.dataInputs.forEach {
            sb.append("      <dataInput id=")
            sb.append(xmlAttr(it.id))
            it.name?.let { n -> sb.append(" name=" + xmlAttr(n)) }
            if (it.collection) sb.append(" isCollection=\"true\"")
            sb.appendLine("/>")
        }
        io.dataOutputs.forEach {
            sb.append("      <dataOutput id=")
            sb.append(xmlAttr(it.id))
            it.name?.let { n -> sb.append(" name=" + xmlAttr(n)) }
            if (it.collection) sb.append(" isCollection=\"true\"")
            sb.appendLine("/>")
        }
        appendIoSets(inputRefs = io.dataInputs.map { it.id }, outputRefs = io.dataOutputs.map { it.id }, sb = sb, indent = "      ")
        sb.appendLine("    </ioSpecification>")
    }

    private fun appendIoSets(
        inputRefs: List<String>,
        outputRefs: List<String>,
        sb: StringBuilder,
        indent: String,
    ) {
        if (inputRefs.isEmpty()) {
            sb.appendLine("$indent<inputSet/>")
        } else {
            sb.appendLine("$indent<inputSet>")
            inputRefs.forEach { sb.appendLine("$indent  <dataInputRefs>" + xmlText(it) + "</dataInputRefs>") }
            sb.appendLine("$indent</inputSet>")
        }
        if (outputRefs.isEmpty()) {
            sb.appendLine("$indent<outputSet/>")
        } else {
            sb.appendLine("$indent<outputSet>")
            outputRefs.forEach { sb.appendLine("$indent  <dataOutputRefs>" + xmlText(it) + "</dataOutputRefs>") }
            sb.appendLine("$indent</outputSet>")
        }
    }

    /**
     * Writes the children of a task / call activity and the closing tag.
     * Returns `false` (and writes nothing) when the element has neither associations nor a loop marker.
     */
    private fun appendTaskIoChildren(
        tag: String,
        nodeId: String,
        sb: StringBuilder,
        indent: String,
        taskIo: TaskIo,
        loop: LoopCharacteristics?,
    ): Boolean {
        if (nodeId !in taskIo.inputs && nodeId !in taskIo.outputs && loop == null) return false
        sb.appendLine(">")
        appendActivityIo(nodeId = nodeId, sb = sb, indent = indent, taskIo = taskIo)
        appendLoop(loop = loop, sb = sb, indent = "$indent  ")
        sb.appendLine("$indent</$tag>")
        return true
    }

    /**
     * Writes the local ioSpecification and the dataInputAssociation / dataOutputAssociation elements of an activity;
     * nothing when it has no associations. In the BPMN schema they precede the flow elements of a sub-process.
     */
    private fun appendActivityIo(
        nodeId: String,
        sb: StringBuilder,
        indent: String,
        taskIo: TaskIo,
    ) {
        val ins = taskIo.inputs[nodeId].orEmpty()
        val outs = taskIo.outputs[nodeId].orEmpty()
        if (ins.isEmpty() && outs.isEmpty()) return
        val c = "$indent  "
        sb.appendLine("$c<ioSpecification id=" + xmlAttr(syntheticId("${nodeId}_io")) + ">")
        val inputIds = ins.map { syntheticId("${it.id}_in") }
        val outputIds = outs.map { syntheticId("${it.id}_out") }
        inputIds.forEach { sb.appendLine("$c  <dataInput id=" + xmlAttr(it) + "/>") }
        outputIds.forEach { sb.appendLine("$c  <dataOutput id=" + xmlAttr(it) + "/>") }
        appendIoSets(
            inputRefs = inputIds,
            outputRefs = outputIds,
            sb = sb,
            indent = "$c  ",
        )
        sb.appendLine("$c</ioSpecification>")
        ins.forEachIndexed { n, it ->
            sb.appendLine("$c<dataInputAssociation id=" + xmlAttr(it.id) + ">")
            sb.appendLine("$c  <sourceRef>" + xmlText(it.sourceRef) + "</sourceRef>")
            sb.appendLine("$c  <targetRef>" + xmlText(inputIds[n]) + "</targetRef>")
            sb.appendLine("$c</dataInputAssociation>")
        }
        outs.forEachIndexed { n, it ->
            sb.appendLine("$c<dataOutputAssociation id=" + xmlAttr(it.id) + ">")
            sb.appendLine("$c  <sourceRef>" + xmlText(outputIds[n]) + "</sourceRef>")
            sb.appendLine("$c  <targetRef>" + xmlText(it.targetRef) + "</targetRef>")
            sb.appendLine("$c</dataOutputAssociation>")
        }
    }

    private fun appendLoop(
        loop: LoopCharacteristics?,
        sb: StringBuilder,
        indent: String,
    ) {
        val tag: String
        val attribute: String
        val childTag: String
        val child: String?
        when (loop) {
            null -> return
            is StandardLoop -> {
                tag = "standardLoopCharacteristics"
                attribute = if (loop.testBefore) " testBefore=\"true\"" else ""
                childTag = "loopCondition"
                child = loop.loopCondition
            }
            is MultiInstanceLoop -> {
                tag = "multiInstanceLoopCharacteristics"
                attribute = if (loop.sequential) " isSequential=\"true\"" else ""
                childTag = "loopCardinality"
                child = loop.cardinality
            }
        }
        if (child == null) {
            sb.appendLine("$indent<$tag$attribute/>")
        } else {
            sb.appendLine("$indent<$tag$attribute>")
            sb.appendLine("$indent  <$childTag>" + xmlText(child) + "</$childTag>")
            sb.appendLine("$indent</$tag>")
        }
    }

    private fun appendFlowNode(
        node: BpmnFlowNode,
        sb: StringBuilder,
        indent: String,
        taskIo: TaskIo,
    ) {
        when (node) {
            is BpmnEvent -> appendEvent(event = node, sb = sb, indent = indent)
            is BpmnGateway -> appendGateway(gw = node, sb = sb, indent = indent, taskIo = taskIo)
            is BpmnTask -> appendTask(task = node, sb = sb, indent = indent, taskIo = taskIo)
            is BpmnSubProcess -> appendSubProcess(sp = node, sb = sb, indent = indent, taskIo = taskIo)
            is BpmnCallActivity -> appendCallActivity(ca = node, sb = sb, indent = indent, taskIo = taskIo)
        }
    }

    private fun appendEvent(
        event: BpmnEvent,
        sb: StringBuilder,
        indent: String,
    ) {
        val tag =
            when (event.position) {
                EventPosition.START -> if (event.attachedToRef != null) "boundaryEvent" else "startEvent"
                EventPosition.INTERMEDIATE ->
                    when {
                        event.attachedToRef != null -> "boundaryEvent"
                        event.behaviour == EventBehaviour.THROWING -> "intermediateThrowEvent"
                        else -> "intermediateCatchEvent"
                    }
                EventPosition.END -> "endEvent"
            }
        sb.append("$indent<$tag id=")
        sb.append(xmlAttr(event.id))
        event.name?.let {
            sb.append(" name=")
            sb.append(xmlAttr(it))
        }
        val attachedToRef = event.attachedToRef
        if (attachedToRef != null) {
            sb.append(" attachedToRef=")
            sb.append(xmlAttr(attachedToRef))
            sb.append(" cancelActivity=")
            sb.append(xmlAttr(event.interrupting.toString()))
            if (event.position != EventPosition.INTERMEDIATE) warnings.tally("boundary event position(s) not written")
        } else if (!event.interrupting) {
            if (event.position == EventPosition.START) {
                sb.append(""" isInterrupting="false"""")
            } else {
                warnings.tally("non-interrupting marker(s) of events that are no start or boundary event not written")
            }
        }
        if (event.definition == EventDefinition.MULTIPLE || event.definition == EventDefinition.PARALLEL_MULTIPLE) {
            warnings.tally("multiple event definition(s) written in a non-standard form")
        }
        if (event.definition == EventDefinition.NONE) {
            sb.appendLine("/>")
        } else {
            sb.appendLine(">")
            val defTag = eventDefinitionTag(event.definition)
            sb.appendLine("$indent  <$defTag/>")
            sb.appendLine("$indent</$tag>")
        }
    }

    private fun eventDefinitionTag(def: EventDefinition): String =
        when (def) {
            EventDefinition.MESSAGE -> "messageEventDefinition"
            EventDefinition.TIMER -> "timerEventDefinition"
            EventDefinition.ERROR -> "errorEventDefinition"
            EventDefinition.ESCALATION -> "escalationEventDefinition"
            EventDefinition.SIGNAL -> "signalEventDefinition"
            EventDefinition.COMPENSATION -> "compensateEventDefinition"
            EventDefinition.CONDITIONAL -> "conditionalEventDefinition"
            EventDefinition.LINK -> "linkEventDefinition"
            EventDefinition.CANCEL -> "cancelEventDefinition"
            EventDefinition.TERMINATE -> "terminateEventDefinition"
            EventDefinition.MULTIPLE -> "multipleEventDefinition"
            EventDefinition.PARALLEL_MULTIPLE -> "parallelMultipleEventDefinition"
            EventDefinition.NONE -> ""
        }

    private fun appendGateway(
        gw: BpmnGateway,
        sb: StringBuilder,
        indent: String,
        taskIo: TaskIo,
    ) {
        val tag =
            when (gw.gatewayType) {
                GatewayType.EXCLUSIVE -> "exclusiveGateway"
                GatewayType.INCLUSIVE -> "inclusiveGateway"
                GatewayType.PARALLEL -> "parallelGateway"
                GatewayType.EVENT_BASED -> "eventBasedGateway"
                GatewayType.COMPLEX -> "complexGateway"
            }
        sb.append("$indent<$tag id=")
        sb.append(xmlAttr(gw.id))
        gw.name?.let {
            sb.append(" name=")
            sb.append(xmlAttr(it))
        }
        if (gw.direction != GatewayDirection.UNSPECIFIED) {
            val direction =
                gw.direction.name
                    .lowercase()
                    .replaceFirstChar { it.uppercase() }
            sb.append(" gatewayDirection=")
            sb.append(xmlAttr(direction))
        }
        appendDefault(nodeId = gw.id, sb = sb, taskIo = taskIo)
        sb.appendLine("/>")
    }

    private fun appendTask(
        task: BpmnTask,
        sb: StringBuilder,
        indent: String,
        taskIo: TaskIo,
    ) {
        val tag =
            when (task.taskType) {
                TaskType.USER -> "userTask"
                TaskType.SERVICE -> "serviceTask"
                TaskType.SEND -> "sendTask"
                TaskType.RECEIVE -> "receiveTask"
                TaskType.MANUAL -> "manualTask"
                TaskType.SCRIPT -> "scriptTask"
                TaskType.BUSINESS_RULE -> "businessRuleTask"
                TaskType.NONE -> "task"
            }
        sb.append("$indent<$tag id=")
        sb.append(xmlAttr(task.id))
        task.name?.let {
            sb.append(" name=")
            sb.append(xmlAttr(it))
        }
        appendDefault(nodeId = task.id, sb = sb, taskIo = taskIo)
        val written =
            appendTaskIoChildren(
                tag = tag,
                nodeId = task.id,
                sb = sb,
                indent = indent,
                taskIo = taskIo,
                loop = task.loopCharacteristics,
            )
        if (!written) sb.appendLine("/>")
    }

    private fun appendSubProcess(
        sp: BpmnSubProcess,
        sb: StringBuilder,
        indent: String,
        taskIo: TaskIo,
    ) {
        val tag = if (sp.transactional) "transaction" else "subProcess"
        sb.append("$indent<$tag id=")
        sb.append(xmlAttr(sp.id))
        sp.name?.let {
            sb.append(" name=")
            sb.append(xmlAttr(it))
        }
        if (sp.triggeredByEvent) sb.append(""" triggeredByEvent="true"""")
        appendDefault(nodeId = sp.id, sb = sb, taskIo = taskIo)
        sb.appendLine(">")
        val inner = indent + "  "
        appendActivityIo(nodeId = sp.id, sb = sb, indent = indent, taskIo = taskIo)
        appendLoop(loop = sp.loopCharacteristics, sb = sb, indent = inner)
        sp.flowElementNodes.forEach { appendFlowNode(node = it, sb = sb, indent = inner, taskIo = taskIo) }
        sp.innerSequenceFlows.forEach { appendSequenceFlow(flow = it, sb = sb, indent = inner, taskIo = taskIo) }
        sp.innerDataObjects.forEach { appendDataObject(obj = it, sb = sb, indent = inner) }
        sb.appendLine("$indent</$tag>")
    }

    private fun appendCallActivity(
        ca: BpmnCallActivity,
        sb: StringBuilder,
        indent: String,
        taskIo: TaskIo,
    ) {
        sb.append("$indent<callActivity id=")
        sb.append(xmlAttr(ca.id))
        ca.name?.let {
            sb.append(" name=")
            sb.append(xmlAttr(it))
        }
        ca.calledElement?.let {
            sb.append(" calledElement=")
            sb.append(xmlAttr(it))
        }
        appendDefault(nodeId = ca.id, sb = sb, taskIo = taskIo)
        val written =
            appendTaskIoChildren(
                tag = "callActivity",
                nodeId = ca.id,
                sb = sb,
                indent = indent,
                taskIo = taskIo,
                loop = ca.loopCharacteristics,
            )
        if (!written) sb.appendLine("/>")
    }

    private fun appendDefault(
        nodeId: String,
        sb: StringBuilder,
        taskIo: TaskIo,
    ) {
        taskIo.defaults[nodeId]?.let {
            sb.append(" default=")
            sb.append(xmlAttr(it))
        }
    }

    private fun appendSequenceFlow(
        flow: SequenceFlow,
        sb: StringBuilder,
        indent: String,
        taskIo: TaskIo,
    ) {
        sb.append("$indent<sequenceFlow id=")
        sb.append(xmlAttr(flow.id))
        flow.name?.let {
            sb.append(" name=")
            sb.append(xmlAttr(it))
        }
        sb.append(" sourceRef=")
        sb.append(xmlAttr(flow.sourceRef))
        sb.append(" targetRef=")
        sb.append(xmlAttr(flow.targetRef))
        if (flow.immediate) sb.append(""" isImmediate="true"""")
        // The standard form is the `default` attribute of the source; only a source that cannot carry it keeps isDefault.
        if (flow.isDefault && taskIo.defaults[flow.sourceRef] != flow.id) {
            sb.append(""" isDefault="true"""")
            warnings.tally("default flow(s) written with the non-standard attribute isDefault")
        }
        val conditionExpression = flow.conditionExpression
        if (conditionExpression != null) {
            sb.appendLine(">")
            sb.append("$indent  <conditionExpression>")
            sb.append(xmlText(conditionExpression))
            sb.appendLine("</conditionExpression>")
            sb.appendLine("$indent</sequenceFlow>")
        } else {
            sb.appendLine("/>")
        }
    }

    private fun appendDataObject(
        obj: BpmnDataObject,
        sb: StringBuilder,
        indent: String,
    ) {
        sb.append("$indent<dataObject id=")
        sb.append(xmlAttr(obj.id))
        obj.name?.let {
            sb.append(" name=")
            sb.append(xmlAttr(it))
        }
        if (obj.collection) sb.append(""" isCollection="true"""")
        sb.appendLine("/>")
    }

    private fun appendDataStore(
        ds: BpmnDataStore,
        sb: StringBuilder,
        indent: String,
    ) {
        sb.append("$indent<dataStore id=")
        sb.append(xmlAttr(ds.id))
        ds.name?.let {
            sb.append(" name=")
            sb.append(xmlAttr(it))
        }
        if (ds.unlimited) sb.append(""" isUnlimited="true"""")
        sb.appendLine("/>")
    }

    private fun appendCollaboration(
        collab: BpmnCollaboration,
        renamed: Map<String, String>,
        sb: StringBuilder,
    ) {
        fun ref(id: String): String = renamed[id] ?: id
        sb.append("""  <collaboration id=""")
        sb.append(xmlAttr(collab.id))
        collab.name?.let {
            sb.append(" name=")
            sb.append(xmlAttr(it))
        }
        sb.appendLine(">")
        collab.participants.forEach { p ->
            sb.append("""    <participant id=""")
            sb.append(xmlAttr(ref(p.id)))
            p.name?.let {
                sb.append(" name=")
                sb.append(xmlAttr(it))
            }
            p.processRef?.let {
                sb.append(" processRef=")
                sb.append(xmlAttr(it))
            }
            sb.appendLine("/>")
        }
        collab.messageFlows.forEach { mf ->
            appendMessageFlow(mf = mf.copy(sourceRef = ref(mf.sourceRef), targetRef = ref(mf.targetRef)), sb = sb)
        }
        collab.textAnnotations.forEach { appendTextAnnotation(annotation = it, sb = sb) }
        collab.associations.forEach {
            appendAssociation(association = it.copy(link = it.link.copy(targetId = ref(it.link.targetId))), sb = sb)
        }
        sb.appendLine("  </collaboration>")
    }

    private fun appendTextAnnotation(
        annotation: BpmnTextAnnotation,
        sb: StringBuilder,
    ) {
        sb.append("    <textAnnotation id=")
        sb.append(xmlAttr(annotation.id))
        // The value is an enum name, never free text.
        if (annotation.note.kind != NoteKind.NOTE) sb.append(" kuml:kind=").append(xmlAttr(annotation.note.kind.name))
        sb.append("><text>")
        sb.append(xmlText(annotation.note.body))
        sb.appendLine("</text></textAnnotation>")
    }

    private fun appendAssociation(
        association: BpmnAssociation,
        sb: StringBuilder,
    ) {
        val direction =
            when (association.direction) {
                BpmnAssociationDirection.NONE -> "None"
                BpmnAssociationDirection.ONE -> "One"
                BpmnAssociationDirection.BOTH -> "Both"
            }
        sb.append("    <association id=")
        sb.append(xmlAttr(association.id))
        sb.append(" sourceRef=")
        sb.append(xmlAttr(association.link.noteId))
        sb.append(" targetRef=")
        sb.append(xmlAttr(association.link.targetId))
        sb.appendLine(" associationDirection=\"$direction\"/>")
    }

    private fun appendMessageFlow(
        mf: MessageFlow,
        sb: StringBuilder,
    ) {
        sb.append("""    <messageFlow id=""")
        sb.append(xmlAttr(mf.id))
        mf.name?.let {
            sb.append(" name=")
            sb.append(xmlAttr(it))
        }
        sb.append(" sourceRef=")
        sb.append(xmlAttr(mf.sourceRef))
        sb.append(" targetRef=")
        sb.append(xmlAttr(mf.targetRef))
        sb.appendLine("/>")
    }

    private fun xmlAttr(value: String): String =
        "\"" +
            legal(value)
                .replace("&", "&amp;")
                .replace("\"", "&quot;")
                .replace("<", "&lt;")
                .replace(">", "&gt;")
                // A raw line break or tab in an attribute is read back as a space.
                .replace("\n", "&#10;")
                .replace("\r", "&#13;")
                .replace("\t", "&#9;") + "\""

    private fun xmlText(value: String): String =
        legal(value)
            .replace("&", "&amp;")
            .replace("<", "&lt;")
            .replace(">", "&gt;")
            .replace("\r", "&#13;")

    /** [value] with every character that XML 1.0 does not allow (also a lone surrogate) replaced by U+FFFD. */
    private fun legal(value: String): String {
        if (value.codePoints().allMatch { isXmlChar(it) }) return value
        warnings.tally("text value(s) with characters XML cannot hold written with U+FFFD")
        val result = StringBuilder(value.length)
        value.codePoints().forEach { result.appendCodePoint(if (isXmlChar(it)) it else 0xFFFD) }
        return result.toString()
    }

    private fun isXmlChar(cp: Int): Boolean =
        cp == 0x9 || cp == 0xA || cp == 0xD || cp in 0x20..0xD7FF || cp in 0xE000..0xFFFD || cp in 0x10000..0x10FFFF

    private companion object {
        val DEFAULT_GATEWAYS = setOf(GatewayType.EXCLUSIVE, GatewayType.INCLUSIVE, GatewayType.COMPLEX)
        val MARKS = setOf(Character.NON_SPACING_MARK, Character.COMBINING_SPACING_MARK, Character.ENCLOSING_MARK)
    }
}
