package dev.kuml.bpmn.dsl

import dev.kuml.bpmn.model.BpmnAssociation
import dev.kuml.bpmn.model.BpmnCallActivity
import dev.kuml.bpmn.model.BpmnDataInput
import dev.kuml.bpmn.model.BpmnDataObject
import dev.kuml.bpmn.model.BpmnDataOutput
import dev.kuml.bpmn.model.BpmnEvent
import dev.kuml.bpmn.model.BpmnFlowNode
import dev.kuml.bpmn.model.BpmnGateway
import dev.kuml.bpmn.model.BpmnInputOutputSpecification
import dev.kuml.bpmn.model.BpmnProcess
import dev.kuml.bpmn.model.BpmnSubProcess
import dev.kuml.bpmn.model.BpmnTask
import dev.kuml.bpmn.model.BpmnTextAnnotation
import dev.kuml.bpmn.model.DataAssociation
import dev.kuml.bpmn.model.EventBehaviour
import dev.kuml.bpmn.model.EventDefinition
import dev.kuml.bpmn.model.EventPosition
import dev.kuml.bpmn.model.GatewayType
import dev.kuml.bpmn.model.SequenceFlow
import dev.kuml.bpmn.model.TaskType
import dev.kuml.core.model.note.NoteKind
import dev.kuml.core.model.note.NotePin
import dev.kuml.core.model.note.NotePlacement
import dev.kuml.uml.UmlConstraint

/**
 * Builder for a [BpmnProcess].
 *
 * Collects flow nodes (tasks, gateways, events, sub-processes), sequence flows,
 * and data elements as the user populates the process block. Auto-generates
 * stable, deterministic IDs for every element based on the process id and a
 * per-type counter — no manual id management required.
 *
 * Infix helper: use `val start = startEvent(); start flowsTo task1 flowsTo end`
 * for a readable chain syntax that automatically creates sequence flows.
 */
@BpmnDsl
public class ProcessBuilder(
    public val id: String,
    public val name: String?,
) {
    private val flowNodes: MutableList<BpmnFlowNode> = mutableListOf()
    private val sequenceFlows: MutableList<SequenceFlow> = mutableListOf()
    private val dataObjects: MutableList<BpmnDataObject> = mutableListOf()
    private val dataAssociations: MutableList<DataAssociation> = mutableListOf()
    private val dataInputs: MutableList<BpmnDataInput> = mutableListOf()
    private val dataOutputs: MutableList<BpmnDataOutput> = mutableListOf()
    private val constraints: MutableList<UmlConstraint> = mutableListOf()
    private val textAnnotations: MutableList<BpmnTextAnnotation> = mutableListOf()
    private val associations: MutableList<BpmnAssociation> = mutableListOf()
    private var annotationCounter = 0

    private var nodeCounter = 0
    private var flowCounter = 0
    private var dataCounter = 0
    private var constraintCounter = 0

    private fun nextNodeId(prefix: String): String = "${id}_${prefix}_${++nodeCounter}"

    private fun nextFlowId(): String = "${id}_flow_${++flowCounter}"

    private fun nextDataId(prefix: String): String = "${id}_${prefix}_${++dataCounter}"

    // ── Events ──────────────────────────────────────────────────────────────

    /**
     * Declare a start event.
     *
     * @param name Optional human-readable label.
     * @param definition The trigger type (defaults to [EventDefinition.NONE]).
     * @return The generated element id — use it as source for [sequenceFlow] / [flowsTo].
     */
    public fun startEvent(
        name: String? = null,
        definition: EventDefinition = EventDefinition.NONE,
    ): String {
        val nodeId = nextNodeId("start")
        flowNodes +=
            BpmnEvent(
                id = nodeId,
                name = name,
                position = EventPosition.START,
                definition = definition,
                behaviour = EventBehaviour.CATCHING,
            )
        return nodeId
    }

    /**
     * Declare an end event.
     *
     * @param name Optional human-readable label.
     * @param definition The trigger type (defaults to [EventDefinition.NONE]).
     * @return The generated element id.
     */
    public fun endEvent(
        name: String? = null,
        definition: EventDefinition = EventDefinition.NONE,
    ): String {
        val nodeId = nextNodeId("end")
        flowNodes +=
            BpmnEvent(
                id = nodeId,
                name = name,
                position = EventPosition.END,
                definition = definition,
                behaviour = EventBehaviour.THROWING,
            )
        return nodeId
    }

    /**
     * Declare an intermediate event.
     *
     * @param name Optional human-readable label.
     * @param definition The trigger type (defaults to [EventDefinition.NONE]).
     * @param throwing When `true`, the event throws the trigger; when `false` it catches it.
     * @return The generated element id.
     */
    public fun intermediateEvent(
        name: String? = null,
        definition: EventDefinition = EventDefinition.NONE,
        throwing: Boolean = false,
    ): String {
        val nodeId = nextNodeId("intermediate")
        flowNodes +=
            BpmnEvent(
                id = nodeId,
                name = name,
                position = EventPosition.INTERMEDIATE,
                definition = definition,
                behaviour = if (throwing) EventBehaviour.THROWING else EventBehaviour.CATCHING,
            )
        return nodeId
    }

    /**
     * Declare a boundary event attached to another element.
     *
     * @param attachedTo The id of the activity this event is attached to.
     * @param name Optional human-readable label.
     * @param definition The trigger type (defaults to [EventDefinition.NONE]).
     * @param interrupting When `true`, the event interrupts the attached activity.
     * @return The generated element id.
     */
    public fun boundaryEvent(
        attachedTo: String,
        name: String? = null,
        definition: EventDefinition = EventDefinition.NONE,
        interrupting: Boolean = true,
    ): String {
        val nodeId = nextNodeId("boundary")
        flowNodes +=
            BpmnEvent(
                id = nodeId,
                name = name,
                position = EventPosition.INTERMEDIATE,
                definition = definition,
                behaviour = EventBehaviour.CATCHING,
                interrupting = interrupting,
                attachedToRef = attachedTo,
            )
        return nodeId
    }

    // ── Tasks ────────────────────────────────────────────────────────────────

    /**
     * Declare a task.
     *
     * @param name Optional human-readable label.
     * @param type The task type marker (defaults to [TaskType.NONE]).
     * @param block Optional block to configure loop markers and boundary events via [TaskBuilder].
     * @return The generated element id.
     */
    public fun task(
        name: String? = null,
        type: TaskType = TaskType.NONE,
        block: TaskBuilder.() -> Unit = {},
    ): String {
        val nodeId = nextNodeId("task")
        val builder = TaskBuilder().apply(block)
        flowNodes +=
            BpmnTask(
                id = nodeId,
                name = name,
                taskType = type,
                loopCharacteristics = builder.loopCharacteristics,
                boundaryEvents = builder.boundaryEventIds.toList(),
            )
        return nodeId
    }

    /**
     * Declare a sub-process.
     *
     * @param name Optional human-readable label.
     * @param expanded When `true`, the sub-process is shown in expanded (inline) form.
     * @param triggeredByEvent When `true`, this is an Event Sub-Process.
     * @param transactional When `true`, this is a Transactional Sub-Process.
     * @param block Optional block that populates the inner process via a nested [ProcessBuilder].
     * @return The generated element id.
     */
    public fun subProcess(
        name: String? = null,
        expanded: Boolean = false,
        triggeredByEvent: Boolean = false,
        transactional: Boolean = false,
        block: ProcessBuilder.() -> Unit = {},
    ): String {
        val nodeId = nextNodeId("sub")
        val inner = ProcessBuilder(id = nodeId, name = name).apply(block)
        // Hoist inner annotations so they are never lost with a collapsed sub-process.
        textAnnotations += inner.textAnnotations
        if (expanded) {
            associations += inner.associations
        } else {
            // A collapsed sub-process keeps none of its inner nodes: re-target associations
            // that pointed inside it to the sub-process node itself.
            val innerIds = collectInnerIds(inner)
            associations +=
                inner.associations.map { a -> if (a.link.targetId in innerIds) a.copy(link = a.link.copy(targetId = nodeId)) else a }
        }
        flowNodes +=
            BpmnSubProcess(
                id = nodeId,
                name = name,
                expanded = expanded,
                triggeredByEvent = triggeredByEvent,
                transactional = transactional,
                flowElements = if (expanded) inner.flowNodes.map { it.id } else emptyList(),
                flowElementNodes = if (expanded) inner.flowNodes.toList() else emptyList(),
                innerSequenceFlows = if (expanded) inner.sequenceFlows.toList() else emptyList(),
                innerDataObjects = if (expanded) inner.dataObjects.toList() else emptyList(),
                innerDataAssociations = if (expanded) inner.dataAssociations.toList() else emptyList(),
            )
        return nodeId
    }

    /** All flow node and data object ids inside [inner], including those of nested expanded sub-processes. */
    private fun collectInnerIds(inner: ProcessBuilder): Set<String> =
        buildSet {
            fun addNode(node: BpmnFlowNode) {
                add(node.id)
                if (node is BpmnSubProcess) {
                    node.flowElementNodes.forEach { addNode(it) }
                    node.innerDataObjects.forEach { add(it.id) }
                }
            }
            inner.flowNodes.forEach { addNode(it) }
            inner.dataObjects.forEach { add(it.id) }
        }

    /**
     * Declare a call activity — reuses a globally defined process or global task.
     *
     * @param name Optional human-readable label.
     * @param calledElement Optional qualified name / id of the called element.
     * @return The generated element id.
     */
    public fun callActivity(
        name: String? = null,
        calledElement: String? = null,
    ): String {
        val nodeId = nextNodeId("call")
        flowNodes += BpmnCallActivity(id = nodeId, name = name, calledElement = calledElement)
        return nodeId
    }

    // ── Gateways ─────────────────────────────────────────────────────────────

    /**
     * Declare a gateway.
     *
     * @param type The routing logic of the gateway.
     * @param name Optional human-readable label.
     * @param default Optional id of the default (else) sequence flow.
     * @return The generated element id.
     */
    public fun gateway(
        type: GatewayType,
        name: String? = null,
        default: String? = null,
    ): String {
        val nodeId = nextNodeId("gw")
        flowNodes +=
            BpmnGateway(
                id = nodeId,
                name = name,
                gatewayType = type,
                defaultFlow = default,
            )
        return nodeId
    }

    // ── Data ─────────────────────────────────────────────────────────────────

    /**
     * Declare a data object.
     *
     * @param name Optional human-readable label.
     * @param collection When `true`, this data object represents a collection.
     * @return The generated element id.
     */
    public fun dataObject(
        name: String? = null,
        collection: Boolean = false,
    ): String {
        val dataId = nextDataId("data")
        dataObjects += BpmnDataObject(id = dataId, name = name, collection = collection)
        return dataId
    }

    /**
     * Declare a data input of the process `ioSpecification` (UML-0088).
     *
     * @return The generated id; usable as source of [dataAssociation].
     */
    public fun dataInput(
        name: String? = null,
        collection: Boolean = false,
    ): String {
        val dataId = nextDataId("in")
        dataInputs += BpmnDataInput(id = dataId, name = name, collection = collection)
        return dataId
    }

    /**
     * Declare a data output of the process `ioSpecification` (UML-0088).
     *
     * @return The generated id; usable as target of [dataAssociation].
     */
    public fun dataOutput(
        name: String? = null,
        collection: Boolean = false,
    ): String {
        val dataId = nextDataId("out")
        dataOutputs += BpmnDataOutput(id = dataId, name = name, collection = collection)
        return dataId
    }

    /**
     * Declare a data association between a source element and a target element.
     *
     * @param from ID of the source element.
     * @param to ID of the target element.
     * @return The generated association id.
     */
    public fun dataAssociation(
        from: String,
        to: String,
    ): String {
        val assocId = nextDataId("assoc")
        dataAssociations += DataAssociation(id = assocId, sourceRef = from, targetRef = to)
        return assocId
    }

    // ── Text annotations ─────────────────────────────────────────────────────

    /**
     * Adds a text annotation, associated with the given flow nodes / data objects
     * (none = free-standing). Returns the annotation id.
     *
     * Annotations declared inside a `subProcess { }` block are hoisted into the
     * enclosing process (expanded or not), so none is lost. For a collapsed
     * sub-process, associations to its inner nodes point to the sub-process itself.
     */
    public fun textAnnotation(
        text: String,
        vararg anchors: String,
        id: String? = null,
        kind: NoteKind = NoteKind.NOTE,
        placement: NotePlacement? = null,
        pin: NotePin? = null,
    ): String {
        val (annotation, links) =
            buildTextAnnotation(
                ownerId = this.id,
                counter = ++annotationCounter,
                text = text,
                anchors = anchors,
                id = id,
                kind = kind,
                placement = placement,
                pin = pin,
            )
        textAnnotations += annotation
        associations += links
        return annotation.id
    }

    /** Alias of [textAnnotation]. */
    public fun note(
        text: String,
        vararg anchors: String,
        id: String? = null,
        kind: NoteKind = NoteKind.NOTE,
        placement: NotePlacement? = null,
        pin: NotePin? = null,
    ): String = textAnnotation(text = text, *anchors, id = id, kind = kind, placement = placement, pin = pin)

    // ── Constraints (V3.2.23) ───────────────────────────────────────────────────

    /**
     * Declare an OCL invariant on this process.
     *
     * Evaluated by `kuml-core-ocl`'s `OclValidator` BPMN branch with `self` bound
     * to the enclosing [BpmnProcess]. Property navigation (`self.flowNodes`,
     * `self.sequenceFlows`, …) is resolved by the BPMN property accessor —
     * analogous to how UML classifier constraints navigate `self.attributes`.
     *
     * @param name Constraint name, shown in violation messages.
     * @param body OCL expression body, e.g. `"self.flowNodes->notEmpty()"`.
     * @return The generated constraint id.
     */
    public fun constraint(
        name: String,
        body: String,
    ): String {
        val constraintId = "${id}_inv_${++constraintCounter}"
        constraints += UmlConstraint(id = constraintId, name = name, body = body)
        return constraintId
    }

    // ── Flows ─────────────────────────────────────────────────────────────────

    /**
     * Declare a sequence flow between two flow nodes.
     *
     * @param from ID of the source flow node.
     * @param to ID of the target flow node.
     * @param condition Optional condition expression that must evaluate to `true`.
     * @param name Optional human-readable label for this flow.
     * @param default When `true`, this is the default flow of a gateway.
     */
    public fun sequenceFlow(
        from: String,
        to: String,
        condition: String? = null,
        name: String? = null,
        default: Boolean = false,
    ) {
        sequenceFlows +=
            SequenceFlow(
                id = nextFlowId(),
                sourceRef = from,
                targetRef = to,
                conditionExpression = condition,
                name = name,
                isDefault = default,
            )
    }

    /**
     * Infix helper — creates a sequence flow from receiver to [target] and returns [target].
     *
     * Allows chaining: `val start = startEvent(); start flowsTo task1 flowsTo end`
     *
     * @receiver The source element id.
     * @param target The target element id.
     * @return [target], enabling left-associative chaining.
     */
    public infix fun String.flowsTo(target: String): String {
        sequenceFlow(from = this, to = target)
        return target
    }

    internal fun build(): BpmnProcess {
        val ioIds = dataInputs.map { it.id } + dataOutputs.map { it.id }
        val otherIds = (flowNodes.map { it.id } + dataObjects.map { it.id }).toSet()
        require(ioIds.toSet().size == ioIds.size && ioIds.none { it in otherIds }) {
            "dataInput/dataOutput id collides with another element id"
        }
        return BpmnProcess(
            id = id,
            name = name,
            flowNodes = flowNodes.toList(),
            sequenceFlows = sequenceFlows.toList(),
            dataObjects = dataObjects.toList(),
            dataAssociations = dataAssociations.toList(),
            constraints = constraints.toList(),
            textAnnotations = textAnnotations.toList(),
            associations = associations.toList(),
            ioSpecification =
                if (dataInputs.isEmpty() && dataOutputs.isEmpty()) {
                    null
                } else {
                    BpmnInputOutputSpecification(dataInputs = dataInputs.toList(), dataOutputs = dataOutputs.toList())
                },
        )
    }
}
