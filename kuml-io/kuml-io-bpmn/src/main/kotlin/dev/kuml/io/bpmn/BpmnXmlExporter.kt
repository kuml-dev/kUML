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
import dev.kuml.bpmn.model.BpmnModel
import dev.kuml.bpmn.model.BpmnProcess
import dev.kuml.bpmn.model.BpmnSubProcess
import dev.kuml.bpmn.model.BpmnTask
import dev.kuml.bpmn.model.BpmnTextAnnotation
import dev.kuml.bpmn.model.DataAssociation
import dev.kuml.bpmn.model.EventBehaviour
import dev.kuml.bpmn.model.EventDefinition
import dev.kuml.bpmn.model.EventPosition
import dev.kuml.bpmn.model.GatewayType
import dev.kuml.bpmn.model.MessageFlow
import dev.kuml.bpmn.model.SequenceFlow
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
    public fun export(model: BpmnModel): String =
        buildString {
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
            model.collaborations.forEach { collab -> appendCollaboration(collab = collab, sb = this) }

            appendLine("</definitions>")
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
        nodes.filterIsInstance<BpmnSubProcess>().forEach { sp -> sp.innerDataAssociations.forEach { attach(it) } }
        val taskIo = TaskIo(inputs = inputByTask, outputs = outputByTask)
        process.flowNodes.forEach { node -> appendFlowNode(node = node, sb = sb, indent = "    ", taskIo = taskIo) }
        process.sequenceFlows.forEach { flow -> appendSequenceFlow(flow = flow, sb = sb, indent = "    ") }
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
    )

    private fun appendProcessIoSpecification(
        ownerId: String,
        io: BpmnInputOutputSpecification,
        sb: StringBuilder,
    ) {
        sb.append("    <ioSpecification id=")
        sb.appendLine(xmlAttr("${ownerId}_io") + ">")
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
     * Returns `false` (and writes nothing) when the element has no associations.
     */
    private fun appendTaskIoChildren(
        tag: String,
        nodeId: String,
        sb: StringBuilder,
        indent: String,
        taskIo: TaskIo,
    ): Boolean {
        if (nodeId !in taskIo.inputs && nodeId !in taskIo.outputs) return false
        sb.appendLine(">")
        appendActivityIo(nodeId = nodeId, sb = sb, indent = indent, taskIo = taskIo)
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
        sb.appendLine("$c<ioSpecification id=" + xmlAttr("${nodeId}_io") + ">")
        ins.forEach { sb.appendLine("$c  <dataInput id=" + xmlAttr(it.id + "_in") + "/>") }
        outs.forEach { sb.appendLine("$c  <dataOutput id=" + xmlAttr(it.id + "_out") + "/>") }
        appendIoSets(
            inputRefs = ins.map { it.id + "_in" },
            outputRefs = outs.map { it.id + "_out" },
            sb = sb,
            indent = "$c  ",
        )
        sb.appendLine("$c</ioSpecification>")
        ins.forEach {
            sb.appendLine("$c<dataInputAssociation id=" + xmlAttr(it.id) + ">")
            sb.appendLine("$c  <sourceRef>" + xmlText(it.sourceRef) + "</sourceRef>")
            sb.appendLine("$c  <targetRef>" + xmlText(it.id + "_in") + "</targetRef>")
            sb.appendLine("$c</dataInputAssociation>")
        }
        outs.forEach {
            sb.appendLine("$c<dataOutputAssociation id=" + xmlAttr(it.id) + ">")
            sb.appendLine("$c  <sourceRef>" + xmlText(it.id + "_out") + "</sourceRef>")
            sb.appendLine("$c  <targetRef>" + xmlText(it.targetRef) + "</targetRef>")
            sb.appendLine("$c</dataOutputAssociation>")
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
            is BpmnGateway -> appendGateway(gw = node, sb = sb, indent = indent)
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
        gw.defaultFlow?.let {
            sb.append(" default=")
            sb.append(xmlAttr(it))
        }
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
        if (!appendTaskIoChildren(tag = tag, nodeId = task.id, sb = sb, indent = indent, taskIo = taskIo)) sb.appendLine("/>")
    }

    private fun appendSubProcess(
        sp: BpmnSubProcess,
        sb: StringBuilder,
        indent: String,
        taskIo: TaskIo,
    ) {
        sb.append("$indent<subProcess id=")
        sb.append(xmlAttr(sp.id))
        sp.name?.let {
            sb.append(" name=")
            sb.append(xmlAttr(it))
        }
        if (sp.triggeredByEvent) sb.append(""" triggeredByEvent="true"""")
        sb.appendLine(">")
        val inner = indent + "  "
        appendActivityIo(nodeId = sp.id, sb = sb, indent = indent, taskIo = taskIo)
        sp.flowElementNodes.forEach { appendFlowNode(node = it, sb = sb, indent = inner, taskIo = taskIo) }
        sp.innerSequenceFlows.forEach { appendSequenceFlow(flow = it, sb = sb, indent = inner) }
        sp.innerDataObjects.forEach { appendDataObject(obj = it, sb = sb, indent = inner) }
        sb.appendLine("$indent</subProcess>")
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
        if (!appendTaskIoChildren(tag = "callActivity", nodeId = ca.id, sb = sb, indent = indent, taskIo = taskIo)) sb.appendLine("/>")
    }

    private fun appendSequenceFlow(
        flow: SequenceFlow,
        sb: StringBuilder,
        indent: String,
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
        if (flow.isDefault) sb.append(""" isDefault="true"""")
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
        sb.appendLine("/>")
    }

    private fun appendCollaboration(
        collab: BpmnCollaboration,
        sb: StringBuilder,
    ) {
        sb.append("""  <collaboration id=""")
        sb.append(xmlAttr(collab.id))
        collab.name?.let {
            sb.append(" name=")
            sb.append(xmlAttr(it))
        }
        sb.appendLine(">")
        collab.participants.forEach { p ->
            sb.append("""    <participant id=""")
            sb.append(xmlAttr(p.id))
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
        collab.messageFlows.forEach { mf -> appendMessageFlow(mf = mf, sb = sb) }
        collab.textAnnotations.forEach { appendTextAnnotation(annotation = it, sb = sb) }
        collab.associations.forEach { appendAssociation(association = it, sb = sb) }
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

    internal fun xmlAttr(value: String): String =
        "\"" +
            value
                .replace("&", "&amp;")
                .replace("\"", "&quot;")
                .replace("<", "&lt;")
                .replace(">", "&gt;") + "\""

    internal fun xmlText(value: String): String =
        value
            .replace("&", "&amp;")
            .replace("<", "&lt;")
            .replace(">", "&gt;")
}
