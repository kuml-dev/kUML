package dev.kuml.transform.bpmnuml

import dev.kuml.bpmn.model.BpmnCallActivity
import dev.kuml.bpmn.model.BpmnCollaboration
import dev.kuml.bpmn.model.BpmnDataInput
import dev.kuml.bpmn.model.BpmnDataOutput
import dev.kuml.bpmn.model.BpmnEvent
import dev.kuml.bpmn.model.BpmnGateway
import dev.kuml.bpmn.model.BpmnInputOutputSpecification
import dev.kuml.bpmn.model.BpmnModel
import dev.kuml.bpmn.model.BpmnParticipant
import dev.kuml.bpmn.model.BpmnProcess
import dev.kuml.bpmn.model.BpmnTask
import dev.kuml.bpmn.model.DataAssociation
import dev.kuml.bpmn.model.EventBehaviour
import dev.kuml.bpmn.model.EventDefinition
import dev.kuml.bpmn.model.EventPosition
import dev.kuml.bpmn.model.GatewayDirection
import dev.kuml.bpmn.model.GatewayType
import dev.kuml.bpmn.model.SequenceFlow
import dev.kuml.core.model.DiagramType
import dev.kuml.core.model.KumlDiagram
import dev.kuml.core.model.KumlMetaValue
import dev.kuml.uml.ActivityFrames
import dev.kuml.uml.ParameterDirection
import dev.kuml.uml.UmlActivity
import dev.kuml.uml.UmlActivityEdge
import dev.kuml.uml.UmlActivityNode
import dev.kuml.uml.UmlActivityNodeKind
import dev.kuml.uml.UmlParameter
import dev.kuml.uml.UmlParameterNodeRole
import dev.kuml.uml.effectiveParameterRole

/**
 * Reverse mapping from a [KumlDiagram] (type = ACTIVITY) back to a [BpmnProcess].
 *
 * Mapping rules:
 * - [UmlActivityNodeKind.ACTION] → [BpmnTask]
 * - [UmlActivityNodeKind.INITIAL] → [BpmnEvent] (START, CATCHING)
 * - [UmlActivityNodeKind.ACTIVITY_FINAL] / [UmlActivityNodeKind.FLOW_FINAL] → [BpmnEvent] (END, THROWING)
 * - [UmlActivityNodeKind.DECISION] → [BpmnGateway] (EXCLUSIVE, DIVERGING)
 * - [UmlActivityNodeKind.MERGE] → [BpmnGateway] (EXCLUSIVE, CONVERGING)
 * - [UmlActivityNodeKind.FORK] → [BpmnGateway] (PARALLEL, DIVERGING)
 * - [UmlActivityNodeKind.JOIN] → [BpmnGateway] (PARALLEL, CONVERGING)
 * - [UmlActivityNodeKind.OBJECT] → [BpmnTask] (best-effort; a data object cannot be the end of a sequence flow)
 * - [UmlActivityNodeKind.ACTIVITY_PARAMETER] → like OBJECT when the diagram has no [UmlActivity];
 *   otherwise (UML-0088) a `dataInput` / `dataOutput` in the `ioSpecification` of the process per parameter (an
 *   `INOUT` parameter gives both) plus a [DataAssociation] to each neighbouring action (input: data input → task,
 *   output: task → data output); a flow from a parameter to anything but an action is not exported and listed in the
 *   process metadata `"uml.droppedParameterFlows"`.
 * - Each top-level activity frame becomes its own [BpmnProcess] (see [mapModel]; two or more frames are joined by a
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

    private const val MAX_DROPPED_FLOW_LINES = 100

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
        )
    }

    /**
     * Maps the given diagram to a [BpmnModel] (UML-0088): without activity frames one process (as [map]); with frames
     * one process per top-level frame, joined by a collaboration (without message flows) from two frames on.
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
            processes +=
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
            participants +=
                BpmnParticipant(
                    id = "${diagram.id}_pool_${processId.removePrefix("${diagram.id}_")}",
                    name = processName,
                    processRef = processId,
                )
        }
        val collaborations =
            if (single) {
                emptyList()
            } else {
                listOf(BpmnCollaboration(id = "${diagram.id}_collaboration", name = diagram.name, participants = participants))
            }
        return BpmnModel(name = diagram.name, processes = processes, collaborations = collaborations)
    }

    private fun mapScope(
        diagram: KumlDiagram,
        scope: Scope,
    ): BpmnProcess {
        val activityNodes = scope.nodes
        val activityEdges = scope.edges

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
                if (converge != null && diverge != null) {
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
                    val bpmnId = nextId("task")
                    flowNodes += BpmnTask(id = bpmnId, name = node.name.takeIf { it.isNotBlank() })
                    umlIdToBpmnId[node.id] = bpmnId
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
                UmlActivityNodeKind.OBJECT, UmlActivityNodeKind.ACTIVITY_PARAMETER -> {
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

        val sequenceFlows = mutableListOf<SequenceFlow>()
        val dataAssociations = mutableListOf<DataAssociation>()
        val droppedParameterFlows = mutableListOf<String>()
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

            flowCounter++
            sequenceFlows +=
                SequenceFlow(
                    id = "${scope.processId}_flow_$flowCounter",
                    sourceRef = srcBpmnId,
                    targetRef = tgtBpmnId,
                    conditionExpression = edge.guard,
                )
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

        val metadata = mutableMapOf<String, KumlMetaValue>()
        if (droppedParameterFlows.isNotEmpty()) {
            metadata[META_DROPPED_PARAMETER_FLOWS] = KumlMetaValue.Text(droppedParameterFlows.joinToString("\n"))
        }
        if (scope.droppedCrossFrame.isNotEmpty()) {
            metadata[META_DROPPED_CROSS_FRAME_FLOWS] = KumlMetaValue.Text(scope.droppedCrossFrame.joinToString("\n"))
        }
        return BpmnProcess(
            id = scope.processId,
            name = scope.processName,
            flowNodes = enrichedNodes,
            sequenceFlows = sequenceFlows,
            dataAssociations = dataAssociations,
            ioSpecification =
                if (dataInputs.isEmpty() && dataOutputs.isEmpty()) {
                    null
                } else {
                    BpmnInputOutputSpecification(dataInputs = dataInputs, dataOutputs = dataOutputs)
                },
            metadata = metadata,
        )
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
