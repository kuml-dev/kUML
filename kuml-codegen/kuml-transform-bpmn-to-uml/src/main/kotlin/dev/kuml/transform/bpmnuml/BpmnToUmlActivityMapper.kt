package dev.kuml.transform.bpmnuml

import dev.kuml.bpmn.model.BpmnEvent
import dev.kuml.bpmn.model.BpmnGateway
import dev.kuml.bpmn.model.BpmnLane
import dev.kuml.bpmn.model.BpmnProcess
import dev.kuml.bpmn.model.BpmnTask
import dev.kuml.bpmn.model.EventDefinition
import dev.kuml.bpmn.model.EventPosition
import dev.kuml.bpmn.model.GatewayType
import dev.kuml.bpmn.model.SequenceFlow
import dev.kuml.core.model.KumlMetaValue
import dev.kuml.uml.Multiplicity
import dev.kuml.uml.ParameterDirection
import dev.kuml.uml.UmlActivity
import dev.kuml.uml.UmlActivityEdge
import dev.kuml.uml.UmlActivityNode
import dev.kuml.uml.UmlActivityNodeKind
import dev.kuml.uml.UmlParameter
import dev.kuml.uml.UmlParameterNodeRole
import dev.kuml.uml.UmlTypeRef

/**
 * Pure mapping logic from a [BpmnProcess] to a [UmlActivityModel].
 *
 * Mapping rules:
 * - [BpmnTask] → [UmlActivityNodeKind.ACTION]
 * - [BpmnEvent] (START) → [UmlActivityNodeKind.INITIAL]
 * - [BpmnEvent] (END, definition = TERMINATE or NONE) → [UmlActivityNodeKind.ACTIVITY_FINAL]
 *   A TERMINATE end event terminates the whole activity; a plain (NONE) end event also
 *   maps to ACTIVITY_FINAL because it consumes the token at the process level.
 * - [BpmnEvent] (END, definition = MESSAGE / SIGNAL / ERROR / ESCALATION / COMPENSATION /
 *   CONDITIONAL / CANCEL / MULTIPLE / PARALLEL_MULTIPLE / LINK) → [UmlActivityNodeKind.FLOW_FINAL]
 *   These end event types terminate a single flow token (not the whole activity), which is
 *   the UML semantics of FlowFinalNode (circle with X).
 * - [BpmnEvent] (INTERMEDIATE) → [UmlActivityNodeKind.ACTION]
 *   The UML Activity metamodel has no equivalent for intermediate catching/throwing events.
 *   They are mapped to ACTION (the closest structural approximation) and tagged with
 *   metadata `"bpmn.eventPosition" = "INTERMEDIATE"` and `"bpmn.eventDefinition" = <def>`
 *   so downstream tools can recognise and re-specialise them if needed.
 * - [BpmnGateway] (EXCLUSIVE / INCLUSIVE), diverging → [UmlActivityNodeKind.DECISION]
 * - [BpmnGateway] (EXCLUSIVE / INCLUSIVE), converging → [UmlActivityNodeKind.MERGE]
 * - [BpmnGateway] (PARALLEL), diverging → [UmlActivityNodeKind.FORK]
 * - [BpmnGateway] (PARALLEL), converging → [UmlActivityNodeKind.JOIN]
 * - Mixed gateways (incoming > 1 AND outgoing > 1) are split into two UML nodes
 *   (MERGE/JOIN → DECISION/FORK) sharing the same `bpmn.sourceId` metadata so the
 *   reverse mapper can collapse them losslessly.
 * - [SequenceFlow] → [UmlActivityEdge] with [SequenceFlow.conditionExpression] as guard.
 *
 * UML-0088: a process with data (an `ioSpecification` or data objects) gets one synthetic [UmlActivity] frame
 * (`<process id>_activity`) that owns all nodes. Each `dataInput` becomes an `IN` parameter, each `dataOutput` an
 * `OUT` parameter; an input and an output with the same name and collection flag merge into one `INOUT` parameter with
 * two nodes. Data objects of a foreign process without `ioSpecification` become parameters whose direction follows
 * their associations (only source: `IN`, only target: `OUT`, both: `INOUT`, none: `IN`). Data stores are left out.
 * The type is not known and is written as `Object`. At most [UmlActivity.MAX_PARAMETERS] parameters are taken. A data
 * association between a data element and a mapped action becomes an object flow to or from the parameter node.
 *
 * Lane membership (from BpmnCollaboration / BpmnLane) is best-effort only: the
 * lane name is recorded in node metadata under the key `"uml.partition"` and
 * emitted as a comment in the generated script. No partition node is created
 * because the kUML UML Activity metamodel has no PARTITION node kind.
 * To supply lane information, use [map(BpmnProcess, List<BpmnLane>)].
 */
internal object BpmnToUmlActivityMapper {
    private const val META_BPMN_SOURCE_ID = "bpmn.sourceId"
    private const val META_BPMN_EVENT_POSITION = "bpmn.eventPosition"
    private const val META_BPMN_EVENT_DEFINITION = "bpmn.eventDefinition"
    private const val META_UML_PARTITION = "uml.partition"

    /**
     * Maps a [BpmnProcess] to a [UmlActivityModel] without lane information.
     *
     * Equivalent to `map(process, emptyList())`.
     */
    fun map(process: BpmnProcess): UmlActivityModel = map(process = process, lanes = emptyList())

    /**
     * Maps a [BpmnProcess] to a [UmlActivityModel], enriching mapped nodes with
     * lane membership metadata when [lanes] is non-empty.
     *
     * Each flow node ID found in a [BpmnLane.flowNodeRefs] list is annotated with
     * `"uml.partition" = <lane name>` in the resulting [UmlActivityNode.metadata].
     * Nested child lanes are also walked recursively — the innermost lane name wins
     * when a node appears in multiple nesting levels.
     *
     * No structural partition node is emitted because the kUML UML Activity metamodel
     * has no PARTITION node kind.
     *
     * @param process The BPMN process to transform.
     * @param lanes   All lanes from the enclosing [dev.kuml.bpmn.model.BpmnParticipant]
     *                (or an empty list for a flat process without lanes).
     */
    fun map(
        process: BpmnProcess,
        lanes: List<BpmnLane>,
    ): UmlActivityModel {
        // Build nodeId → lane name index (innermost lane wins on overlap)
        val laneIndex = buildLaneIndex(lanes)

        val nodes = mutableListOf<UmlActivityNode>()
        val edges = mutableListOf<UmlActivityEdge>()

        // id → list of incoming/outgoing flow ids — computed from sequenceFlows directly
        val incomingCount = mutableMapOf<String, Int>()
        val outgoingCount = mutableMapOf<String, Int>()
        for (flow in process.sequenceFlows) {
            outgoingCount[flow.sourceRef] = (outgoingCount[flow.sourceRef] ?: 0) + 1
            incomingCount[flow.targetRef] = (incomingCount[flow.targetRef] ?: 0) + 1
        }

        // Maps original BPMN node id to UML node id(s) produced for it.
        // Simple nodes: 1-to-1; MIXED gateways: 1-to-2 (merge/join id, then decision/fork id).
        val bpmnIdToUmlIds = mutableMapOf<String, List<String>>() // sourceId -> [node1Id, (node2Id)?]

        var edgeCounter = 0

        for (node in process.flowNodes) {
            when (node) {
                is BpmnTask -> {
                    val meta = buildBaseMeta(nodeId = node.id, laneIndex = laneIndex)
                    val umlNode =
                        UmlActivityNode(
                            id = node.id,
                            name = node.name ?: node.id,
                            kind = UmlActivityNodeKind.ACTION,
                            metadata = meta,
                        )
                    nodes += umlNode
                    bpmnIdToUmlIds[node.id] = listOf(node.id)
                }

                is BpmnEvent -> {
                    val (kind, extraMeta) = mapEventKind(position = node.position, definition = node.definition)
                    val meta = buildBaseMeta(nodeId = node.id, laneIndex = laneIndex) + extraMeta
                    val umlNode =
                        UmlActivityNode(
                            id = node.id,
                            name = node.name ?: "",
                            kind = kind,
                            metadata = meta,
                        )
                    nodes += umlNode
                    bpmnIdToUmlIds[node.id] = listOf(node.id)
                }

                is BpmnGateway -> {
                    val inc = incomingCount[node.id] ?: 0
                    val out = outgoingCount[node.id] ?: 0
                    val isMixed = inc > 1 && out > 1

                    if (isMixed) {
                        // Split into two nodes: (MERGE or JOIN) → (DECISION or FORK)
                        val (convergeKind, divergeKind) =
                            when (node.gatewayType) {
                                GatewayType.PARALLEL -> UmlActivityNodeKind.JOIN to UmlActivityNodeKind.FORK
                                else -> UmlActivityNodeKind.MERGE to UmlActivityNodeKind.DECISION
                            }
                        val mergeId = "${node.id}_merge"
                        val decisionId = "${node.id}_decision"
                        val inclusiveMeta =
                            buildGatewayMeta(nodeId = node.id, gatewayType = node.gatewayType, laneIndex = laneIndex)

                        nodes +=
                            UmlActivityNode(
                                id = mergeId,
                                name = node.name ?: "",
                                kind = convergeKind,
                                metadata = inclusiveMeta,
                            )
                        nodes +=
                            UmlActivityNode(
                                id = decisionId,
                                name = node.name ?: "",
                                kind = divergeKind,
                                metadata = inclusiveMeta,
                            )
                        // Internal synthetic edge between the two split nodes
                        edgeCounter++
                        edges +=
                            UmlActivityEdge(
                                id = "${node.id}_internal_$edgeCounter",
                                sourceId = mergeId,
                                targetId = decisionId,
                            )
                        bpmnIdToUmlIds[node.id] = listOf(mergeId, decisionId)
                    } else {
                        // Single node
                        val kind =
                            when (node.gatewayType) {
                                GatewayType.PARALLEL ->
                                    if (out > 1) UmlActivityNodeKind.FORK else UmlActivityNodeKind.JOIN

                                else ->
                                    if (out > 1) UmlActivityNodeKind.DECISION else UmlActivityNodeKind.MERGE
                            }
                        val meta = buildGatewayMeta(nodeId = node.id, gatewayType = node.gatewayType, laneIndex = laneIndex)
                        nodes +=
                            UmlActivityNode(
                                id = node.id,
                                name = node.name ?: "",
                                kind = kind,
                                metadata = meta,
                            )
                        bpmnIdToUmlIds[node.id] = listOf(node.id)
                    }
                }

                else -> {
                    // BpmnSubProcess, BpmnCallActivity — map as ACTION (best-effort). A call activity is deliberately not mapped to
                    // CALL_BEHAVIOR (UML-0083): calledElement is a process ID, not the ID of a UML activity of this model.
                    val meta = buildBaseMeta(nodeId = node.id, laneIndex = laneIndex)
                    val umlNode =
                        UmlActivityNode(
                            id = node.id,
                            name = node.name ?: node.id,
                            kind = UmlActivityNodeKind.ACTION,
                            metadata = meta,
                        )
                    nodes += umlNode
                    bpmnIdToUmlIds[node.id] = listOf(node.id)
                }
            }
        }

        // Map sequence flows → UML activity edges.
        // For MIXED gateways: incoming flows → merge/join node; outgoing flows → decision/fork node.
        for (flow in process.sequenceFlows) {
            val sourceIds = bpmnIdToUmlIds[flow.sourceRef] ?: continue
            val targetIds = bpmnIdToUmlIds[flow.targetRef] ?: continue

            // sourceId: for MIXED gateways pick the LAST node (decision/fork = diverging)
            val sourceUmlId = sourceIds.last()
            // targetId: for MIXED gateways pick the FIRST node (merge/join = converging)
            val targetUmlId = targetIds.first()

            edgeCounter++
            edges +=
                UmlActivityEdge(
                    id = "${flow.id}_e$edgeCounter",
                    sourceId = sourceUmlId,
                    targetId = targetUmlId,
                    guard = flow.conditionExpression,
                    metadata = mapOf(META_BPMN_SOURCE_ID to KumlMetaValue.Text(flow.id)),
                )
        }

        val diagramName = process.name ?: process.id
        val frame = mapDataFrame(process = process, nodes = nodes, edges = edges, edgeCounter = edgeCounter)
        if (frame != null) return frame.copy(name = diagramName)
        return UmlActivityModel(name = diagramName, nodes = nodes, edges = edges)
    }

    private class ParameterCandidate(
        val name: String,
        val collection: Boolean,
        val direction: ParameterDirection,
        val inputDataId: String?,
        val outputDataId: String?,
    )

    /** UML-0088: the synthetic activity frame with parameters for the data of [process]; `null` when it has no data. */
    private fun mapDataFrame(
        process: BpmnProcess,
        nodes: List<UmlActivityNode>,
        edges: List<UmlActivityEdge>,
        edgeCounter: Int,
    ): UmlActivityModel? {
        val io = process.ioSpecification
        if (io == null && process.dataObjects.isEmpty()) return null
        val candidates = mutableListOf<ParameterCandidate>()
        if (io != null) {
            val outputs = io.dataOutputs.toMutableList()
            for (input in io.dataInputs) {
                val partner =
                    input.name?.takeIf { it.isNotBlank() }?.let { n ->
                        outputs.firstOrNull { it.name == n && it.collection == input.collection }
                    }
                if (partner != null) {
                    outputs.remove(partner)
                    candidates +=
                        ParameterCandidate(
                            name = input.name.orEmpty(),
                            collection = input.collection,
                            direction = ParameterDirection.INOUT,
                            inputDataId = input.id,
                            outputDataId = partner.id,
                        )
                } else {
                    candidates +=
                        ParameterCandidate(
                            name = input.name.orEmpty(),
                            collection = input.collection,
                            direction = ParameterDirection.IN,
                            inputDataId = input.id,
                            outputDataId = null,
                        )
                }
            }
            for (output in outputs) {
                candidates +=
                    ParameterCandidate(
                        name = output.name.orEmpty(),
                        collection = output.collection,
                        direction = ParameterDirection.OUT,
                        inputDataId = null,
                        outputDataId = output.id,
                    )
            }
        }
        for (data in process.dataObjects) {
            val asSource = process.dataAssociations.any { it.sourceRef == data.id }
            val asTarget = process.dataAssociations.any { it.targetRef == data.id }
            val direction =
                when {
                    asSource && asTarget -> ParameterDirection.INOUT
                    asTarget -> ParameterDirection.OUT
                    else -> ParameterDirection.IN
                }
            candidates +=
                ParameterCandidate(
                    name = data.name.orEmpty(),
                    collection = data.collection,
                    direction = direction,
                    inputDataId = data.id.takeIf { direction != ParameterDirection.OUT },
                    outputDataId = data.id.takeIf { direction == ParameterDirection.OUT || direction == ParameterDirection.INOUT },
                )
        }
        val frameId = "${process.id}_activity"
        val parameters = mutableListOf<UmlParameter>()
        val parameterNodes = mutableListOf<UmlActivityNode>()
        val inputNodeByData = mutableMapOf<String, String>()
        val outputNodeByData = mutableMapOf<String, String>()
        for ((index, c) in candidates.take(UmlActivity.MAX_PARAMETERS).withIndex()) {
            val name = c.name.ifBlank { "data" }
            val parameter =
                UmlParameter(
                    id = "$frameId.${index + 1}-$name",
                    name = name,
                    type = UmlTypeRef(name = "Object"),
                    direction = c.direction,
                    multiplicity = if (c.collection) Multiplicity(lower = 0, upper = null) else Multiplicity(),
                )
            parameters += parameter
            c.inputDataId?.let { dataId ->
                val node =
                    parameterNode(parameter = parameter, id = "${parameter.id}_in", role = UmlParameterNodeRole.INPUT, dataId = dataId)
                parameterNodes += node
                inputNodeByData.putIfAbsent(dataId, node.id)
            }
            c.outputDataId?.let { dataId ->
                val node =
                    parameterNode(parameter = parameter, id = "${parameter.id}_out", role = UmlParameterNodeRole.OUTPUT, dataId = dataId)
                parameterNodes += node
                outputNodeByData.putIfAbsent(dataId, node.id)
            }
        }
        val actionIds = nodes.filter { it.kind == UmlActivityNodeKind.ACTION }.map { it.id }.toSet()
        val flowEdges = mutableListOf<UmlActivityEdge>()
        var counter = edgeCounter
        for (assoc in process.dataAssociations) {
            val inputNode = inputNodeByData[assoc.sourceRef]
            val outputNode = outputNodeByData[assoc.targetRef]
            val (source, target) =
                when {
                    inputNode != null && assoc.targetRef in actionIds -> inputNode to assoc.targetRef
                    outputNode != null && assoc.sourceRef in actionIds -> assoc.sourceRef to outputNode
                    else -> continue
                }
            counter++
            flowEdges +=
                UmlActivityEdge(
                    id = "${assoc.id}_e$counter",
                    sourceId = source,
                    targetId = target,
                    isObjectFlow = true,
                    metadata = mapOf(META_BPMN_SOURCE_ID to KumlMetaValue.Text(assoc.id)),
                )
        }
        val owned = nodes.map { it.copy(ownerActivityId = frameId) }
        return UmlActivityModel(
            name = process.name ?: process.id,
            nodes = owned + parameterNodes,
            edges = edges + flowEdges,
            activities = listOf(UmlActivity(id = frameId, name = process.name ?: process.id, parameters = parameters)),
        )
    }

    private fun parameterNode(
        parameter: UmlParameter,
        id: String,
        role: UmlParameterNodeRole,
        dataId: String,
    ): UmlActivityNode =
        UmlActivityNode(
            id = id,
            name = parameter.name,
            kind = UmlActivityNodeKind.ACTIVITY_PARAMETER,
            parameterId = parameter.id,
            parameterRole = role,
            metadata = mapOf(META_BPMN_SOURCE_ID to KumlMetaValue.Text(dataId)),
        )

    /**
     * Maps a BPMN event position and definition to a UML activity node kind plus
     * any additional metadata entries needed to preserve BPMN semantics.
     *
     * - START → INITIAL (no extra metadata)
     * - END + TERMINATE or NONE → ACTIVITY_FINAL (no extra metadata)
     * - END + any other definition → FLOW_FINAL (no extra metadata)
     * - INTERMEDIATE → ACTION + `bpmn.eventPosition` + `bpmn.eventDefinition` metadata
     */
    private fun mapEventKind(
        position: EventPosition,
        definition: EventDefinition,
    ): Pair<UmlActivityNodeKind, Map<String, KumlMetaValue>> =
        when (position) {
            EventPosition.START -> UmlActivityNodeKind.INITIAL to emptyMap()
            EventPosition.END ->
                // TERMINATE and NONE end events consume the whole activity → ActivityFinalNode.
                // All other typed end events (Message, Signal, Error, Escalation, etc.) terminate
                // only the current token → FlowFinalNode (circle with X).
                if (definition == EventDefinition.TERMINATE || definition == EventDefinition.NONE) {
                    UmlActivityNodeKind.ACTIVITY_FINAL to emptyMap()
                } else {
                    // Record the original BPMN definition so the reverse mapper can restore it
                    // and preserve the round-trip guarantee for typed end events.
                    UmlActivityNodeKind.FLOW_FINAL to
                        mapOf(
                            META_BPMN_EVENT_DEFINITION to KumlMetaValue.Text(definition.name),
                        )
                }

            EventPosition.INTERMEDIATE ->
                // No UML Activity equivalent for intermediate events; ACTION is the closest
                // structural proxy. Extra metadata preserves the BPMN semantics for reverse
                // mapping and downstream tools.
                UmlActivityNodeKind.ACTION to
                    mapOf(
                        META_BPMN_EVENT_POSITION to KumlMetaValue.Text("INTERMEDIATE"),
                        META_BPMN_EVENT_DEFINITION to KumlMetaValue.Text(definition.name),
                    )
        }

    /** Base metadata for any node: sourceId + optional partition from lane index. */
    private fun buildBaseMeta(
        nodeId: String,
        laneIndex: Map<String, String>,
    ): Map<String, KumlMetaValue> {
        val meta = mutableMapOf<String, KumlMetaValue>(META_BPMN_SOURCE_ID to KumlMetaValue.Text(nodeId))
        laneIndex[nodeId]?.let { laneName -> meta[META_UML_PARTITION] = KumlMetaValue.Text(laneName) }
        return meta
    }

    /** Gateway metadata: sourceId + optional inclusive type + optional partition from lane index. */
    private fun buildGatewayMeta(
        nodeId: String,
        gatewayType: GatewayType,
        laneIndex: Map<String, String>,
    ): Map<String, KumlMetaValue> {
        val meta = mutableMapOf<String, KumlMetaValue>(META_BPMN_SOURCE_ID to KumlMetaValue.Text(nodeId))
        if (gatewayType == GatewayType.INCLUSIVE) {
            meta["bpmn.gatewayType"] = KumlMetaValue.Text("INCLUSIVE")
        }
        laneIndex[nodeId]?.let { laneName -> meta[META_UML_PARTITION] = KumlMetaValue.Text(laneName) }
        return meta
    }

    /**
     * Builds a map from BPMN flow node ID to the lane name it belongs to.
     *
     * Walks lanes recursively. Innermost lane wins when a node appears in multiple
     * nesting levels (child lanes are processed after parents, overwriting).
     */
    private fun buildLaneIndex(lanes: List<BpmnLane>): Map<String, String> {
        val index = mutableMapOf<String, String>()

        fun walk(lane: BpmnLane) {
            val laneName = lane.name ?: lane.id
            for (nodeId in lane.flowNodeRefs) {
                index[nodeId] = laneName
            }
            for (child in lane.childLanes) {
                walk(child)
            }
        }
        for (lane in lanes) {
            walk(lane)
        }
        return index
    }
}
