package dev.kuml.cli.bpmn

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
import dev.kuml.bpmn.model.CollaborationDiagram
import dev.kuml.bpmn.model.DataAssociation
import dev.kuml.bpmn.model.EventBehaviour
import dev.kuml.bpmn.model.EventDefinition
import dev.kuml.bpmn.model.GatewayDirection
import dev.kuml.bpmn.model.LoopCharacteristics
import dev.kuml.bpmn.model.MessageFlow
import dev.kuml.bpmn.model.MultiInstanceLoop
import dev.kuml.bpmn.model.ProcessDiagram
import dev.kuml.bpmn.model.SequenceFlow
import dev.kuml.bpmn.model.StandardLoop
import dev.kuml.bpmn.model.TaskType
import dev.kuml.core.model.note.NoteKind

/**
 * Prints a [BpmnModel] as a `.kuml.kts` script that constructs the data classes directly. The `bpmnModel { }` DSL
 * assigns ids itself and could not express references into other processes.
 *
 * Every text of the model appears only inside an escaped string literal; names in the script come from counters.
 * The script is split into functions so that no JVM method grows past 64 KiB.
 *
 * Wave I7 — BPMN 2.0 XML import.
 */
internal object BpmnScriptPrinter {
    const val CHUNK_SIZE = 40
    const val MAX_ELEMENTS = 10_000

    /** Constant pool: 65 535 entries, two per string. */
    const val MAX_DISTINCT_STRINGS = 25_000
    const val MAX_SCRIPT_CHARS = 8 * 1024 * 1024

    /** A JVM string constant holds at most 65 535 bytes of modified UTF-8. */
    private const val MAX_LITERAL_CHARS = 16_000

    /**
     * The script of [withDiagrams] of [model].
     *
     * @throws IllegalArgumentException when the script would exceed the limits of one JVM class, or the model holds
     * something this printer does not write.
     */
    fun print(model: BpmnModel): String = Writer().script(withDiagrams(model))

    /** [model] with one view per collaboration with pools, then one per process; `kuml render` draws the first. */
    fun withDiagrams(model: BpmnModel): BpmnModel =
        model.copy(
            diagrams =
                model.collaborations
                    .filter { it.participants.isNotEmpty() }
                    .map { CollaborationDiagram(name = it.name ?: it.id, collaborationId = it.id) } +
                    model.processes.map { ProcessDiagram(name = it.name ?: it.id, processId = it.id) },
        )

    /** A Kotlin string literal; control, format, separator, unassigned characters and lone surrogates are escaped. */
    fun quote(value: String): String {
        val out = StringBuilder(value.length + 2)
        out.append('"')
        var i = 0
        while (i < value.length) {
            val cp = value.codePointAt(i)
            val width = Character.charCount(cp)
            when {
                cp == '\\'.code -> out.append("\\\\")
                cp == '"'.code -> out.append("\\\"")
                cp == '$'.code -> out.append("\\$")
                cp == '\n'.code -> out.append("\\n")
                cp == '\r'.code -> out.append("\\r")
                cp == '\t'.code -> out.append("\\t")
                isHidden(cp) ->
                    for (k in i until i + width) {
                        out.append("\\u").append(value[k].code.toString(16).padStart(4, '0'))
                    }
                else -> out.appendCodePoint(cp)
            }
            i += width
        }
        return out.append('"').toString()
    }

    private fun isHidden(cp: Int): Boolean =
        when (Character.getType(cp).toByte()) {
            Character.CONTROL,
            Character.FORMAT,
            Character.LINE_SEPARATOR,
            Character.PARAGRAPH_SEPARATOR,
            Character.UNASSIGNED,
            Character.SURROGATE,
            -> true
            else -> false
        }

    private val IMPORTS =
        listOf(
            "BpmnAssociation",
            "BpmnAssociationDirection",
            "BpmnCallActivity",
            "BpmnCollaboration",
            "BpmnDataInput",
            "BpmnDataObject",
            "BpmnDataOutput",
            "BpmnDataStore",
            "BpmnDiagram",
            "BpmnEvent",
            "BpmnFlowNode",
            "BpmnGateway",
            "BpmnInputOutputSpecification",
            "BpmnLane",
            "BpmnModel",
            "BpmnParticipant",
            "BpmnProcess",
            "BpmnSubProcess",
            "BpmnTask",
            "BpmnTextAnnotation",
            "CollaborationDiagram",
            "DataAssociation",
            "EventBehaviour",
            "EventDefinition",
            "EventPosition",
            "GatewayDirection",
            "GatewayType",
            "MessageFlow",
            "MultiInstanceLoop",
            "ProcessDiagram",
            "SequenceFlow",
            "StandardLoop",
            "TaskType",
        ).map { "dev.kuml.bpmn.model.$it" } +
            listOf("KumlNote", "KumlNoteLink", "NoteKind").map { "dev.kuml.core.model.note.$it" }

    /** The state of one print: the functions so far, the string constants and the element count. */
    private class Writer {
        private val functions = StringBuilder()
        private val strings = HashSet<String>()
        private var functionCount = 0
        private var elements = 0

        fun script(model: BpmnModel): String {
            require(model.choreographies.isEmpty() && model.conversations.isEmpty() && model.metadata.isEmpty()) {
                "choreographies, conversations and metadata cannot be written to a script"
            }
            val arguments =
                args(
                    "name" to literal(model.name),
                    "processes" to list(type = "BpmnProcess", items = model.processes) { process(it) },
                    "dataStores" to list(type = "BpmnDataStore", items = model.dataStores) { dataStore(it) },
                    "collaborations" to list(type = "BpmnCollaboration", items = model.collaborations) { collaboration(it) },
                    "diagrams" to
                        list(type = "BpmnDiagram", items = model.diagrams) { diagram ->
                            when (diagram) {
                                is ProcessDiagram ->
                                    call(
                                        type = "ProcessDiagram",
                                        "name" to literal(diagram.name),
                                        "processId" to literal(diagram.processId),
                                    )
                                is CollaborationDiagram ->
                                    call(
                                        type = "CollaborationDiagram",
                                        "name" to literal(diagram.name),
                                        "collaborationId" to literal(diagram.collaborationId),
                                    )
                                else -> throw IllegalArgumentException("only process and collaboration views can be written")
                            }
                        },
                )
            val script =
                buildString {
                    appendLine("// Generated by kuml import from BPMN 2.0 XML.")
                    IMPORTS.forEach { appendLine("import $it") }
                    appendLine()
                    append(functions)
                    appendLine("BpmnModel($arguments)")
                }
            require(script.length <= MAX_SCRIPT_CHARS) { "the script would be larger than $MAX_SCRIPT_CHARS characters" }
            return script
        }

        private fun element() {
            require(++elements <= MAX_ELEMENTS) { "more than $MAX_ELEMENTS elements cannot be written to one script" }
        }

        private fun constant(value: String): String {
            strings += value
            require(strings.size <= MAX_DISTINCT_STRINGS) {
                "more than $MAX_DISTINCT_STRINGS distinct texts cannot be written to one script"
            }
            return quote(value)
        }

        private fun literal(value: String): String {
            if (value.length <= MAX_LITERAL_CHARS) return constant(value)
            // Not joined with `+`: the compiler would fold that back into one constant.
            val parts = value.chunked(MAX_LITERAL_CHARS).joinToString(", ") { constant(it) }
            return "listOf($parts).joinToString(separator = \"\")"
        }

        private fun optional(value: String?): String? = value?.let { literal(it) }

        private fun flag(
            value: Boolean,
            default: Boolean = false,
        ): String? = if (value == default) null else value.toString()

        private fun args(vararg arguments: Pair<String, String?>): String =
            arguments.filter { it.second != null }.joinToString(", ") { "${it.first} = ${it.second}" }

        private fun call(
            type: String,
            vararg arguments: Pair<String, String?>,
        ): String = "$type(${args(*arguments)})"

        /** `null` for an empty list, else a call of functions that hold at most [CHUNK_SIZE] entries each. */
        private fun <T> list(
            type: String,
            items: List<T>,
            print: (T) -> String,
        ): String? {
            if (items.isEmpty()) return null
            val names =
                items.chunked(CHUNK_SIZE).map { chunk ->
                    val entries = chunk.map(print)
                    val name = "part${++functionCount}"
                    functions.appendLine("fun $name(): List<$type> =")
                    functions.appendLine("    listOf<$type>(")
                    entries.forEach { functions.appendLine("        $it,") }
                    functions.appendLine("    )")
                    functions.appendLine()
                    "$name()"
                }
            return names.singleOrNull() ?: "listOf(${names.joinToString(", ")}).flatten()"
        }

        private fun strings(values: List<String>): String? = list(type = "String", items = values) { literal(it) }

        /** An element in a function of its own, so that the nesting depth of expressions stays constant. */
        private fun own(
            type: String,
            expression: String,
        ): String {
            val name = "element${++functionCount}"
            functions.appendLine("fun $name(): $type =")
            functions.appendLine("    $expression")
            functions.appendLine()
            return "$name()"
        }

        private fun process(process: BpmnProcess): String {
            element()
            require(process.constraints.isEmpty() && process.metadata.isEmpty()) {
                "constraints and metadata cannot be written to a script"
            }
            val arguments =
                call(
                    type = "BpmnProcess",
                    "id" to literal(process.id),
                    "name" to optional(process.name),
                    "flowNodes" to list(type = "BpmnFlowNode", items = process.flowNodes) { node(it) },
                    "sequenceFlows" to list(type = "SequenceFlow", items = process.sequenceFlows) { flow(it) },
                    "dataObjects" to list(type = "BpmnDataObject", items = process.dataObjects) { dataObject(it) },
                    "dataAssociations" to list(type = "DataAssociation", items = process.dataAssociations) { dataAssociation(it) },
                    "textAnnotations" to list(type = "BpmnTextAnnotation", items = process.textAnnotations) { annotation(it) },
                    "associations" to list(type = "BpmnAssociation", items = process.associations) { association(it) },
                    "ioSpecification" to process.ioSpecification?.let { ioSpecification(it) },
                )
            return own(type = "BpmnProcess", expression = arguments)
        }

        private fun loop(loop: LoopCharacteristics?): String? =
            when (loop) {
                null -> null
                is StandardLoop ->
                    call(
                        type = "StandardLoop",
                        "testBefore" to flag(value = loop.testBefore),
                        "loopCondition" to optional(loop.loopCondition),
                    )
                is MultiInstanceLoop ->
                    call(
                        type = "MultiInstanceLoop",
                        "sequential" to flag(value = loop.sequential),
                        "cardinality" to optional(loop.cardinality),
                    )
            }

        private fun node(node: BpmnFlowNode): String {
            element()
            require(node.metadata.isEmpty()) { "metadata cannot be written to a script" }
            return when (node) {
                is BpmnEvent ->
                    call(
                        type = "BpmnEvent",
                        "id" to literal(node.id),
                        "name" to optional(node.name),
                        "position" to "EventPosition.${node.position.name}",
                        "definition" to
                            node.definition
                                .takeIf { it != EventDefinition.NONE }
                                ?.let { "EventDefinition.${it.name}" },
                        "behaviour" to
                            node.behaviour
                                .takeIf { it != EventBehaviour.CATCHING }
                                ?.let { "EventBehaviour.${it.name}" },
                        "interrupting" to flag(value = node.interrupting, default = true),
                        "attachedToRef" to optional(node.attachedToRef),
                        "incoming" to strings(node.incoming),
                        "outgoing" to strings(node.outgoing),
                    )
                is BpmnGateway ->
                    call(
                        type = "BpmnGateway",
                        "id" to literal(node.id),
                        "name" to optional(node.name),
                        "gatewayType" to "GatewayType.${node.gatewayType.name}",
                        "direction" to
                            node.direction
                                .takeIf { it != GatewayDirection.UNSPECIFIED }
                                ?.let { "GatewayDirection.${it.name}" },
                        "defaultFlow" to optional(node.defaultFlow),
                        "incoming" to strings(node.incoming),
                        "outgoing" to strings(node.outgoing),
                    )
                is BpmnTask ->
                    call(
                        type = "BpmnTask",
                        "id" to literal(node.id),
                        "name" to optional(node.name),
                        "taskType" to node.taskType.takeIf { it != TaskType.NONE }?.let { "TaskType.${it.name}" },
                        "loopCharacteristics" to loop(node.loopCharacteristics),
                        "boundaryEvents" to strings(node.boundaryEvents),
                        "incoming" to strings(node.incoming),
                        "outgoing" to strings(node.outgoing),
                    )
                is BpmnCallActivity ->
                    call(
                        type = "BpmnCallActivity",
                        "id" to literal(node.id),
                        "name" to optional(node.name),
                        "calledElement" to optional(node.calledElement),
                        "loopCharacteristics" to loop(node.loopCharacteristics),
                        "boundaryEvents" to strings(node.boundaryEvents),
                        "incoming" to strings(node.incoming),
                        "outgoing" to strings(node.outgoing),
                    )
                is BpmnSubProcess -> own(type = "BpmnSubProcess", expression = subProcess(node))
            }
        }

        private fun subProcess(node: BpmnSubProcess): String =
            call(
                type = "BpmnSubProcess",
                "id" to literal(node.id),
                "name" to optional(node.name),
                "expanded" to flag(value = node.expanded),
                "triggeredByEvent" to flag(value = node.triggeredByEvent),
                "transactional" to flag(value = node.transactional),
                "flowElements" to strings(node.flowElements),
                "flowElementNodes" to list(type = "BpmnFlowNode", items = node.flowElementNodes) { node(it) },
                "innerSequenceFlows" to list(type = "SequenceFlow", items = node.innerSequenceFlows) { flow(it) },
                "innerDataObjects" to list(type = "BpmnDataObject", items = node.innerDataObjects) { dataObject(it) },
                "innerDataAssociations" to
                    list(type = "DataAssociation", items = node.innerDataAssociations) { dataAssociation(it) },
                "loopCharacteristics" to loop(node.loopCharacteristics),
                "boundaryEvents" to strings(node.boundaryEvents),
                "incoming" to strings(node.incoming),
                "outgoing" to strings(node.outgoing),
            )

        private fun flow(flow: SequenceFlow): String {
            element()
            require(flow.metadata.isEmpty()) { "metadata cannot be written to a script" }
            return call(
                type = "SequenceFlow",
                "id" to literal(flow.id),
                "name" to optional(flow.name),
                "sourceRef" to literal(flow.sourceRef),
                "targetRef" to literal(flow.targetRef),
                "conditionExpression" to optional(flow.conditionExpression),
                "isDefault" to flag(value = flow.isDefault),
                "immediate" to flag(value = flow.immediate),
            )
        }

        private fun dataObject(data: BpmnDataObject): String {
            element()
            require(data.metadata.isEmpty()) { "metadata cannot be written to a script" }
            return call(
                type = "BpmnDataObject",
                "id" to literal(data.id),
                "name" to optional(data.name),
                "collection" to flag(value = data.collection),
            )
        }

        private fun dataStore(store: BpmnDataStore): String {
            element()
            require(store.metadata.isEmpty()) { "metadata cannot be written to a script" }
            return call(
                type = "BpmnDataStore",
                "id" to literal(store.id),
                "name" to optional(store.name),
                "unlimited" to flag(value = store.unlimited),
            )
        }

        private fun dataAssociation(association: DataAssociation): String {
            element()
            require(association.metadata.isEmpty()) { "metadata cannot be written to a script" }
            return call(
                type = "DataAssociation",
                "id" to literal(association.id),
                "sourceRef" to literal(association.sourceRef),
                "targetRef" to literal(association.targetRef),
                "name" to optional(association.name),
            )
        }

        private fun ioSpecification(io: BpmnInputOutputSpecification): String {
            val inputs =
                list(type = "BpmnDataInput", items = io.dataInputs) {
                    element()
                    require(it.metadata.isEmpty()) { "metadata cannot be written to a script" }
                    call(
                        type = "BpmnDataInput",
                        "id" to literal(it.id),
                        "name" to optional(it.name),
                        "collection" to flag(value = it.collection),
                    )
                }
            val outputs =
                list(type = "BpmnDataOutput", items = io.dataOutputs) {
                    element()
                    require(it.metadata.isEmpty()) { "metadata cannot be written to a script" }
                    call(
                        type = "BpmnDataOutput",
                        "id" to literal(it.id),
                        "name" to optional(it.name),
                        "collection" to flag(value = it.collection),
                    )
                }
            return call(type = "BpmnInputOutputSpecification", "dataInputs" to inputs, "dataOutputs" to outputs)
        }

        private fun annotation(annotation: BpmnTextAnnotation): String {
            element()
            val note = annotation.note
            require(annotation.metadata.isEmpty() && note.placement == null && note.pin == null) {
                "note placement and metadata cannot be written to a script"
            }
            return call(
                type = "BpmnTextAnnotation",
                "note" to
                    call(
                        type = "KumlNote",
                        "id" to literal(note.id),
                        "body" to literal(note.body),
                        "kind" to note.kind.takeIf { it != NoteKind.NOTE }?.let { "NoteKind.${it.name}" },
                    ),
            )
        }

        private fun association(association: BpmnAssociation): String {
            element()
            require(association.metadata.isEmpty()) { "metadata cannot be written to a script" }
            val link = association.link
            return call(
                type = "BpmnAssociation",
                "link" to
                    call(
                        type = "KumlNoteLink",
                        "id" to literal(link.id),
                        "noteId" to literal(link.noteId),
                        "targetId" to literal(link.targetId),
                    ),
                "direction" to
                    association.direction
                        .takeIf { it != BpmnAssociationDirection.NONE }
                        ?.let { "BpmnAssociationDirection.${it.name}" },
            )
        }

        private fun collaboration(collaboration: BpmnCollaboration): String {
            element()
            require(collaboration.metadata.isEmpty()) { "metadata cannot be written to a script" }
            val arguments =
                call(
                    type = "BpmnCollaboration",
                    "id" to literal(collaboration.id),
                    "name" to optional(collaboration.name),
                    "participants" to list(type = "BpmnParticipant", items = collaboration.participants) { participant(it) },
                    "messageFlows" to list(type = "MessageFlow", items = collaboration.messageFlows) { messageFlow(it) },
                    "textAnnotations" to
                        list(type = "BpmnTextAnnotation", items = collaboration.textAnnotations) { annotation(it) },
                    "associations" to list(type = "BpmnAssociation", items = collaboration.associations) { association(it) },
                )
            return own(type = "BpmnCollaboration", expression = arguments)
        }

        private fun participant(participant: BpmnParticipant): String {
            element()
            require(participant.metadata.isEmpty()) { "metadata cannot be written to a script" }
            return call(
                type = "BpmnParticipant",
                "id" to literal(participant.id),
                "name" to optional(participant.name),
                "processRef" to optional(participant.processRef),
                "lanes" to list(type = "BpmnLane", items = participant.lanes) { lane(it) },
                "horizontal" to flag(value = participant.horizontal, default = true),
            )
        }

        private fun lane(lane: BpmnLane): String {
            element()
            require(lane.metadata.isEmpty()) { "metadata cannot be written to a script" }
            val arguments =
                call(
                    type = "BpmnLane",
                    "id" to literal(lane.id),
                    "name" to optional(lane.name),
                    "flowNodeRefs" to strings(lane.flowNodeRefs),
                    "childLanes" to list(type = "BpmnLane", items = lane.childLanes) { lane(it) },
                )
            return own(type = "BpmnLane", expression = arguments)
        }

        private fun messageFlow(flow: MessageFlow): String {
            element()
            require(flow.metadata.isEmpty()) { "metadata cannot be written to a script" }
            return call(
                type = "MessageFlow",
                "id" to literal(flow.id),
                "name" to optional(flow.name),
                "sourceRef" to literal(flow.sourceRef),
                "targetRef" to literal(flow.targetRef),
            )
        }
    }
}
