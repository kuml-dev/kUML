package dev.kuml.transform.bpmnuml

import dev.kuml.bpmn.model.BpmnCallActivity
import dev.kuml.bpmn.model.BpmnCollaboration
import dev.kuml.bpmn.model.BpmnDataInput
import dev.kuml.bpmn.model.BpmnDataOutput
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
import dev.kuml.bpmn.model.DataAssociation
import dev.kuml.bpmn.model.EventBehaviour
import dev.kuml.bpmn.model.EventDefinition
import dev.kuml.bpmn.model.EventPosition
import dev.kuml.bpmn.model.GatewayDirection
import dev.kuml.bpmn.model.GatewayType
import dev.kuml.bpmn.model.SequenceFlow
import dev.kuml.bpmn.model.StandardLoop
import dev.kuml.core.model.DiagramType
import dev.kuml.core.model.KumlDiagram
import dev.kuml.core.model.KumlMetaValue
import dev.kuml.uml.ActivityFrames
import dev.kuml.uml.ActivityPartitionTree
import dev.kuml.uml.ParameterDirection
import dev.kuml.uml.UmlActivity
import dev.kuml.uml.UmlActivityEdge
import dev.kuml.uml.UmlActivityNode
import dev.kuml.uml.UmlActivityNodeKind
import dev.kuml.uml.UmlActivityPartition
import dev.kuml.uml.UmlClause
import dev.kuml.uml.UmlInterruptibleRegion
import dev.kuml.uml.UmlParameter
import dev.kuml.uml.UmlParameterNodeRole
import dev.kuml.uml.canOwnChildren
import dev.kuml.uml.displayName
import dev.kuml.uml.effectiveParameterRole

/**
 * Reverse mapping from a [KumlDiagram] (type = ACTIVITY) back to a [BpmnProcess].
 *
 * Mapping rules:
 * - Wave D7: a conditional, loop or sequence node → [BpmnSubProcess] (loop: standard loop marker; sequence: flows in the execution
 *   order; conditional: content only, clauses are noted as not mapped).
 * - [UmlActivityNodeKind.ACTION] → [BpmnTask]; a structured node (`isStructured`, UML-0092) → [BpmnSubProcess], expanded
 *   with its children and their flows (`parentNodeId`), collapsed when it has none. A flow that crosses the boundary of a
 *   structured node is lifted to the sub-process (a flow between a sub-process and its own content is not exported, and
 *   duplicates created by lifting are written once). Data associations stay on process level. An unusable
 *   `parentNodeId` (unknown, not structured, another frame, cycle, more than [UmlActivityNode.MAX_STRUCTURE_DEPTH]
 *   levels) puts the node on the top level.
 * - Activity partitions → lanes of the participant of the process (only via [mapModel]; a lane needs a collaboration,
 *   so one process with lanes gets one too). A node is in the lane of its first known partition; lanes hold top-level
 *   flow nodes only. Sub-partitions (UML-0090) become flat lanes named by their path (`Company / Sales`), with one note
 *   per process. `isDimension`, `isExternal`, `represents` and `edge` of a partition have no lane counterpart; one note
 *   per activity names the ones it uses (UML-0090).
 * - Interruptible activity regions are not exported, and no boundary event is made from one (an accept event action
 *   in or at the region is mapped like any other and does not become a boundary event). Per region one note names its members (at most
 *   [MAX_LISTED_REGION_ITEMS]) and one its interrupting edges, which stay plain sequence flows that cancel nothing, or
 *   are reported as not written. The sequence flows themselves are the same as without regions.
 *   Everything that is lost by the last three rules is listed in the process metadata `"uml.conversionNotes"`.
 * - [UmlActivityNodeKind.INITIAL] → [BpmnEvent] (START, CATCHING)
 * - [UmlActivityNodeKind.ACTIVITY_FINAL] / [UmlActivityNodeKind.FLOW_FINAL] → [BpmnEvent] (END, THROWING)
 * - [UmlActivityNodeKind.DECISION] → [BpmnGateway] (EXCLUSIVE, DIVERGING)
 * - [UmlActivityNodeKind.MERGE] → [BpmnGateway] (EXCLUSIVE, CONVERGING)
 * - [UmlActivityNodeKind.FORK] → [BpmnGateway] (PARALLEL, DIVERGING)
 * - [UmlActivityNodeKind.JOIN] → [BpmnGateway] (PARALLEL, CONVERGING)
 * - [UmlActivityNodeKind.OBJECT] → [BpmnTask] (best-effort; a data object cannot be the end of a sequence flow)
 * - [UmlActivityNodeKind.DATA_STORE] → [BpmnTask] like OBJECT, with a note; exception handlers are not exported (noted)
 * - [UmlActivityNodeKind.ACTIVITY_PARAMETER] → like OBJECT when the diagram has no [UmlActivity];
 *   otherwise (UML-0088) a `dataInput` / `dataOutput` in the `ioSpecification` of the process per parameter (an
 *   `INOUT` parameter gives both) plus a [DataAssociation] to each neighbouring action (input: data input → task,
 *   output: task → data output); a flow from a parameter to anything but an action is not exported and listed in the
 *   process metadata `"uml.droppedParameterFlows"`.
 * - Each top-level activity frame becomes its own [BpmnProcess] (see [mapModel]; two or more frames, or any lanes, give a
 *   [BpmnCollaboration]). A nested frame is not exported as a sub-process: it has no sequence flow to its
 *   surroundings (a frame-to-frame flow is not allowed, E046), so a BPMN sub-process would start in parallel with its
 *   parent. Its nodes and parameters belong to the process of the top-level frame.
 * - [UmlActivityEdge] → [SequenceFlow] (guard → conditionExpression)
 *
 * DECISION+MERGE (or FORK+JOIN) pairs that share the same `"bpmn.sourceId"` metadata
 * are collapsed back into a single MIXED [BpmnGateway] so that round-trips are
 * lossless for the MIXED-gateway case.
 */
internal object UmlActivityToBpmnMapper {
    private const val META_BPMN_SOURCE_ID = "bpmn.sourceId"
    private const val META_BPMN_EVENT_DEFINITION = "bpmn.eventDefinition"

    /** Process metadata: one `source -> target` line per parameter flow that could not become a data association. */
    const val META_DROPPED_PARAMETER_FLOWS = "uml.droppedParameterFlows"

    /** Process metadata: one `source -> target` line per flow between two top-level frames (not exportable). */
    const val META_DROPPED_CROSS_FRAME_FLOWS = "uml.droppedCrossFrameFlows"

    /** Process metadata: one line per detail that the BPMN process cannot express as in the diagram (UML-0092). */
    const val META_CONVERSION_NOTES = "uml.conversionNotes"

    private const val MAX_DROPPED_FLOW_LINES = 100
    private const val MAX_NOTES = 64
    private const val MAX_NOTE_NAME_CHARS = 80
    private const val MAX_LISTED_REGION_ITEMS = 8

    /** A lane of one process; [refs] are BPMN ids of top-level flow nodes. */
    private class LaneSpec(
        val name: String,
        val refs: List<String>,
    )

    private class ScopeResult(
        val process: BpmnProcess,
        val lanes: List<LaneSpec>,
    )

    /** Collects the conversion notes of one process; bounded, each line safe for a `//` comment. */
    private class Notes {
        private val lines = mutableListOf<String>()
        private var further = 0

        fun add(line: () -> String) {
            if (lines.size < MAX_NOTES) lines += ScriptText.commentText(line()) else further++
        }

        fun text(): String? {
            if (lines.isEmpty()) return null
            return (if (further == 0) lines else lines + "$further further notes").joinToString("\n")
        }
    }

    private class FlowCandidate(
        val edge: UmlActivityEdge,
        val container: String?,
        val from: String,
        val to: String,
        val lifted: Boolean,
    )

    /** What one process is built from; [map] uses the whole diagram, [mapModel] one top-level frame each. */
    private class Scope(
        val processId: String,
        val processName: String?,
        val nodes: List<UmlActivityNode>,
        val edges: List<UmlActivityEdge>,
        val frames: List<UmlActivity>,
        val assocCounter: IntArray,
        val droppedCrossFrame: List<String> = emptyList(),
    )

    /** Maps the given diagram to a [BpmnProcess]. Returns null if the diagram is not ACTIVITY type. */
    fun map(diagram: KumlDiagram): BpmnProcess? {
        if (diagram.type != DiagramType.ACTIVITY) return null
        return mapScope(
            diagram = diagram,
            scope =
                Scope(
                    processId = diagram.id,
                    processName = diagram.name,
                    nodes = diagram.elements.filterIsInstance<UmlActivityNode>(),
                    edges = diagram.elements.filterIsInstance<UmlActivityEdge>(),
                    frames = diagram.elements.filterIsInstance<UmlActivity>(),
                    assocCounter = IntArray(1),
                ),
        ).process
    }

    /**
     * Maps the given diagram to a [BpmnModel] (UML-0088): without activity frames one process (as [map]); with frames
     * one process per top-level frame, joined by a collaboration (without message flows) from two frames on, or
     * when a process has lanes.
     * Nodes without an owner belong to the first top-level frame; a flow between two top-level frames is dropped and
     * listed in the process metadata `"uml.droppedCrossFrameFlows"`.
     */
    fun mapModel(diagram: KumlDiagram): BpmnModel? {
        if (diagram.type != DiagramType.ACTIVITY) return null
        val activities = diagram.elements.filterIsInstance<UmlActivity>()
        if (activities.isEmpty()) return map(diagram)?.let { BpmnModel(name = diagram.name, processes = listOf(it)) }

        val nodes = diagram.elements.filterIsInstance<UmlActivityNode>()
        val edges = diagram.elements.filterIsInstance<UmlActivityEdge>()
        val byId = ActivityFrames.activitiesById(diagram.elements)
        val uniqueFrames = activities.filter { byId[it.id] === it }
        val topFrames =
            uniqueFrames
                .filter { it.ownerActivityId == null }
                .take(UmlActivity.MAX_PER_DIAGRAM)
                .ifEmpty { listOf(uniqueFrames.first()) }
        val topIds = topFrames.map { it.id }.toSet()
        val firstTop = topFrames.first().id

        // Walks up the owner chain; bounded, so a cycle or an unknown owner ends in null (fallback: first frame).
        fun topOf(frameId: String): String? {
            var current = frameId
            repeat(UmlActivity.MAX_NESTING_DEPTH + 2) {
                if (current in topIds) return current
                current = byId[current]?.ownerActivityId ?: return null
            }
            return null
        }

        fun procOfFrame(frameId: String): String = topOf(frameId) ?: firstTop

        val parameterOwners = ActivityFrames.parameterOwners(uniqueFrames)
        val nodeById = nodes.associateBy { it.id }

        fun procOfNode(node: UmlActivityNode): String =
            ActivityFrames.effectiveOwner(node = node, parameterOwners = parameterOwners)?.let(::procOfFrame) ?: firstTop

        val nodesByProc = nodes.groupBy { procOfNode(it) }
        val edgesByProc = LinkedHashMap<String, MutableList<UmlActivityEdge>>()
        val droppedByProc = LinkedHashMap<String, MutableList<String>>()
        for (edge in edges) {
            val source = nodeById[edge.sourceId]
            val target = nodeById[edge.targetId]
            val sourceProc = source?.let(::procOfNode) ?: firstTop
            if (source != null && target != null && procOfNode(target) != sourceProc) {
                val lines = droppedByProc.getOrPut(sourceProc) { mutableListOf() }
                if (lines.size < MAX_DROPPED_FLOW_LINES) {
                    lines += "${flowEndText(node = source, id = edge.sourceId)} -> ${flowEndText(node = target, id = edge.targetId)}"
                }
            } else {
                edgesByProc.getOrPut(sourceProc) { mutableListOf() } += edge
            }
        }
        val framesByProc = uniqueFrames.groupBy { procOfFrame(it.id) }

        val single = topFrames.size == 1
        val usedIds = mutableSetOf<String>()
        val assocCounter = IntArray(1)
        val processes = mutableListOf<BpmnProcess>()
        val participants = mutableListOf<BpmnParticipant>()
        for (frame in topFrames) {
            val processId =
                if (single) {
                    diagram.id
                } else {
                    var candidate = "${diagram.id}_" + frame.id.replace(Regex("[^A-Za-z0-9_.-]"), "_")
                    var n = 2
                    val base = candidate
                    while (candidate in usedIds) candidate = "${base}_${n++}"
                    candidate
                }
            usedIds += processId
            val processName = if (single) diagram.name else frame.name.ifBlank { frame.id }
            val result =
                mapScope(
                    diagram = diagram,
                    scope =
                        Scope(
                            processId = processId,
                            processName = processName,
                            nodes = nodesByProc[frame.id].orEmpty(),
                            edges = edgesByProc[frame.id].orEmpty(),
                            frames = framesByProc[frame.id].orEmpty(),
                            assocCounter = assocCounter,
                            droppedCrossFrame = droppedByProc[frame.id].orEmpty(),
                        ),
                )
            processes += result.process
            val poolId = "${diagram.id}_pool_${processId.removePrefix("${diagram.id}_")}"
            participants +=
                BpmnParticipant(
                    id = poolId,
                    name = processName,
                    processRef = processId,
                    lanes =
                        result.lanes.mapIndexed { index, lane ->
                            BpmnLane(id = "${poolId}_lane_${index + 1}", name = lane.name, flowNodeRefs = lane.refs)
                        },
                )
        }
        val collaborations =
            if (single && participants.all { it.lanes.isEmpty() }) {
                emptyList()
            } else {
                listOf(BpmnCollaboration(id = "${diagram.id}_collaboration", name = diagram.name, participants = participants))
            }
        return BpmnModel(name = diagram.name, processes = processes, collaborations = collaborations)
    }

    private fun mapScope(
        diagram: KumlDiagram,
        scope: Scope,
    ): ScopeResult {
        val notes = Notes()
        // Wave D8: the actions owned by action input pins are not flow nodes (no task for them); the pins are not mapped, which
        // the conversion notes say once per owner (BPMN has no counterpart of a value pin or an action input pin).
        val ownedByPins =
            dev.kuml.uml.UmlPinExpressions
                .embeddedActionIds(scope.nodes)
        val activityNodes = scope.nodes.filter { it.id !in ownedByPins }
        val activityEdges = scope.edges.filter { it.sourceId !in ownedByPins && it.targetId !in ownedByPins }
        for (n in activityNodes) {
            if (n.pins.any { it.valueText != null || it.fromActionId != null }) {
                notes.add {
                    "Value pins and action input pins of '${n.name.ifBlank { n.id }.take(MAX_NOTE_NAME_CHARS)}' are not mapped; " +
                        "their values and owned actions are left out"
                }
            }
        }
        // With activity frames a parameter node is a data object, not a flow node (UML-0081).
        val flowUmlNodes =
            activityNodes.filterNot { scope.frames.isNotEmpty() && it.kind == UmlActivityNodeKind.ACTIVITY_PARAMETER }
        val umlParentOf = containersOf(nodes = flowUmlNodes, notes = notes)

        // Detect DECISION+MERGE (and FORK+JOIN) pairs sharing the same bpmn.sourceId
        // so we can collapse them back into a single MIXED gateway.
        // bpmnSourceId → list of UML node ids that share it
        val sourceIdToNodes = mutableMapOf<String, MutableList<UmlActivityNode>>()
        for (node in activityNodes) {
            val srcId = (node.metadata[META_BPMN_SOURCE_ID] as? KumlMetaValue.Text)?.value ?: continue
            sourceIdToNodes.getOrPut(srcId) { mutableListOf() } += node
        }

        // Pairs: bpmnSourceId → (merge/join node, decision/fork node) — only when there are 2 nodes
        data class MixedPair(
            val convergeNode: UmlActivityNode,
            val divergeNode: UmlActivityNode,
        )

        val mixedPairs = mutableMapOf<String, MixedPair>() // bpmnSourceId → pair
        val collapsedUmlIds = mutableSetOf<String>() // UML node ids that are part of a collapsed pair

        for ((srcId, nodes) in sourceIdToNodes) {
            if (nodes.size == 2) {
                val converge = nodes.firstOrNull { it.kind in setOf(UmlActivityNodeKind.MERGE, UmlActivityNodeKind.JOIN) }
                val diverge = nodes.firstOrNull { it.kind in setOf(UmlActivityNodeKind.DECISION, UmlActivityNodeKind.FORK) }
                // A pair that is split over two containers stays two gateways.
                if (converge != null && diverge != null && umlParentOf[converge.id] == umlParentOf[diverge.id]) {
                    mixedPairs[srcId] = MixedPair(converge, diverge)
                    collapsedUmlIds += converge.id
                    collapsedUmlIds += diverge.id
                }
            }
        }

        // UML-0081: with activity frames a parameter node becomes a data object instead of a task.
        val activities = scope.frames
        val framed = activities.isNotEmpty()
        val parameterById = HashMap<String, UmlParameter>()
        for (activity in activities) for (p in activity.parameters) parameterById.putIfAbsent(p.id, p)

        fun isParameterNode(node: UmlActivityNode): Boolean = framed && node.kind == UmlActivityNodeKind.ACTIVITY_PARAMETER
        val dataInputs = mutableListOf<BpmnDataInput>()
        val dataOutputs = mutableListOf<BpmnDataOutput>()
        val ioIdByKey = mutableMapOf<String, String>()
        val dataIdByUmlNode = mutableMapOf<String, String>()
        // UML-0084: a single INOUT node without a role is both; its flow direction picks dataInput or dataOutput.
        val combinedIoByUmlNode = mutableMapOf<String, Pair<String, String>>()
        val cappedParameterNodes = mutableSetOf<String>()

        val flowNodes = mutableListOf<dev.kuml.bpmn.model.BpmnFlowNode>()
        // umlNodeId → bpmn element id (for flow rewiring)
        val umlIdToBpmnId = mutableMapOf<String, String>()
        var counter = 0

        fun nextId(prefix: String): String = "${scope.processId}_${prefix}_${++counter}"

        // UML-0088: one dataInput / dataOutput per parameter and role; null when the parameter cap is reached.
        fun ioId(
            key: String,
            parameter: UmlParameter?,
            fallbackName: String,
            input: Boolean,
        ): String? {
            val mapKey = key + if (input) "#IN" else "#OUT"
            ioIdByKey[mapKey]?.let { return it }
            if (dataInputs.size + dataOutputs.size >= UmlActivity.MAX_PARAMETERS) return null
            val upper = parameter?.multiplicity?.upper
            val name = (parameter?.name ?: fallbackName).takeIf { it.isNotBlank() }
            val collection = parameter != null && (upper == null || upper > 1)
            val id = nextId(if (input) "in" else "out")
            if (input) dataInputs += BpmnDataInput(id = id, name = name, collection = collection)
            if (!input) dataOutputs += BpmnDataOutput(id = id, name = name, collection = collection)
            ioIdByKey[mapKey] = id
            return id
        }

        for (frame in activities) {
            for (parameter in frame.parameters) {
                val both = parameter.direction == ParameterDirection.INOUT
                if (both || parameter.direction == ParameterDirection.IN) ioId(parameter.id, parameter, "", input = true)
                if (both || parameter.direction == ParameterDirection.OUT || parameter.direction == ParameterDirection.RETURN) {
                    ioId(parameter.id, parameter, "", input = false)
                }
            }
        }

        // Emit flow nodes — skip nodes that belong to a collapsed pair (we emit one gateway for the pair)
        for (node in activityNodes) {
            if (node.id in collapsedUmlIds) continue

            if (isParameterNode(node)) {
                val key = node.parameterId ?: node.id
                val parameter = node.parameterId?.let { parameterById[it] }
                val input = node.effectiveParameterRole(parameter) != UmlParameterNodeRole.OUTPUT
                val dataId = ioId(key, parameter, node.name, input)
                if (dataId != null) dataIdByUmlNode[node.id] = dataId else cappedParameterNodes += node.id
                if (dataId != null && node.parameterRole == null && parameter?.direction == ParameterDirection.INOUT) {
                    val inId = ioId(key, parameter, node.name, true)
                    val outId = ioId(key, parameter, node.name, false)
                    if (inId != null && outId != null) combinedIoByUmlNode[node.id] = inId to outId
                }
                continue
            }

            when (node.kind) {
                UmlActivityNodeKind.ACTION -> {
                    val name = node.name.takeIf { it.isNotBlank() }
                    val bpmnId = nextId(if (node.isStructured) "sub" else "task")
                    // The content of a sub-process is filled in once all nodes and flows are known.
                    flowNodes += if (node.isStructured) BpmnSubProcess(id = bpmnId, name = name) else BpmnTask(id = bpmnId, name = name)
                    umlIdToBpmnId[node.id] = bpmnId
                }

                // Wave D7: a conditional, loop or sequence node is a sub-process; a loop gets a standard loop marker.
                UmlActivityNodeKind.CONDITIONAL_NODE,
                UmlActivityNodeKind.LOOP_NODE,
                UmlActivityNodeKind.SEQUENCE_NODE,
                -> {
                    val bpmnId = nextId("sub")
                    flowNodes +=
                        BpmnSubProcess(
                            id = bpmnId,
                            name =
                                node.name.takeIf { it.isNotBlank() } ?: node.kind.name
                                    .lowercase()
                                    .replace('_', ' '),
                            loopCharacteristics =
                                if (node.kind == UmlActivityNodeKind.LOOP_NODE) StandardLoop(testBefore = node.isTestedFirst) else null,
                        )
                    umlIdToBpmnId[node.id] = bpmnId
                    when (node.kind) {
                        UmlActivityNodeKind.CONDITIONAL_NODE ->
                            notes.add { "node '${noteName(node)}': clauses, tests and deciders are not mapped (no gateways are made)" }
                        UmlActivityNodeKind.LOOP_NODE ->
                            notes.add {
                                "node '${noteName(
                                    node,
                                )}': sections, decider and loop variables are not mapped (standard loop only)"
                            }
                        else -> Unit
                    }
                }

                // UML-0083: a call behavior action is a BPMN call activity; calledElement carries the UML activity ID.
                UmlActivityNodeKind.CALL_BEHAVIOR -> {
                    val bpmnId = nextId("call")
                    flowNodes +=
                        BpmnCallActivity(
                            id = bpmnId,
                            name = node.name.takeIf { it.isNotBlank() },
                            calledElement = node.calledActivityId?.takeIf { it.isNotBlank() },
                        )
                    umlIdToBpmnId[node.id] = bpmnId
                }

                // Wave 79: event actions become intermediate signal or timer events; the name falls back to the signal or
                // the time expression (BPMN events here carry no signal reference or timer definition).
                UmlActivityNodeKind.SEND_SIGNAL,
                UmlActivityNodeKind.BROADCAST_SIGNAL,
                UmlActivityNodeKind.ACCEPT_EVENT,
                UmlActivityNodeKind.ACCEPT_TIME_EVENT,
                -> {
                    val bpmnId = nextId("event")
                    val throwing = node.kind == UmlActivityNodeKind.SEND_SIGNAL || node.kind == UmlActivityNodeKind.BROADCAST_SIGNAL
                    val fallback = if (node.kind == UmlActivityNodeKind.ACCEPT_TIME_EVENT) node.timeExpression else node.signalName
                    flowNodes +=
                        BpmnEvent(
                            id = bpmnId,
                            name = node.name.takeIf { it.isNotBlank() } ?: fallback?.takeIf { it.isNotBlank() },
                            position = EventPosition.INTERMEDIATE,
                            behaviour = if (throwing) EventBehaviour.THROWING else EventBehaviour.CATCHING,
                            definition =
                                if (node.kind == UmlActivityNodeKind.ACCEPT_TIME_EVENT) EventDefinition.TIMER else EventDefinition.SIGNAL,
                        )
                    umlIdToBpmnId[node.id] = bpmnId
                }

                // Wave D3: the other simple actions have no BPMN counterpart; they become tasks named after the node, the
                // payload or the keyword, so the flow stays intact (pins and flags are not mapped).
                UmlActivityNodeKind.CREATE_OBJECT,
                UmlActivityNodeKind.DESTROY_OBJECT,
                UmlActivityNodeKind.READ_SELF,
                UmlActivityNodeKind.VALUE_SPECIFICATION,
                UmlActivityNodeKind.RAISE_EXCEPTION,
                // Wave D4: the four variable actions are tasks, too; the variables themselves are not mapped.
                UmlActivityNodeKind.READ_VARIABLE,
                UmlActivityNodeKind.ADD_VARIABLE_VALUE,
                UmlActivityNodeKind.REMOVE_VARIABLE_VALUE,
                UmlActivityNodeKind.CLEAR_VARIABLE,
                // Wave D5: the four structural feature actions are tasks, too; the feature is not mapped.
                UmlActivityNodeKind.READ_STRUCTURAL_FEATURE,
                UmlActivityNodeKind.CLEAR_STRUCTURAL_FEATURE,
                UmlActivityNodeKind.ADD_STRUCTURAL_FEATURE_VALUE,
                UmlActivityNodeKind.REMOVE_STRUCTURAL_FEATURE_VALUE,
                // Wave D6: the four association actions are tasks, too; the association is not mapped.
                UmlActivityNodeKind.READ_LINK,
                UmlActivityNodeKind.CREATE_LINK,
                UmlActivityNodeKind.DESTROY_LINK,
                UmlActivityNodeKind.CLEAR_ASSOCIATION,
                -> {
                    val bpmnId = nextId("task")
                    val label =
                        node.displayName(emptyMap()).takeIf { it.isNotBlank() }
                            ?: node.kind.name
                                .lowercase()
                                .replace('_', ' ')
                    flowNodes += BpmnTask(id = bpmnId, name = label)
                    umlIdToBpmnId[node.id] = bpmnId
                }

                UmlActivityNodeKind.INITIAL -> {
                    val bpmnId = nextId("start")
                    flowNodes +=
                        BpmnEvent(
                            id = bpmnId,
                            name = node.name.takeIf { it.isNotBlank() },
                            position = EventPosition.START,
                            behaviour = EventBehaviour.CATCHING,
                            definition = EventDefinition.NONE,
                        )
                    umlIdToBpmnId[node.id] = bpmnId
                }

                UmlActivityNodeKind.ACTIVITY_FINAL -> {
                    val bpmnId = nextId("end")
                    flowNodes +=
                        BpmnEvent(
                            id = bpmnId,
                            name = node.name.takeIf { it.isNotBlank() },
                            position = EventPosition.END,
                            behaviour = EventBehaviour.THROWING,
                            definition = EventDefinition.NONE,
                        )
                    umlIdToBpmnId[node.id] = bpmnId
                }

                UmlActivityNodeKind.FLOW_FINAL -> {
                    val bpmnId = nextId("end")
                    // Restore the original typed event definition from metadata so that
                    // a BPMN→UML→BPMN round-trip on processes with typed end events
                    // (Message, Signal, Error, …) is lossless.
                    // Falls back to MESSAGE as the canonical typed-end sentinel when no
                    // metadata is present (e.g. FLOW_FINAL was authored directly in UML
                    // without a BPMN origin).
                    val restoredDefinition =
                        (node.metadata[META_BPMN_EVENT_DEFINITION] as? KumlMetaValue.Text)
                            ?.value
                            ?.let { name ->
                                runCatching { EventDefinition.valueOf(name) }.getOrNull()
                            }
                            ?: EventDefinition.MESSAGE
                    flowNodes +=
                        BpmnEvent(
                            id = bpmnId,
                            name = node.name.takeIf { it.isNotBlank() },
                            position = EventPosition.END,
                            behaviour = EventBehaviour.THROWING,
                            definition = restoredDefinition,
                        )
                    umlIdToBpmnId[node.id] = bpmnId
                }

                UmlActivityNodeKind.DECISION -> {
                    val bpmnId = nextId("gw")
                    flowNodes +=
                        BpmnGateway(
                            id = bpmnId,
                            name = node.name.takeIf { it.isNotBlank() },
                            gatewayType = GatewayType.EXCLUSIVE,
                            direction = GatewayDirection.DIVERGING,
                        )
                    umlIdToBpmnId[node.id] = bpmnId
                }

                UmlActivityNodeKind.MERGE -> {
                    val bpmnId = nextId("gw")
                    flowNodes +=
                        BpmnGateway(
                            id = bpmnId,
                            name = node.name.takeIf { it.isNotBlank() },
                            gatewayType = GatewayType.EXCLUSIVE,
                            direction = GatewayDirection.CONVERGING,
                        )
                    umlIdToBpmnId[node.id] = bpmnId
                }

                UmlActivityNodeKind.FORK -> {
                    val bpmnId = nextId("gw")
                    flowNodes +=
                        BpmnGateway(
                            id = bpmnId,
                            name = node.name.takeIf { it.isNotBlank() },
                            gatewayType = GatewayType.PARALLEL,
                            direction = GatewayDirection.DIVERGING,
                        )
                    umlIdToBpmnId[node.id] = bpmnId
                }

                UmlActivityNodeKind.JOIN -> {
                    val bpmnId = nextId("gw")
                    flowNodes +=
                        BpmnGateway(
                            id = bpmnId,
                            name = node.name.takeIf { it.isNotBlank() },
                            gatewayType = GatewayType.PARALLEL,
                            direction = GatewayDirection.CONVERGING,
                        )
                    umlIdToBpmnId[node.id] = bpmnId
                }

                // UML-0076: a parameter node is mapped like an object node (the activity frame itself is not exported).
                // Wave D1: a data store is mapped like an object node (a task); one note names the stores (see noteDataStoresAndHandlers).
                UmlActivityNodeKind.OBJECT, UmlActivityNodeKind.DATA_STORE, UmlActivityNodeKind.ACTIVITY_PARAMETER -> {
                    // Best-effort: map as BpmnTask (BpmnDataObject cannot appear in sequenceFlows as source/target directly)
                    val bpmnId = nextId("task")
                    flowNodes += BpmnTask(id = bpmnId, name = node.name.takeIf { it.isNotBlank() })
                    umlIdToBpmnId[node.id] = bpmnId
                }
            }
        }

        // Emit collapsed MIXED gateways
        for ((srcId, pair) in mixedPairs) {
            val bpmnId = srcId // restore the original BPMN id for lossless round-trip
            val isParallel = pair.convergeNode.kind == UmlActivityNodeKind.JOIN
            flowNodes +=
                BpmnGateway(
                    id = bpmnId,
                    name = pair.convergeNode.name.takeIf { it.isNotBlank() },
                    gatewayType = if (isParallel) GatewayType.PARALLEL else GatewayType.EXCLUSIVE,
                    direction = GatewayDirection.MIXED,
                )
            umlIdToBpmnId[pair.convergeNode.id] = bpmnId
            umlIdToBpmnId[pair.divergeNode.id] = bpmnId
        }

        // Map edges → sequence flows, skipping synthetic internal edges between split gateway nodes
        val syntheticEdgeTargets = mixedPairs.values.map { it.divergeNode.id }.toSet()
        val syntheticEdgeSources = mixedPairs.values.map { it.convergeNode.id }.toSet()

        // BPMN id of a child -> BPMN id of its sub-process.
        val parentOf = HashMap<String, String>()
        for ((child, parent) in umlParentOf) {
            val childId = umlIdToBpmnId[child] ?: continue
            parentOf[childId] = umlIdToBpmnId[parent] ?: continue
        }

        val candidates = mutableListOf<FlowCandidate>()
        val sequenceFlows = mutableListOf<SequenceFlow>()
        val dataAssociations = mutableListOf<DataAssociation>()
        val droppedParameterFlows = mutableListOf<String>()
        // IDs of the UML edges that a sequence flow stands for (UML-0090, interrupting edges).
        val flowEdgeIds = HashSet<String>()
        val nodeById = activityNodes.associateBy { it.id }
        var flowCounter = 0
        for (edge in activityEdges) {
            if (edge.sourceId in cappedParameterNodes || edge.targetId in cappedParameterNodes) {
                if (droppedParameterFlows.size < MAX_DROPPED_FLOW_LINES) {
                    droppedParameterFlows +=
                        "${flowEndText(
                            node = nodeById[edge.sourceId],
                            id = edge.sourceId,
                        )} -> ${flowEndText(node = nodeById[edge.targetId], id = edge.targetId)}"
                }
                continue
            }
            // UML-0081: a flow at a parameter node is a data association to an action, never a sequence flow.
            val sourceData = combinedIoByUmlNode[edge.sourceId]?.first ?: dataIdByUmlNode[edge.sourceId]
            val targetData = combinedIoByUmlNode[edge.targetId]?.second ?: dataIdByUmlNode[edge.targetId]
            if (sourceData != null || targetData != null) {
                val parameterNode = nodeById.getValue(if (sourceData != null) edge.sourceId else edge.targetId)
                val otherId = if (sourceData != null) edge.targetId else edge.sourceId
                val other = nodeById[otherId]
                val otherBpmn = umlIdToBpmnId[otherId]
                if (other != null &&
                    (other.kind == UmlActivityNodeKind.ACTION || other.kind == UmlActivityNodeKind.CALL_BEHAVIOR) &&
                    otherBpmn != null &&
                    (sourceData == null || targetData == null)
                ) {
                    val dataId = (sourceData ?: targetData).orEmpty()
                    val role =
                        if (parameterNode.id in combinedIoByUmlNode) {
                            if (sourceData != null) UmlParameterNodeRole.INPUT else UmlParameterNodeRole.OUTPUT
                        } else {
                            parameterNode.effectiveParameterRole(parameterNode.parameterId?.let { parameterById[it] })
                        }
                    val (from, to) = if (role == UmlParameterNodeRole.OUTPUT) otherBpmn to dataId else dataId to otherBpmn
                    dataAssociations +=
                        DataAssociation(id = "${diagram.id}_assoc_${++scope.assocCounter[0]}", sourceRef = from, targetRef = to)
                } else if (droppedParameterFlows.size < MAX_DROPPED_FLOW_LINES) {
                    droppedParameterFlows +=
                        "${flowEndText(
                            node = nodeById[edge.sourceId],
                            id = edge.sourceId,
                        )} -> ${flowEndText(node = nodeById[edge.targetId], id = edge.targetId)}"
                }
                continue
            }
            // Skip the internal synthetic edge between merge/join → decision/fork within a mixed pair
            val isSyntheticInternal =
                edge.sourceId in syntheticEdgeSources &&
                    edge.targetId in syntheticEdgeTargets &&
                    run {
                        val srcNode = activityNodes.firstOrNull { it.id == edge.sourceId }
                        val tgtNode = activityNodes.firstOrNull { it.id == edge.targetId }
                        srcNode != null &&
                            tgtNode != null &&
                            (srcNode.metadata[META_BPMN_SOURCE_ID] as? KumlMetaValue.Text)?.value ==
                            (tgtNode.metadata[META_BPMN_SOURCE_ID] as? KumlMetaValue.Text)?.value
                    }
            if (isSyntheticInternal) continue

            val srcBpmnId = umlIdToBpmnId[edge.sourceId] ?: continue
            val tgtBpmnId = umlIdToBpmnId[edge.targetId] ?: continue

            val lifted = liftFlow(sourceBpmn = srcBpmnId, targetBpmn = tgtBpmnId, parentOf = parentOf)
            if (lifted == null) {
                notes.add {
                    "flow ${flowNoteText(edge = edge, nodeById = nodeById)} not exported " +
                        "(it connects a sub-process with its own content)"
                }
                continue
            }
            val (container, from, to) = lifted
            candidates +=
                FlowCandidate(edge = edge, container = container, from = from, to = to, lifted = from != srcBpmnId || to != tgtBpmnId)
        }

        // Flows created by lifting are written once; unchanged flows are never merged.
        val writtenKeys = candidates.filterNot { it.lifted }.mapTo(HashSet()) { Triple(it.from, it.to, it.edge.guard) }
        val flowsByContainer = LinkedHashMap<String?, MutableList<SequenceFlow>>()
        for (candidate in candidates) {
            val edge = candidate.edge
            if (candidate.lifted) {
                if (!writtenKeys.add(Triple(candidate.from, candidate.to, edge.guard))) {
                    notes.add {
                        "flow ${flowNoteText(edge = edge, nodeById = nodeById)} duplicates another flow on the " +
                            "sub-process boundary; written once"
                    }
                    // The first flow between these ends stands for this edge too.
                    flowEdgeIds += edge.id
                    continue
                }
                notes.add {
                    "flow ${flowNoteText(edge = edge, nodeById = nodeById)} crosses a structured node; " +
                        "attached to the sub-process boundary"
                }
            }
            flowCounter++
            val flow =
                SequenceFlow(
                    id = "${scope.processId}_flow_$flowCounter",
                    sourceRef = candidate.from,
                    targetRef = candidate.to,
                    conditionExpression = edge.guard,
                )
            sequenceFlows += flow
            flowEdgeIds += edge.id
            flowsByContainer.getOrPut(candidate.container) { mutableListOf() } += flow
        }

        // Wave D7: the children of a sequence node follow each other in the order of executableNodeIds.
        for (seq in activityNodes.filter { it.kind == UmlActivityNodeKind.SEQUENCE_NODE }) {
            val seqBpmn = umlIdToBpmnId[seq.id] ?: continue
            val order =
                seq.executableNodeIds
                    .take(UmlClause.MAX_SECTION_NODES)
                    .mapNotNull { umlIdToBpmnId[it] }
                    .filter { parentOf[it] == seqBpmn }
                    .distinct()
            for (i in 0 until order.size - 1) {
                val inner = flowsByContainer.getOrPut(seqBpmn) { mutableListOf() }
                if (inner.any { it.sourceRef == order[i] && it.targetRef == order[i + 1] }) continue
                flowCounter++
                val flow = SequenceFlow(id = "${scope.processId}_flow_$flowCounter", sourceRef = order[i], targetRef = order[i + 1])
                sequenceFlows += flow
                inner += flow
            }
        }

        // Populate incoming/outgoing lists on each flow node by scanning sequence flows
        val incomingFlows = sequenceFlows.groupBy { it.targetRef }.mapValues { it.value.map { f -> f.id } }
        val outgoingFlows = sequenceFlows.groupBy { it.sourceRef }.mapValues { it.value.map { f -> f.id } }

        val enrichedNodes =
            flowNodes.map { node ->
                val inc = incomingFlows[node.id] ?: emptyList()
                val out = outgoingFlows[node.id] ?: emptyList()
                when (node) {
                    is BpmnTask -> node.copy(incoming = inc, outgoing = out)
                    is BpmnSubProcess -> node.copy(incoming = inc, outgoing = out)
                    is BpmnEvent -> node.copy(incoming = inc, outgoing = out)
                    is BpmnGateway -> {
                        val dir =
                            when {
                                inc.size > 1 && out.size > 1 -> GatewayDirection.MIXED
                                out.size > 1 -> GatewayDirection.DIVERGING
                                inc.size > 1 -> GatewayDirection.CONVERGING
                                else -> node.direction
                            }
                        node.copy(incoming = inc, outgoing = out, direction = dir)
                    }
                    else -> node
                }
            }

        val lanes =
            planLanes(
                frames = activities,
                nodes = activityNodes,
                umlIdToBpmnId = umlIdToBpmnId,
                parentOf = parentOf,
                flowNodeIds = enrichedNodes.map { it.id },
                notes = notes,
            )
        noteRegions(frames = activities, nodes = activityNodes, diagram = diagram, flowEdgeIds = flowEdgeIds, notes = notes)
        noteDataStoresAndHandlers(frames = activities, nodes = activityNodes, notes = notes)
        // UML 2.5.1 16.12: the region becomes a sub-process; BPMN multi-instance is not mapped.
        for (region in activityNodes.filter { it.expansionMode != null }) {
            notes.add { "node '${noteName(region)}': expansion semantics (mode, expansion nodes) not mapped" }
        }

        // Nest the nodes into their sub-processes; the depth is bounded by the validation in containersOf.
        val childrenOf = enrichedNodes.groupBy { parentOf[it.id] }

        fun nest(node: BpmnFlowNode): BpmnFlowNode {
            if (node !is BpmnSubProcess) return node
            val children = childrenOf[node.id] ?: return node
            return node.copy(
                expanded = true,
                flowElements = children.map { it.id },
                flowElementNodes = children.map(::nest),
                innerSequenceFlows = flowsByContainer[node.id].orEmpty(),
            )
        }

        val metadata = mutableMapOf<String, KumlMetaValue>()
        if (droppedParameterFlows.isNotEmpty()) {
            metadata[META_DROPPED_PARAMETER_FLOWS] = KumlMetaValue.Text(droppedParameterFlows.joinToString("\n"))
        }
        if (scope.droppedCrossFrame.isNotEmpty()) {
            metadata[META_DROPPED_CROSS_FRAME_FLOWS] = KumlMetaValue.Text(scope.droppedCrossFrame.joinToString("\n"))
        }
        notes.text()?.let { metadata[META_CONVERSION_NOTES] = KumlMetaValue.Text(it) }
        val process =
            BpmnProcess(
                id = scope.processId,
                name = scope.processName,
                flowNodes = childrenOf[null].orEmpty().map(::nest),
                sequenceFlows = flowsByContainer[null].orEmpty(),
                dataAssociations = dataAssociations,
                ioSpecification =
                    if (dataInputs.isEmpty() && dataOutputs.isEmpty()) {
                        null
                    } else {
                        BpmnInputOutputSpecification(dataInputs = dataInputs, dataOutputs = dataOutputs)
                    },
                metadata = metadata,
            )
        return ScopeResult(process = process, lanes = lanes)
    }

    /**
     * UML child id -> UML id of its structured node, for the usable `parentNodeId`s only: the parent is a structured
     * action among [nodes] and the chain up to the top level is acyclic and at most
     * [UmlActivityNode.MAX_STRUCTURE_DEPTH] long. Every other node stays on the top level (noted).
     */
    private fun containersOf(
        nodes: List<UmlActivityNode>,
        notes: Notes,
    ): Map<String, String> {
        val containers = HashMap<String, UmlActivityNode>()
        for (node in nodes) if (node.canOwnChildren) containers[node.id] = node
        val parents = LinkedHashMap<String, String>()
        for (node in nodes) {
            if (node.isStructured && !node.canOwnChildren) {
                notes.add { "node '${noteName(node)}' is marked structured but is not an action; no sub-process" }
            }
            val parentId = node.parentNodeId ?: continue
            var current = containers[parentId]
            var depth = 0
            while (current != null && depth <= UmlActivityNode.MAX_STRUCTURE_DEPTH) {
                depth++
                current = current.parentNodeId?.let { containers[it] }
            }
            if (depth in 1..UmlActivityNode.MAX_STRUCTURE_DEPTH) {
                parents[node.id] = parentId
            } else {
                notes.add { "node '${noteName(node)}' has no usable structured parent node; placed on the top level" }
            }
        }
        return parents
    }

    /**
     * Lifts a flow to the direct children of the smallest sub-process that holds both ends. Returns (container or `null`
     * for the process, source, target), or `null` when lifting turns the flow into a loop (a sub-process and its content).
     */
    private fun liftFlow(
        sourceBpmn: String,
        targetBpmn: String,
        parentOf: Map<String, String>,
    ): Triple<String?, String, String>? {
        fun chain(id: String): List<String> = generateSequence(id) { parentOf[it] }.take(UmlActivityNode.MAX_STRUCTURE_DEPTH + 2).toList()

        val sourceChain = chain(sourceBpmn)
        val targetChain = chain(targetBpmn)
        val sourceAncestors = sourceChain.drop(1).toSet()
        val container = targetChain.drop(1).firstOrNull { it in sourceAncestors }

        fun childOfContainer(chain: List<String>): String = if (container == null) chain.last() else chain[chain.indexOf(container) - 1]
        val from = childOfContainer(sourceChain)
        val to = childOfContainer(targetChain)
        if (from == to && (from != sourceBpmn || to != targetBpmn)) return null
        return Triple(container, from, to)
    }

    /**
     * UML-0092: the lanes of one process from the partitions of its frames. A top-level flow node is in the lane of its
     * first known partition; a partition becomes a lane only when it has such a node.
     */
    private fun planLanes(
        frames: List<UmlActivity>,
        nodes: List<UmlActivityNode>,
        umlIdToBpmnId: Map<String, String>,
        parentOf: Map<String, String>,
        flowNodeIds: List<String>,
        notes: Notes,
    ): List<LaneSpec> {
        val partitions = LinkedHashMap<String, UmlActivityPartition>()
        // UML-0090: partition ID -> name of its lane, the names of its super partitions first.
        val laneNames = HashMap<String, String>()
        var nestedFrame: UmlActivity? = null
        for (frame in frames) {
            if (frame.partitions.size > UmlActivity.MAX_PARTITIONS) {
                notes.add {
                    "activity '${clip(text = frame.name.ifBlank { frame.id }, max = MAX_NOTE_NAME_CHARS)}' has more than " +
                        "${UmlActivity.MAX_PARTITIONS} partitions; the further ones are ignored"
                }
            }
            val tree = ActivityPartitionTree.of(frame.partitions)
            noteLostPartitionProperties(frame = frame, partitions = tree.preorder, notes = notes)
            if (tree.isNested && nestedFrame == null) nestedFrame = frame
            for (partition in tree.preorder) {
                if (partitions.putIfAbsent(partition.id, partition) == null) {
                    laneNames[partition.id] = tree.path(partition.id).joinToString(" / ") { it.name.ifBlank { it.id } }
                }
            }
        }
        if (partitions.isEmpty()) return emptyList()
        val order = partitions.keys.withIndex().associate { (index, id) -> id to index }

        fun partitionName(id: String): String = clip(text = laneNames.getValue(id), max = MAX_NOTE_NAME_CHARS)

        // BPMN id -> partition id of its lane.
        val primaryOf = HashMap<String, String>()
        for (node in nodes) {
            if (node.partitionIds.isEmpty()) continue
            val known =
                node.partitionIds
                    .take(UmlActivityNode.MAX_PARTITIONS_PER_NODE)
                    .filter { it in partitions }
                    .distinct()
            val bpmnId = umlIdToBpmnId[node.id]
            if (bpmnId == null) {
                if (known.isNotEmpty() && node.kind == UmlActivityNodeKind.ACTIVITY_PARAMETER) {
                    notes.add { "parameter node '${noteName(node)}' cannot be a member of a lane" }
                }
                continue
            }
            if (node.partitionIds.size > UmlActivityNode.MAX_PARTITIONS_PER_NODE) {
                notes.add {
                    "node '${noteName(node)}' is in more than ${UmlActivityNode.MAX_PARTITIONS_PER_NODE} partitions; " +
                        "the further ones are ignored"
                }
            }
            val primary = known.firstOrNull() ?: continue
            if (known.size > 1) {
                notes.add {
                    "node '${noteName(node)}' is in several partitions; only lane '${partitionName(primary)}' is used " +
                        "(also: ${known.drop(1).joinToString { partitionName(it) }})"
                }
            }
            val other = primaryOf[bpmnId]
            if (other == null) {
                primaryOf[bpmnId] = primary
            } else if (other != primary) {
                // The two halves of a mixed gateway are one BPMN node.
                val winner = if (order.getValue(primary) < order.getValue(other)) primary else other
                primaryOf[bpmnId] = winner
                notes.add {
                    "gateway '${noteName(node)}' is split over two partitions; only lane '${partitionName(winner)}' is used"
                }
            }
        }

        // BPMN lanes hold top-level nodes; an inner node is where its outermost sub-process is.
        for (node in nodes) {
            val bpmnId = umlIdToBpmnId[node.id] ?: continue
            var outermost = parentOf[bpmnId] ?: continue
            var steps = 0
            while (steps++ <= UmlActivityNode.MAX_STRUCTURE_DEPTH) outermost = parentOf[outermost] ?: break
            val own = primaryOf[bpmnId] ?: continue
            if (primaryOf[outermost] != own) {
                notes.add {
                    "node '${noteName(node)}' is in partition '${partitionName(own)}' but inside a sub-process of " +
                        "another or no lane; not representable"
                }
            }
        }

        val members = HashMap<String, MutableList<String>>()
        for (id in flowNodeIds) {
            if (id in parentOf) continue
            val partitionId = primaryOf[id] ?: continue
            members.getOrPut(partitionId) { mutableListOf() } += id
        }
        val used = partitions.keys.filter { it in members }
        if (used.size > UmlActivity.MAX_PARTITIONS) {
            notes.add {
                "${used.size - UmlActivity.MAX_PARTITIONS} lane(s) dropped (more than ${UmlActivity.MAX_PARTITIONS}); " +
                    "their nodes have no lane"
            }
        }
        val nested = nestedFrame
        if (nested != null && used.isNotEmpty()) {
            notes.add {
                "sub-partitions of activity '${clip(text = nested.name.ifBlank { nested.id }, max = MAX_NOTE_NAME_CHARS)}' " +
                    "mapped as flat lanes with path names"
            }
        }
        return used.take(UmlActivity.MAX_PARTITIONS).map { id ->
            val fullName = laneNames.getValue(id)
            val name = clip(text = fullName, max = UmlActivityPartition.MAX_NAME_CHARS)
            if (name.length < fullName.length) {
                notes.add {
                    "name of partition '${clip(text = id, max = MAX_NOTE_NAME_CHARS)}' shortened to " +
                        "${UmlActivityPartition.MAX_NAME_CHARS} characters"
                }
            }
            LaneSpec(name = name, refs = members.getValue(id))
        }
    }

    /** UML-0090: a BPMN lane has a name and members only; one note per activity for the properties that are lost. */
    private fun noteLostPartitionProperties(
        frame: UmlActivity,
        partitions: List<UmlActivityPartition>,
        notes: Notes,
    ) {
        val lost =
            listOfNotNull(
                "isExternal".takeIf { partitions.any { it.isExternal } },
                "isDimension".takeIf { partitions.any { it.isDimension } },
                "represents".takeIf { partitions.any { it.representsId != null } },
                "edge".takeIf { partitions.any { it.edgeIds.isNotEmpty() } },
            )
        if (lost.isEmpty()) return
        notes.add {
            "activity '${clip(text = frame.name.ifBlank { frame.id }, max = MAX_NOTE_NAME_CHARS)}': partition properties " +
                "not mapped to BPMN (${lost.joinToString()})"
        }
    }

    /** The first [MAX_LISTED_REGION_ITEMS] texts of a region note and how many there are in total. */
    private class Listed {
        private val shown = mutableListOf<String>()
        var total = 0
            private set

        fun add(text: () -> String) {
            if (shown.size < MAX_LISTED_REGION_ITEMS) shown += text()
            total++
        }

        fun text(): String {
            val more = total - shown.size
            return shown.joinToString() + if (more > 0) " and $more more" else ""
        }
    }

    /**
     * Wave D1: a data store node becomes a plain task (no `dataStoreReference`), and an exception handler is not exported
     * (no boundary event with an error definition is derived). One note each, with at most [MAX_LISTED_REGION_ITEMS] names.
     */
    private fun noteDataStoresAndHandlers(
        frames: List<UmlActivity>,
        nodes: List<UmlActivityNode>,
        notes: Notes,
    ) {
        val stores = Listed()
        for (node in nodes) if (node.kind == UmlActivityNodeKind.DATA_STORE) stores.add { "'${noteName(node)}'" }
        if (stores.total > 0) notes.add { "data store node(s) ${stores.text()} written as tasks (no dataStoreReference)" }
        val handlers = frames.sumOf { it.exceptionHandlers.size }
        if (handlers > 0) notes.add { "$handlers exception handler(s) not written (no boundary error event is derived)" }
    }

    /**
     * UML-0090: interruptible regions have no BPMN counterpart. At most two notes each: the region with its members, and
     * its interrupting edges, split into those that a sequence flow stands for ([flowEdgeIds]) and those that none does.
     */
    private fun noteRegions(
        frames: List<UmlActivity>,
        nodes: List<UmlActivityNode>,
        diagram: KumlDiagram,
        flowEdgeIds: Set<String>,
        notes: Notes,
    ) {
        if (frames.all { it.regions.isEmpty() }) return
        // Built once, so that no interrupting edge needs a search.
        val edgesById = HashMap<String, UmlActivityEdge>()
        val nodeById = HashMap<String, UmlActivityNode>()
        for (element in diagram.elements) {
            if (element is UmlActivityEdge) edgesById.putIfAbsent(element.id, element)
            if (element is UmlActivityNode) nodeById.putIfAbsent(element.id, element)
        }
        val members = HashMap<String, Listed>()
        for (node in nodes) {
            for (regionId in node.regionIds.take(UmlActivityNode.MAX_REGIONS_PER_NODE).distinct()) {
                members.getOrPut(regionId) { Listed() }.add { "'${noteName(node)}'" }
            }
        }
        for (frame in frames) {
            if (frame.regions.size > UmlActivity.MAX_REGIONS) {
                notes.add {
                    "activity '${clip(text = frame.name.ifBlank { frame.id }, max = MAX_NOTE_NAME_CHARS)}' has more than " +
                        "${UmlActivity.MAX_REGIONS} interruptible regions; the further ones are not listed"
                }
            }
            for (region in frame.regions.take(UmlActivity.MAX_REGIONS)) {
                val regionName = clip(text = region.name.ifBlank { region.id }, max = MAX_NOTE_NAME_CHARS)
                val inRegion = members[region.id]
                notes.add {
                    "interruptible region '$regionName' (${inRegion?.total ?: 0} node(s)) not exported; BPMN cancels only " +
                        "one activity through a boundary event with a trigger, and no boundary event is derived from the region" +
                        inRegion?.let { "; members: ${it.text()}" }.orEmpty()
                }
                if (region.interruptingEdgeIds.isEmpty()) continue
                val written = Listed()
                val missing = Listed()
                for (edgeId in region.interruptingEdgeIds.take(UmlInterruptibleRegion.MAX_INTERRUPTING_EDGES).distinct()) {
                    val edge = edgesById[edgeId]
                    val text = {
                        edge?.let { flowNoteText(edge = it, nodeById = nodeById) }
                            ?: "'${clip(text = edgeId, max = MAX_NOTE_NAME_CHARS)}'"
                    }
                    if (edgeId in flowEdgeIds) written.add(text) else missing.add(text)
                }
                notes.add {
                    val head = "interrupting edge(s) of region '$regionName' "
                    val tail =
                        if (region.interruptingEdgeIds.size > UmlInterruptibleRegion.MAX_INTERRUPTING_EDGES) {
                            "; only the first ${UmlInterruptibleRegion.MAX_INTERRUPTING_EDGES} edges are checked"
                        } else {
                            ""
                        }
                    val body =
                        when {
                            written.total == 0 -> "not written as a sequence flow: ${missing.text()}"
                            else ->
                                "written as plain sequence flows, they cancel nothing: ${written.text()}" +
                                    if (missing.total == 0) "" else "; not written as a sequence flow: ${missing.text()}"
                        }
                    head + body + tail
                }
            }
        }
    }

    private fun noteName(node: UmlActivityNode): String = clip(text = node.name.ifBlank { node.id }, max = MAX_NOTE_NAME_CHARS)

    private fun flowNoteText(
        edge: UmlActivityEdge,
        nodeById: Map<String, UmlActivityNode>,
    ): String {
        fun end(id: String): String = nodeById[id]?.let(::noteName) ?: clip(text = id, max = MAX_NOTE_NAME_CHARS)
        return "'${end(edge.sourceId)}' -> '${end(edge.targetId)}'"
    }

    /** At most [max] characters of [text]; a surrogate pair is not cut in half. */
    private fun clip(
        text: String,
        max: Int,
    ): String =
        when {
            text.length <= max -> text
            text[max - 1].isHighSurrogate() -> text.substring(0, max - 1)
            else -> text.substring(0, max)
        }

    /** A node as text for a dropped flow: its name (else its id) on one line. */
    private fun flowEndText(
        node: UmlActivityNode?,
        id: String,
    ): String =
        (node?.name?.takeIf { it.isNotBlank() } ?: id)
            .map {
                if (it.isISOControl() ||
                    it == '\u2028' ||
                    it == '\u2029'
                ) {
                    ' '
                } else {
                    it
                }
            }.joinToString("")
}
