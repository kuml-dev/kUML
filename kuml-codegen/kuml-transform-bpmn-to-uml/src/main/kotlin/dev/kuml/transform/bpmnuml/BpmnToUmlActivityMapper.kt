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
import dev.kuml.uml.UmlActivityPartition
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
 *   This includes boundary events (UML-0090): the attachment and the interrupting flag have no counterpart, so the
 *   action has no incoming edge. The kUML simulator (token flow) starts only at initial nodes, so it never runs
 *   the action, although UML 2.5.1 would enable it at activity start. Each one is reported in
 *   [UmlActivityModel.boundaryWarnings].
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
 * UML-0092: BPMN lanes become [UmlActivityPartition]s of the activity frame and each node names its lane in
 * [UmlActivityNode.partitionIds]; see [map]. Without lanes (or with no lane that holds a mapped node) the result is
 * unchanged. A process without data gets the synthetic frame only when there is at least one partition.
 */
internal object BpmnToUmlActivityMapper {
    private const val META_BPMN_SOURCE_ID = "bpmn.sourceId"
    private const val META_BPMN_EVENT_POSITION = "bpmn.eventPosition"
    private const val META_BPMN_EVENT_DEFINITION = "bpmn.eventDefinition"

    /** Deepest lane nesting that is read (the top level is depth 1). */
    const val MAX_LANE_DEPTH: Int = 16

    /** Largest number of lanes that is read in total. */
    const val MAX_LANES_VISITED: Int = 1024

    private const val MAX_WARNINGS = 64
    private const val MAX_WARNING_NAME_CHARS = 80
    private const val MAX_BOUNDARY_TARGET_NAMES = 8

    /**
     * Maps a [BpmnProcess] to a [UmlActivityModel] without lane information.
     *
     * Equivalent to `map(process, emptyList())`.
     */
    fun map(process: BpmnProcess): UmlActivityModel = map(process = process, lanes = emptyList())

    /**
     * Maps a [BpmnProcess] to a [UmlActivityModel] and turns [lanes] into activity partitions (UML-0092).
     *
     * Nested lanes are flattened: for each node the innermost lanes win (a lane that is an ancestor of another lane of
     * the node is dropped); a node in two sibling lanes keeps both. Only lanes with at least one mapped member become
     * a partition, in preorder, so that no empty partition is reported (`KUML-UML-W026`). Caps:
     * [MAX_LANE_DEPTH], [MAX_LANES_VISITED], [UmlActivity.MAX_PARTITIONS], [UmlActivityNode.MAX_PARTITIONS_PER_NODE]
     * and [UmlActivityPartition.MAX_NAME_CHARS]; what is cut is listed in [UmlActivityModel.warnings].
     *
     * @param process The BPMN process to transform.
     * @param lanes   All lanes from the enclosing [dev.kuml.bpmn.model.BpmnParticipant]
     *                (or an empty list for a flat process without lanes).
     */
    fun map(
        process: BpmnProcess,
        lanes: List<BpmnLane>,
    ): UmlActivityModel {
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
                    val meta = buildBaseMeta(nodeId = node.id)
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
                    val meta = buildBaseMeta(nodeId = node.id) + extraMeta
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
                            buildGatewayMeta(nodeId = node.id, gatewayType = node.gatewayType)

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
                        val meta = buildGatewayMeta(nodeId = node.id, gatewayType = node.gatewayType)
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
                    val meta = buildBaseMeta(nodeId = node.id)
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
        val frameId = "${process.id}_activity"
        val lanePlan = planLanes(lanes = lanes, frameId = frameId, mappedBpmnIds = bpmnIdToUmlIds.keys)
        // Both halves of a split MIXED gateway are members of the lanes of the gateway.
        val partitionIdsByUmlId = HashMap<String, List<String>>()
        for ((bpmnId, partitionIds) in lanePlan.membership) {
            for (umlId in bpmnIdToUmlIds[bpmnId].orEmpty()) partitionIdsByUmlId[umlId] = partitionIds
        }
        val members =
            if (partitionIdsByUmlId.isEmpty()) {
                nodes
            } else {
                nodes.map { n -> partitionIdsByUmlId[n.id]?.let { n.copy(partitionIds = it) } ?: n }
            }
        val dataFrame = mapDataFrame(process = process, nodes = members, edges = edges, edgeCounter = edgeCounter)
        val model =
            when {
                dataFrame != null ->
                    dataFrame.copy(
                        name = diagramName,
                        activities =
                            if (lanePlan.partitions.isEmpty()) {
                                dataFrame.activities
                            } else {
                                dataFrame.activities.map { it.copy(partitions = lanePlan.partitions) }
                            },
                    )
                lanePlan.partitions.isNotEmpty() ->
                    UmlActivityModel(
                        name = diagramName,
                        nodes = members.map { it.copy(ownerActivityId = frameId) },
                        edges = edges,
                        activities = listOf(UmlActivity(id = frameId, name = diagramName, partitions = lanePlan.partitions)),
                    )
                else -> UmlActivityModel(name = diagramName, nodes = members, edges = edges)
            }
        val warned = if (lanePlan.warnings.isEmpty()) model else model.copy(warnings = lanePlan.warnings)
        val boundary = boundaryWarnings(process)
        return if (boundary.isEmpty()) warned else warned.copy(boundaryWarnings = boundary)
    }

    /** UML-0090: what is lost per boundary event of [process]; at most [MAX_WARNINGS] lines and one for the rest. */
    private fun boundaryWarnings(process: BpmnProcess): List<String> {
        val events = process.flowNodes.filterIsInstance<BpmnEvent>().filter { it.attachedToRef != null }
        if (events.isEmpty()) return emptyList()
        // Built once, so that the work stays linear in the size of the process.
        val nodeById = process.flowNodes.associateBy { it.id }
        val targetsBySource = process.sequenceFlows.groupBy(keySelector = { it.sourceRef }, valueTransform = { it.targetRef })

        fun shown(id: String): String = clip(text = nodeById[id]?.name?.takeIf { it.isNotBlank() } ?: id, max = MAX_WARNING_NAME_CHARS)
        val lines =
            events.take(MAX_WARNINGS).map { event ->
                val hostId = event.attachedToRef.orEmpty()
                val host =
                    if (hostId in nodeById) {
                        "'${shown(hostId)}'"
                    } else {
                        "unknown activity '${clip(text = hostId, max = MAX_WARNING_NAME_CHARS)}'"
                    }
                val targets = targetsBySource[event.id].orEmpty()
                val more = targets.size - MAX_BOUNDARY_TARGET_NAMES
                val followed =
                    if (targets.isEmpty()) {
                        ""
                    } else {
                        " (followed by: " + targets.take(MAX_BOUNDARY_TARGET_NAMES).joinToString { "'${shown(it)}'" } +
                            (if (more > 0) " and $more more" else "") + ")"
                    }
                "boundary event '${shown(event.id)}' (${event.definition.name}, " +
                    "${if (event.interrupting) "interrupting" else "non-interrupting"}) on $host has no counterpart: " +
                    "written as a plain action without the attachment, nothing is interrupted; " +
                    "the kUML simulator never starts an action without an incoming flow " +
                    "(UML 2.5.1 would start it with the activity)$followed"
            }
        val further = events.size - MAX_WARNINGS
        return if (further > 0) lines + "$further further warnings" else lines
    }

    private class LanePlan(
        val partitions: List<UmlActivityPartition>,
        val membership: Map<String, List<String>>,
        val warnings: List<String>,
    )

    private class VisitedLane(
        val lane: BpmnLane,
        val depth: Int,
        val parent: Int,
    )

    /** The lanes in preorder, iterative so that hostile nesting cannot overflow the stack; cut parts go to [warnings]. */
    private fun visitLanes(
        lanes: List<BpmnLane>,
        warnings: MutableList<String>,
    ): List<VisitedLane> {
        val visited = ArrayList<VisitedLane>()
        val stack = ArrayDeque<VisitedLane>()
        // Never more pending entries than can still be visited.
        var cut = lanes.size > MAX_LANES_VISITED
        for (i in minOf(lanes.size, MAX_LANES_VISITED) - 1 downTo 0) {
            stack.addLast(VisitedLane(lane = lanes[i], depth = 1, parent = -1))
        }
        var tooDeep = false
        while (stack.isNotEmpty()) {
            if (visited.size >= MAX_LANES_VISITED) {
                cut = true
                break
            }
            val entry = stack.removeLast()
            val index = visited.size
            visited += entry
            val children = entry.lane.childLanes
            if (children.isEmpty()) continue
            if (entry.depth >= MAX_LANE_DEPTH) {
                tooDeep = true
                continue
            }
            val room = MAX_LANES_VISITED - visited.size
            if (children.size > room) cut = true
            for (i in minOf(children.size, room) - 1 downTo 0) {
                stack.addLast(VisitedLane(lane = children[i], depth = entry.depth + 1, parent = index))
            }
        }
        if (tooDeep) warnings += "lanes nested deeper than $MAX_LANE_DEPTH levels are ignored"
        if (cut) warnings += "only the first $MAX_LANES_VISITED lanes are read"
        return visited
    }

    private fun planLanes(
        lanes: List<BpmnLane>,
        frameId: String,
        mappedBpmnIds: Set<String>,
    ): LanePlan {
        val warnings = ArrayList<String>()
        val visited = visitLanes(lanes = lanes, warnings = warnings)

        // BPMN node id -> indices of the lanes that list it, in preorder.
        val candidates = LinkedHashMap<String, MutableList<Int>>()
        for ((index, entry) in visited.withIndex()) {
            for (ref in entry.lane.flowNodeRefs) {
                if (ref !in mappedBpmnIds) continue
                val list = candidates.getOrPut(ref) { mutableListOf() }
                if (list.lastOrNull() != index) list += index
            }
        }
        // Flatten: the innermost lanes win.
        val innermost = LinkedHashMap<String, List<Int>>()
        for ((nodeId, indices) in candidates) {
            val ancestors = HashSet<Int>()
            for (index in indices) {
                var parent = visited[index].parent
                while (parent >= 0 && ancestors.add(parent)) parent = visited[parent].parent
            }
            innermost[nodeId] = indices.filterNot { it in ancestors }
        }

        val used =
            innermost.values
                .flatten()
                .distinct()
                .sorted()
        val kept = used.take(UmlActivity.MAX_PARTITIONS).toHashSet()
        if (used.size > kept.size) {
            warnings += "${used.size - kept.size} lane(s) dropped (more than ${UmlActivity.MAX_PARTITIONS} partitions)"
        }
        val laneIndicesByNode = LinkedHashMap<String, List<Int>>()
        for ((nodeId, indices) in innermost) {
            val inKept = indices.filter { it in kept }
            if (inKept.size > UmlActivityNode.MAX_PARTITIONS_PER_NODE) {
                warnings +=
                    "node '${clip(text = nodeId, max = MAX_WARNING_NAME_CHARS)}' is in more than " +
                    "${UmlActivityNode.MAX_PARTITIONS_PER_NODE} lanes; the further lanes are ignored"
            }
            if (inKept.isNotEmpty()) laneIndicesByNode[nodeId] = inKept.take(UmlActivityNode.MAX_PARTITIONS_PER_NODE)
        }

        val idByLane = LinkedHashMap<Int, String>()
        val takenIds = HashSet<String>()
        val partitions = ArrayList<UmlActivityPartition>()
        for (index in laneIndicesByNode.values
            .flatten()
            .distinct()
            .sorted()) {
            val lane = visited[index].lane
            val base = "$frameId.${lane.id}"
            var id = base
            var suffix = 2
            while (!takenIds.add(id)) id = "${base}_${suffix++}"
            val fullName = lane.name?.takeIf { it.isNotBlank() } ?: lane.id
            val name = clip(text = fullName, max = UmlActivityPartition.MAX_NAME_CHARS)
            if (name.length < fullName.length) {
                warnings +=
                    "name of lane '${clip(text = lane.id, max = MAX_WARNING_NAME_CHARS)}' shortened to " +
                    "${UmlActivityPartition.MAX_NAME_CHARS} characters"
            }
            idByLane[index] = id
            partitions += UmlActivityPartition(id = id, name = name)
        }
        val membership = laneIndicesByNode.mapValues { (_, indices) -> indices.mapNotNull { idByLane[it] } }
        val capped =
            if (warnings.size > MAX_WARNINGS) {
                warnings.take(MAX_WARNINGS) + "${warnings.size - MAX_WARNINGS} further warnings"
            } else {
                warnings
            }
        return LanePlan(partitions = partitions, membership = membership, warnings = capped)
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

    /** Base metadata for any node: the BPMN source ID. */
    private fun buildBaseMeta(nodeId: String): Map<String, KumlMetaValue> = mapOf(META_BPMN_SOURCE_ID to KumlMetaValue.Text(nodeId))

    /** Gateway metadata: sourceId + optional inclusive type. */
    private fun buildGatewayMeta(
        nodeId: String,
        gatewayType: GatewayType,
    ): Map<String, KumlMetaValue> {
        val meta = mutableMapOf<String, KumlMetaValue>(META_BPMN_SOURCE_ID to KumlMetaValue.Text(nodeId))
        if (gatewayType == GatewayType.INCLUSIVE) {
            meta["bpmn.gatewayType"] = KumlMetaValue.Text("INCLUSIVE")
        }
        return meta
    }
}
