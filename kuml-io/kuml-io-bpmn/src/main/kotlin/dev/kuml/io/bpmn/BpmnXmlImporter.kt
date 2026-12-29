package dev.kuml.io.bpmn

import dev.kuml.bpmn.model.BpmnAssociation
import dev.kuml.bpmn.model.BpmnAssociationDirection
import dev.kuml.bpmn.model.BpmnCallActivity
import dev.kuml.bpmn.model.BpmnCollaboration
import dev.kuml.bpmn.model.BpmnDataInput
import dev.kuml.bpmn.model.BpmnDataObject
import dev.kuml.bpmn.model.BpmnDataOutput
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
import dev.kuml.core.model.note.KumlNote
import dev.kuml.core.model.note.KumlNoteLink
import dev.kuml.core.model.note.NoteKind
import org.w3c.dom.Element
import org.xml.sax.InputSource
import java.io.InputStream
import java.io.StringReader

/**
 * Parses a BPMN 2.0 XML document and produces a [BpmnModel].
 *
 * Uses only the JVM built-in `javax.xml` stack (no third-party XML libraries). DOCTYPE and external resources are
 * rejected, size and shape are limited, and everything that is not represented is reported by
 * [importWithWarnings]. The document is not validated against the BPMN schema.
 *
 * V3.1.7 — BPMN 2.0 XML Import
 */
public class BpmnXmlImporter {
    private val limits: BpmnXmlReadLimits

    public constructor() {
        limits = BpmnXmlReadLimits()
    }

    internal constructor(limits: BpmnXmlReadLimits) {
        this.limits = limits
    }

    /** Parses BPMN 2.0 XML from a string. */
    public fun import(xml: String): BpmnModel = importWithWarnings(xml).model

    /** Parses BPMN 2.0 XML from an [InputStream]. */
    public fun import(stream: InputStream): BpmnModel = importWithWarnings(stream).model

    /**
     * Like [import], and reports what of the document is not in the model.
     *
     * @throws BpmnXmlImportException for a document that cannot be imported.
     */
    public fun importWithWarnings(xml: String): BpmnXmlImportResult {
        if (xml.length > limits.maxBytes) {
            throw BpmnXmlImportException(message = "document exceeds the size limit of ${limits.maxBytes} bytes")
        }
        return read(InputSource(StringReader(xml)))
    }

    /** Stream variant of [importWithWarnings]; the stream is not closed. */
    public fun importWithWarnings(stream: InputStream): BpmnXmlImportResult = read(InputSource(stream))

    private fun read(source: InputSource): BpmnXmlImportResult {
        val document = BpmnXmlSource.parse(source = source, limits = limits)
        val root = document.documentElement
        if (root.namespaceURI != MODEL_NS || root.localName != "definitions") {
            throw BpmnXmlImportException(message = "not a BPMN 2.0 document: the root element must be 'definitions' in namespace $MODEL_NS")
        }
        val warnings = BpmnXmlWarnings(max = limits.maxWarnings, verb = "imported")
        return try {
            val model = ImportSession(warnings).definitions(root)
            BpmnXmlImportResult(model = model, warnings = warnings.result())
        } catch (e: BpmnXmlImportException) {
            throw e
        } catch (e: IllegalArgumentException) {
            throw BpmnXmlImportException(
                message = "the document violates a model rule: ${warnings.safe(text = e.message.orEmpty(), maxLength = MAX_MESSAGE)}",
                cause = e,
            )
        }
    }

    /** The content of a process or sub-process before it is turned into a model element. */
    private class Content {
        val flowNodes = mutableListOf<BpmnFlowNode>()
        val sequenceFlows = mutableListOf<SequenceFlow>()
        val dataObjects = mutableListOf<BpmnDataObject>()
        val dataAssociations = mutableListOf<DataAssociation>()
        val annotations = mutableListOf<BpmnTextAnnotation>()
        val rawAssociations = mutableListOf<RawAssociation>()
        var ioSpecification: BpmnInputOutputSpecification? = null
    }

    private data class RawAssociation(
        val id: String,
        val sourceRef: String,
        val targetRef: String,
        val direction: BpmnAssociationDirection,
    )

    /** The state of one import: ids, data reference aliases, lanes and warnings. */
    private class ImportSession(
        private val warnings: BpmnXmlWarnings,
    ) {
        private val ids = HashSet<String>()
        private val idCounters = HashMap<String, Int>()
        private val defaults = HashSet<String>()
        private val alias = HashMap<String, String>()
        private val objectNames = HashMap<String, String>()
        private val storeNames = HashMap<String, String>()
        private val referencedStores = mutableListOf<BpmnDataStore>()
        private val lanesByProcess = LinkedHashMap<String, MutableList<BpmnLane>>()

        fun definitions(root: Element): BpmnModel {
            index(root)
            report(el = root, attributes = DEFINITIONS_ATTRIBUTES, children = null)
            val processes = mutableListOf<BpmnProcess>()
            val collaborations = mutableListOf<BpmnCollaboration>()
            val dataStores = mutableListOf<BpmnDataStore>()
            root.childElements().forEach { el ->
                if (el.namespaceURI != MODEL_NS) {
                    if (el.namespaceURI == DI_NS && el.localName == "BPMNDiagram") {
                        warnings.warn(
                            "diagram interchange (positions, sizes, colours) is not imported; kUML computes its own layout",
                        )
                    } else {
                        warnings.ignored("element(s) of another namespace")
                    }
                    return@forEach
                }
                when (el.localName) {
                    "process" -> processes += process(el)
                    "collaboration" -> collaborations += collaboration(el)
                    "dataStore" -> dataStores += dataStore(el)
                    else -> warnings.leftOut(el.localName)
                }
            }
            val withLanes = attachLanes(collaborations)
            val allStores = dataStores + referencedStores
            checkReferences(processes = processes, collaborations = withLanes)
            return BpmnModel(
                name = root.getAttribute("name").ifBlank { "Imported" },
                processes = processes,
                collaborations = withLanes,
                dataStores = allStores,
            )
        }

        // ── pre-pass ────────────────────────────────────────────────────────

        /** Collects ids (rejecting duplicates), default flows and data references of the whole document. */
        private fun index(root: Element) {
            val objectReferences = mutableListOf<Element>()
            val storeReferences = mutableListOf<Element>()
            val objects = HashMap<String, String>()
            val stores = HashMap<String, String>()
            val pending = ArrayDeque<Element>()
            pending.add(root)
            while (pending.isNotEmpty()) {
                val el = pending.removeFirst()
                if (el.namespaceURI != MODEL_NS) continue
                if (el.localName == "extensionElements") continue
                val id = el.getAttribute("id")
                if (id.isNotBlank() && !ids.add(id)) {
                    throw BpmnXmlImportException(message = "duplicate id '${warnings.safe(text = id)}'")
                }
                if (el.hasAttribute("default")) defaults += el.getAttribute("default")
                when (el.localName) {
                    "dataObject" -> objects[id] = el.getAttribute("name")
                    "dataStore" -> stores[id] = el.getAttribute("name")
                    "dataObjectReference" -> objectReferences += el
                    "dataStoreReference" -> storeReferences += el
                }
                pending.addAll(el.childElements())
            }
            indexObjectReferences(references = objectReferences, objects = objects)
            val seenStores = HashSet<String>()
            storeReferences.forEach { indexStoreReference(el = it, stores = stores, seen = seenStores) }
        }

        private fun indexObjectReferences(
            references: List<Element>,
            objects: Map<String, String>,
        ) {
            val seen = HashSet<String>()
            references.forEach { el ->
                report(el = el, attributes = setOf("id", "name", "dataObjectRef"), children = emptySet())
                val id = el.getAttribute("id")
                val target = localRef(el.getAttribute("dataObjectRef"))
                if (id.isBlank() || target !in objects) {
                    warnings.tally("data object reference(s) without a data object not imported")
                    return@forEach
                }
                alias[id] = target
                if (!seen.add(target)) warnings.tally("further reference(s) to the same data object merged into it")
                val name = el.getAttribute("name")
                if (name.isBlank()) return@forEach
                val own = objects[target].orEmpty()
                if (own.isBlank()) {
                    val previous = objectNames.putIfAbsent(target, name)
                    if (previous != null && previous != name) warnings.tally("data object reference name(s) not imported")
                } else if (own != name) {
                    warnings.tally("data object reference name(s) not imported")
                }
            }
        }

        private fun indexStoreReference(
            el: Element,
            stores: Map<String, String>,
            seen: MutableSet<String>,
        ) {
            report(el = el, attributes = setOf("id", "name", "dataStoreRef"), children = emptySet())
            val id = el.getAttribute("id")
            if (id.isBlank()) return
            val target = localRef(el.getAttribute("dataStoreRef"))
            if (target in stores) {
                alias[id] = target
                if (!seen.add(target)) warnings.tally("further reference(s) to the same data store merged into it")
                val name = el.getAttribute("name")
                if (name.isBlank()) return
                val own = stores[target].orEmpty()
                if (own.isBlank()) {
                    val previous = storeNames.putIfAbsent(target, name)
                    if (previous != null && previous != name) warnings.tally("data store reference name(s) not imported")
                } else if (own != name) {
                    warnings.tally("data store reference name(s) not imported")
                }
            } else {
                referencedStores += BpmnDataStore(id = id, name = el.getAttribute("name").ifBlank { null })
            }
        }

        // ── helpers ─────────────────────────────────────────────────────────

        private fun idOf(
            el: Element,
            prefix: String,
        ): String {
            val id = el.getAttribute("id")
            if (id.isNotBlank()) return id
            warnings.tally("element(s) without id received a generated id")
            return freshId(prefix)
        }

        private fun freshId(prefix: String): String {
            var n = idCounters[prefix] ?: 0
            var candidate: String
            do {
                candidate = "${prefix}_${++n}"
            } while (!ids.add(candidate))
            idCounters[prefix] = n
            return candidate
        }

        /** An exact id first, else the part after a QName prefix if that is an id. */
        private fun localRef(text: String): String {
            val ref = text.trim()
            if (ref in ids) return ref
            val local = ref.substringAfterLast(':')
            return if (local in ids) local else ref
        }

        /** A reference with data object / data store references replaced by what they refer to. */
        private fun dataRef(text: String): String {
            val ref = localRef(text)
            return alias[ref] ?: ref
        }

        private fun bool(
            el: Element,
            name: String,
            default: Boolean = false,
        ): Boolean =
            when (el.getAttribute(name).trim()) {
                "true", "1" -> true
                "false", "0" -> false
                else -> default
            }

        /**
         * Counts the attributes and children of [el] that are not read. [children] `null` means the caller
         * handles the children itself.
         */
        private fun report(
            el: Element,
            attributes: Set<String>,
            children: Set<String>?,
        ) {
            val tag = el.localName
            val map = el.attributes
            for (i in 0 until map.length) {
                val attribute = map.item(i)
                val ns = attribute.namespaceURI
                val name = attribute.localName ?: attribute.nodeName
                when {
                    ns == XMLNS_NS || ns == XSI_NS -> Unit
                    ns == KUML_NS && name == "kind" && tag == "textAnnotation" -> Unit
                    ns != null -> warnings.ignored("attribute(s) of another namespace")
                    name in attributes -> Unit
                    DEFAULT_VALUES[name] == attribute.nodeValue -> Unit
                    else -> warnings.leftOut("$tag@$name")
                }
            }
            if (children == null) return
            el.childElements().forEach { child ->
                when {
                    child.namespaceURI != MODEL_NS -> warnings.ignored("element(s) of another namespace")
                    child.localName in children -> Unit
                    else -> warnings.leftOut(child.localName)
                }
            }
        }

        private fun Element.modelChildren(): List<Element> = childElements().filter { it.namespaceURI == MODEL_NS }

        // ── processes ───────────────────────────────────────────────────────

        private fun process(el: Element): BpmnProcess {
            val id = idOf(el = el, prefix = "process")
            report(el = el, attributes = setOf("id", "name"), children = PROCESS_CHILDREN)
            val content = Content()
            content(el = el, into = content, isSubProcess = false)
            val laneSets = el.modelChildren().filter { it.localName == "laneSet" }
            if (laneSets.isNotEmpty()) lanesByProcess.getOrPut(id) { mutableListOf() }.addAll(laneSets.flatMap { laneSet(it) })
            return BpmnProcess(
                id = id,
                name = el.getAttribute("name").ifBlank { null },
                flowNodes = content.flowNodes,
                sequenceFlows = content.sequenceFlows,
                dataObjects = content.dataObjects,
                dataAssociations = content.dataAssociations,
                textAnnotations = content.annotations,
                associations = normalizeAssociations(raw = content.rawAssociations, annotations = content.annotations),
                ioSpecification = content.ioSpecification,
            )
        }

        private fun content(
            el: Element,
            into: Content,
            isSubProcess: Boolean,
        ) {
            el.modelChildren().forEach { child ->
                when (val tag = child.localName) {
                    "startEvent", "endEvent", "intermediateCatchEvent", "intermediateThrowEvent", "boundaryEvent" ->
                        into.flowNodes += event(child)
                    "exclusiveGateway", "inclusiveGateway", "parallelGateway", "eventBasedGateway", "complexGateway" ->
                        into.flowNodes += gateway(child)
                    in TASK_TAGS -> {
                        val task = task(child)
                        into.flowNodes += task
                        taskAssociations(el = child, taskId = task.id, sink = into.dataAssociations)
                    }
                    "subProcess", "transaction", "adHocSubProcess" -> {
                        val sub = subProcess(el = child, parent = into)
                        into.flowNodes += sub
                        taskAssociations(el = child, taskId = sub.id, sink = into.dataAssociations)
                    }
                    "callActivity" -> {
                        val call = callActivity(child)
                        into.flowNodes += call
                        taskAssociations(el = child, taskId = call.id, sink = into.dataAssociations)
                    }
                    "ioSpecification" -> if (!isSubProcess) into.ioSpecification = ioSpecification(child)
                    "sequenceFlow" -> into.sequenceFlows += sequenceFlow(child)
                    "dataObject" -> into.dataObjects += dataObject(child)
                    "dataInputAssociation", "dataOutputAssociation", "dataAssociation" -> {
                        // Those of a sub-process itself belong to its parent level (taskAssociations there).
                        if (!isSubProcess || tag == "dataAssociation") into.dataAssociations += dataAssociation(child)
                    }
                    "textAnnotation" -> into.annotations += textAnnotation(child)
                    "association" -> into.rawAssociations += rawAssociation(child)
                    // Everything else was counted by report().
                }
            }
        }

        private fun subProcess(
            el: Element,
            parent: Content,
        ): BpmnSubProcess {
            val tag = el.localName
            val id = idOf(el = el, prefix = "subProcess")
            report(
                el = el,
                attributes = setOf("id", "name", "default", "triggeredByEvent"),
                children = SUB_PROCESS_CHILDREN,
            )
            if (tag == "adHocSubProcess") warnings.tally("ad-hoc sub-process(es) imported as ordinary sub-process(es)")
            if (el.modelChildren().any { it.localName == "laneSet" }) warnings.tally("lane set(s) of a sub-process not imported")
            val inner = Content()
            content(el = el, into = inner, isSubProcess = true)
            // As the DSL does: notes and their links live on the enclosing process.
            parent.annotations += inner.annotations
            parent.rawAssociations += inner.rawAssociations
            return BpmnSubProcess(
                id = id,
                name = el.getAttribute("name").ifBlank { null },
                expanded = inner.flowNodes.isNotEmpty(),
                triggeredByEvent = bool(el = el, name = "triggeredByEvent"),
                transactional = tag == "transaction",
                flowElements = inner.flowNodes.map { it.id },
                flowElementNodes = inner.flowNodes,
                innerSequenceFlows = inner.sequenceFlows,
                innerDataObjects = inner.dataObjects,
                innerDataAssociations = inner.dataAssociations,
                loopCharacteristics = loop(el),
            )
        }

        /**
         * Keeps only associations that touch a text annotation and normalises them to
         * note = annotation, target = the other side.
         */
        private fun normalizeAssociations(
            raw: List<RawAssociation>,
            annotations: List<BpmnTextAnnotation>,
        ): List<BpmnAssociation> {
            val noteIds = annotations.mapTo(HashSet()) { it.id }
            return raw.mapNotNull { a ->
                val (note, target) =
                    when {
                        a.sourceRef in noteIds -> a.sourceRef to a.targetRef
                        a.targetRef in noteIds -> a.targetRef to a.sourceRef
                        else -> {
                            warnings.tally("association(s) that touch no text annotation not imported")
                            return@mapNotNull null
                        }
                    }
                if (target.isBlank()) {
                    warnings.tally("association(s) without a second end not imported")
                    return@mapNotNull null
                }
                BpmnAssociation(link = KumlNoteLink(id = a.id, noteId = note, targetId = target), direction = a.direction)
            }
        }

        private fun textAnnotation(el: Element): BpmnTextAnnotation {
            val id = idOf(el = el, prefix = "annotation")
            report(el = el, attributes = setOf("id"), children = setOf("text"))
            val text =
                el
                    .modelChildren()
                    .firstOrNull { it.localName == "text" }
                    ?.textContent
                    .orEmpty()
            // KumlNote enforces the 64 KiB hard limit; its message names the id, never the body.
            // Notes N2: `kuml:kind` carries the note kind; absent, empty or unknown means a plain note.
            val kindName = el.getAttributeNS(KUML_NS, "kind")
            val kind = NoteKind.entries.firstOrNull { it.name == kindName }
            if (kind == null && kindName.isNotEmpty()) warnings.tally("unknown note kind(s) imported as plain note(s)")
            return BpmnTextAnnotation(note = KumlNote(id = id, body = text, kind = kind ?: NoteKind.NOTE))
        }

        private fun rawAssociation(el: Element): RawAssociation {
            report(el = el, attributes = setOf("id", "sourceRef", "targetRef", "associationDirection"), children = emptySet())
            return RawAssociation(
                id = idOf(el = el, prefix = "association"),
                sourceRef = dataRef(el.getAttribute("sourceRef")),
                targetRef = dataRef(el.getAttribute("targetRef")),
                direction =
                    when (el.getAttribute("associationDirection").lowercase()) {
                        "one" -> BpmnAssociationDirection.ONE
                        "both" -> BpmnAssociationDirection.BOTH
                        else -> BpmnAssociationDirection.NONE
                    },
            )
        }

        // ── flow nodes ──────────────────────────────────────────────────────

        private fun event(el: Element): BpmnEvent {
            val tag = el.localName
            val id = idOf(el = el, prefix = "event")
            val known =
                when (tag) {
                    "startEvent" -> setOf("id", "name", "isInterrupting", "parallelMultiple")
                    "boundaryEvent" -> setOf("id", "name", "attachedToRef", "cancelActivity", "parallelMultiple")
                    "intermediateCatchEvent" -> setOf("id", "name", "parallelMultiple")
                    else -> setOf("id", "name")
                }
            report(el = el, attributes = known, children = null)
            val definitions = mutableListOf<Element>()
            el.childElements().forEach { child ->
                when {
                    child.namespaceURI != MODEL_NS -> warnings.ignored("element(s) of another namespace")
                    child.localName.endsWith("EventDefinition") -> definitions += child
                    child.localName != "incoming" && child.localName != "outgoing" -> warnings.leftOut(child.localName)
                }
            }
            definitions.forEach { report(el = it, attributes = setOf("id"), children = emptySet()) }
            val definition =
                when {
                    definitions.isEmpty() -> EventDefinition.NONE
                    definitions.size == 1 -> eventDefinition(definitions.single().localName)
                    else -> {
                        warnings.tally("event(s) with several definitions imported as multiple event(s)")
                        if (bool(el = el, name = "parallelMultiple")) {
                            EventDefinition.PARALLEL_MULTIPLE
                        } else {
                            EventDefinition.MULTIPLE
                        }
                    }
                }
            val position =
                when (tag) {
                    "startEvent" -> EventPosition.START
                    "endEvent" -> EventPosition.END
                    else -> EventPosition.INTERMEDIATE
                }
            val behaviour =
                if (tag == "endEvent" || tag == "intermediateThrowEvent") EventBehaviour.THROWING else EventBehaviour.CATCHING
            var attachedToRef = el.getAttribute("attachedToRef").ifBlank { null }?.let { localRef(it) }
            if (tag == "boundaryEvent" && attachedToRef == null) {
                warnings.tally("boundary event(s) without attachedToRef attached to 'unknown'")
                attachedToRef = "unknown"
            }
            val interrupting =
                if (tag == "startEvent") {
                    bool(el = el, name = "isInterrupting", default = true)
                } else {
                    bool(el = el, name = "cancelActivity", default = true)
                }
            return BpmnEvent(
                id = id,
                name = el.getAttribute("name").ifBlank { null },
                position = position,
                definition = definition,
                behaviour = behaviour,
                interrupting = interrupting,
                attachedToRef = attachedToRef,
            )
        }

        private fun eventDefinition(tag: String): EventDefinition =
            when (tag) {
                "messageEventDefinition" -> EventDefinition.MESSAGE
                "timerEventDefinition" -> EventDefinition.TIMER
                "errorEventDefinition" -> EventDefinition.ERROR
                "escalationEventDefinition" -> EventDefinition.ESCALATION
                "signalEventDefinition" -> EventDefinition.SIGNAL
                "compensateEventDefinition" -> EventDefinition.COMPENSATION
                "conditionalEventDefinition" -> EventDefinition.CONDITIONAL
                "linkEventDefinition" -> EventDefinition.LINK
                "cancelEventDefinition" -> EventDefinition.CANCEL
                "terminateEventDefinition" -> EventDefinition.TERMINATE
                "multipleEventDefinition" -> EventDefinition.MULTIPLE
                "parallelMultipleEventDefinition" -> EventDefinition.PARALLEL_MULTIPLE
                else -> {
                    warnings.leftOut(tag)
                    EventDefinition.NONE
                }
            }

        private fun gateway(el: Element): BpmnGateway {
            report(el = el, attributes = setOf("id", "name", "default", "gatewayDirection"), children = FLOW_REFERENCES)
            val gatewayType =
                when (el.localName) {
                    "exclusiveGateway" -> GatewayType.EXCLUSIVE
                    "inclusiveGateway" -> GatewayType.INCLUSIVE
                    "parallelGateway" -> GatewayType.PARALLEL
                    "eventBasedGateway" -> GatewayType.EVENT_BASED
                    else -> GatewayType.COMPLEX
                }
            val direction =
                GatewayDirection.entries.firstOrNull { it.name.equals(el.getAttribute("gatewayDirection"), ignoreCase = true) }
            return BpmnGateway(
                id = idOf(el = el, prefix = "gateway"),
                name = el.getAttribute("name").ifBlank { null },
                gatewayType = gatewayType,
                direction = direction ?: GatewayDirection.UNSPECIFIED,
                defaultFlow = el.getAttribute("default").ifBlank { null }?.let { localRef(it) },
            )
        }

        private fun task(el: Element): BpmnTask {
            val id = idOf(el = el, prefix = "task")
            report(el = el, attributes = setOf("id", "name", "default"), children = null)
            activityChildren(el = el, allowed = TASK_CHILDREN)
            val taskType =
                when (el.localName) {
                    "userTask" -> TaskType.USER
                    "serviceTask" -> TaskType.SERVICE
                    "sendTask" -> TaskType.SEND
                    "receiveTask" -> TaskType.RECEIVE
                    "manualTask" -> TaskType.MANUAL
                    "scriptTask" -> TaskType.SCRIPT
                    "businessRuleTask" -> TaskType.BUSINESS_RULE
                    else -> TaskType.NONE
                }
            return BpmnTask(
                id = id,
                name = el.getAttribute("name").ifBlank { null },
                taskType = taskType,
                loopCharacteristics = loop(el),
            )
        }

        private fun callActivity(el: Element): BpmnCallActivity {
            val id = idOf(el = el, prefix = "callActivity")
            report(el = el, attributes = setOf("id", "name", "default", "calledElement"), children = null)
            activityChildren(el = el, allowed = TASK_CHILDREN)
            return BpmnCallActivity(
                id = id,
                name = el.getAttribute("name").ifBlank { null },
                calledElement = el.getAttribute("calledElement").ifBlank { null }?.let { localRef(it) },
                loopCharacteristics = loop(el),
            )
        }

        /** The children of a task or call activity; the data targetRef placeholder of bpmn.io is no loss. */
        private fun activityChildren(
            el: Element,
            allowed: Set<String>,
        ) {
            el.childElements().forEach { child ->
                when {
                    child.namespaceURI != MODEL_NS -> warnings.ignored("element(s) of another namespace")
                    child.localName in allowed -> Unit
                    child.localName == "property" && child.getAttribute("name") == "__targetRef_placeholder" -> Unit
                    else -> warnings.leftOut(child.localName)
                }
            }
        }

        private fun loop(el: Element): LoopCharacteristics? {
            val loops = el.modelChildren().filter { it.localName in LOOP_TAGS }
            if (loops.size > 1) warnings.tally("further loop marker(s) of one activity not imported")
            val marker = loops.firstOrNull() ?: return null

            fun text(name: String): String? =
                marker
                    .modelChildren()
                    .firstOrNull { it.localName == name }
                    ?.textContent
                    ?.trim()
                    ?.ifBlank { null }
            return if (marker.localName == "standardLoopCharacteristics") {
                report(el = marker, attributes = setOf("id", "testBefore"), children = setOf("loopCondition"))
                StandardLoop(testBefore = bool(el = marker, name = "testBefore"), loopCondition = text("loopCondition"))
            } else {
                report(el = marker, attributes = setOf("id", "isSequential"), children = setOf("loopCardinality"))
                MultiInstanceLoop(sequential = bool(el = marker, name = "isSequential"), cardinality = text("loopCardinality"))
            }
        }

        private fun sequenceFlow(el: Element): SequenceFlow {
            report(
                el = el,
                attributes = setOf("id", "name", "sourceRef", "targetRef", "isDefault", "isImmediate"),
                children = setOf("conditionExpression"),
            )
            val id = idOf(el = el, prefix = "sequenceFlow")
            val condition = el.modelChildren().firstOrNull { it.localName == "conditionExpression" }
            condition?.let { report(el = it, attributes = setOf("id"), children = emptySet()) }
            return SequenceFlow(
                id = id,
                name = el.getAttribute("name").ifBlank { null },
                sourceRef = localRef(el.getAttribute("sourceRef")),
                targetRef = localRef(el.getAttribute("targetRef")),
                isDefault = bool(el = el, name = "isDefault") || id in defaults,
                immediate = bool(el = el, name = "isImmediate"),
                conditionExpression = condition?.textContent?.trim()?.ifBlank { null },
            )
        }

        // ── data ────────────────────────────────────────────────────────────

        private fun dataObject(el: Element): BpmnDataObject {
            report(el = el, attributes = setOf("id", "name", "isCollection"), children = emptySet())
            val id = idOf(el = el, prefix = "dataObject")
            return BpmnDataObject(
                id = id,
                name = el.getAttribute("name").ifBlank { objectNames[id] },
                collection = bool(el = el, name = "isCollection"),
            )
        }

        private fun dataStore(el: Element): BpmnDataStore {
            report(el = el, attributes = setOf("id", "name", "isUnlimited"), children = emptySet())
            val id = idOf(el = el, prefix = "dataStore")
            return BpmnDataStore(
                id = id,
                name = el.getAttribute("name").ifBlank { storeNames[id] },
                unlimited = bool(el = el, name = "isUnlimited"),
            )
        }

        private fun dataAssociation(el: Element): DataAssociation {
            report(el = el, attributes = setOf("id", "name", "sourceRef", "targetRef"), children = setOf("sourceRef", "targetRef"))
            val sources = refTexts(el = el, name = "sourceRef")
            if (sources.size > 1) warnings.tally("further source(s) of a data association not imported")
            return DataAssociation(
                id = idOf(el = el, prefix = "dataAssociation"),
                sourceRef = dataRef(sources.firstOrNull().orEmpty()),
                targetRef = dataRef(refTexts(el = el, name = "targetRef").firstOrNull().orEmpty()),
                name = el.getAttribute("name").ifBlank { null },
            )
        }

        /** Reads a reference from the attribute form or the BPMN standard form (child elements). */
        private fun refTexts(
            el: Element,
            name: String,
        ): List<String> {
            val attr = el.getAttribute(name)
            if (attr.isNotBlank()) return listOf(attr)
            return el
                .modelChildren()
                .filter { it.localName == name }
                .map { it.textContent.trim() }
                .filter { it.isNotEmpty() }
        }

        /**
         * Reads the standard-form `dataInputAssociation` / `dataOutputAssociation` children of an
         * activity (UML-0088, UML-0092). The local dataInput/dataOutput of the activity is dropped:
         * the activity itself becomes the endpoint of the association.
         */
        private fun taskAssociations(
            el: Element,
            taskId: String,
            sink: MutableList<DataAssociation>,
        ) {
            val usedInputs = HashSet<String>()
            val usedOutputs = HashSet<String>()
            el.modelChildren().forEach { child ->
                val tag = child.localName
                if (tag != "dataInputAssociation" && tag != "dataOutputAssociation") return@forEach
                report(el = child, attributes = setOf("id"), children = setOf("sourceRef", "targetRef"))
                val id = idOf(el = child, prefix = "dataAssociation")
                val sources = refTexts(el = child, name = "sourceRef")
                val targets = refTexts(el = child, name = "targetRef")
                if (tag == "dataInputAssociation") {
                    usedInputs += targets
                    if (sources.isEmpty()) warnings.tally("data input association(s) without a source not imported")
                    sources.forEachIndexed { n, source ->
                        checkIoLimit(sink.size)
                        val partId = if (n == 0) id else derivedId(base = id, number = n + 1)
                        sink += DataAssociation(id = partId, sourceRef = dataRef(source), targetRef = taskId)
                    }
                } else {
                    usedOutputs += sources
                    val target = targets.firstOrNull()
                    if (target == null) {
                        warnings.tally("data output association(s) without a target not imported")
                        return@forEach
                    }
                    checkIoLimit(sink.size)
                    sink += DataAssociation(id = id, sourceRef = taskId, targetRef = dataRef(target))
                }
            }
            el.modelChildren().filter { it.localName == "ioSpecification" }.flatMap { it.modelChildren() }.forEach { entry ->
                val used =
                    when (entry.localName) {
                        "dataInput" -> entry.getAttribute("id") in usedInputs
                        "dataOutput" -> entry.getAttribute("id") in usedOutputs
                        else -> true
                    }
                if (!used) warnings.tally("activity data input(s)/output(s) without an association not imported")
            }
        }

        private fun derivedId(
            base: String,
            number: Int,
        ): String {
            var n = number
            var candidate = "${base}_$n"
            while (!ids.add(candidate)) candidate = "${base}_${++n}"
            return candidate
        }

        private fun checkIoLimit(size: Int) {
            require(size < MAX_IO_ENTRIES) { "too many data associations (limit $MAX_IO_ENTRIES)" }
        }

        private fun ioSpecification(el: Element): BpmnInputOutputSpecification {
            val inputs = mutableListOf<BpmnDataInput>()
            val outputs = mutableListOf<BpmnDataOutput>()
            report(el = el, attributes = setOf("id"), children = setOf("dataInput", "dataOutput", "inputSet", "outputSet"))
            el.modelChildren().forEach { c ->
                when (c.localName) {
                    "dataInput" -> {
                        require(inputs.size < MAX_IO_ENTRIES) { "too many dataInput elements (limit $MAX_IO_ENTRIES)" }
                        report(el = c, attributes = setOf("id", "name", "isCollection"), children = emptySet())
                        inputs +=
                            BpmnDataInput(
                                id = idOf(el = c, prefix = "in"),
                                name = c.getAttribute("name").ifBlank { null },
                                collection = bool(el = c, name = "isCollection"),
                            )
                    }
                    "dataOutput" -> {
                        require(outputs.size < MAX_IO_ENTRIES) { "too many dataOutput elements (limit $MAX_IO_ENTRIES)" }
                        report(el = c, attributes = setOf("id", "name", "isCollection"), children = emptySet())
                        outputs +=
                            BpmnDataOutput(
                                id = idOf(el = c, prefix = "out"),
                                name = c.getAttribute("name").ifBlank { null },
                                collection = bool(el = c, name = "isCollection"),
                            )
                    }
                }
            }
            return BpmnInputOutputSpecification(dataInputs = inputs, dataOutputs = outputs)
        }

        // ── collaborations and lanes ────────────────────────────────────────

        private fun collaboration(el: Element): BpmnCollaboration {
            val id = idOf(el = el, prefix = "collaboration")
            report(
                el = el,
                attributes = setOf("id", "name"),
                children = setOf("participant", "messageFlow", "textAnnotation", "association"),
            )
            val participants = mutableListOf<BpmnParticipant>()
            val messageFlows = mutableListOf<MessageFlow>()
            val annotations = mutableListOf<BpmnTextAnnotation>()
            val rawAssociations = mutableListOf<RawAssociation>()
            el.modelChildren().forEach { child ->
                when (child.localName) {
                    "participant" -> participants += participant(child)
                    "messageFlow" -> {
                        report(el = child, attributes = setOf("id", "name", "sourceRef", "targetRef"), children = emptySet())
                        messageFlows +=
                            MessageFlow(
                                id = idOf(el = child, prefix = "messageFlow"),
                                name = child.getAttribute("name").ifBlank { null },
                                sourceRef = dataRef(child.getAttribute("sourceRef")),
                                targetRef = dataRef(child.getAttribute("targetRef")),
                            )
                    }
                    "textAnnotation" -> annotations += textAnnotation(child)
                    "association" -> rawAssociations += rawAssociation(child)
                }
            }
            return BpmnCollaboration(
                id = id,
                name = el.getAttribute("name").ifBlank { null },
                participants = participants,
                messageFlows = messageFlows,
                textAnnotations = annotations,
                associations = normalizeAssociations(raw = rawAssociations, annotations = annotations),
            )
        }

        private fun participant(el: Element): BpmnParticipant {
            report(el = el, attributes = setOf("id", "name", "processRef"), children = setOf("laneSet"))
            return BpmnParticipant(
                id = idOf(el = el, prefix = "participant"),
                name = el.getAttribute("name").ifBlank { null },
                processRef = el.getAttribute("processRef").ifBlank { null }?.let { localRef(it) },
                // Not BPMN standard, but read since V3.1.7.
                lanes = el.modelChildren().filter { it.localName == "laneSet" }.flatMap { laneSet(it) },
            )
        }

        private fun laneSet(el: Element): List<BpmnLane> {
            report(el = el, attributes = setOf("id"), children = setOf("lane"))
            return el.modelChildren().filter { it.localName == "lane" }.map { lane(it) }
        }

        private fun lane(el: Element): BpmnLane {
            val id = idOf(el = el, prefix = "lane")
            report(el = el, attributes = setOf("id", "name"), children = setOf("flowNodeRef", "childLaneSet", "lane"))
            val children = el.modelChildren()
            return BpmnLane(
                id = id,
                name = el.getAttribute("name").ifBlank { null },
                flowNodeRefs = children.filter { it.localName == "flowNodeRef" }.map { localRef(it.textContent) },
                childLanes =
                    children.filter { it.localName == "childLaneSet" }.flatMap { laneSet(it) } +
                        children.filter { it.localName == "lane" }.map { lane(it) },
            )
        }

        /** Lanes of a process go to the first pool that shows the process and has no lanes of its own. */
        private fun attachLanes(collaborations: List<BpmnCollaboration>): List<BpmnCollaboration> {
            val open = LinkedHashMap(lanesByProcess)
            val result =
                collaborations.map { collaboration ->
                    collaboration.copy(
                        participants =
                            collaboration.participants.map { p ->
                                val lanes = p.processRef?.takeIf { p.lanes.isEmpty() }?.let { open.remove(it) }
                                if (lanes == null) p else p.copy(lanes = lanes)
                            },
                    )
                }
            open.forEach { (processId, lanes) ->
                if (lanes.isNotEmpty()) {
                    warnings.warn("lanes of process '${warnings.safe(text = processId)}' are not imported: kUML keeps lanes on a pool")
                }
            }
            return result
        }

        private fun checkReferences(
            processes: List<BpmnProcess>,
            collaborations: List<BpmnCollaboration>,
        ) {
            fun check(ref: String) {
                if (ref !in ids) warnings.tally("reference(s) to an unknown element")
            }

            fun checkFlows(flows: List<SequenceFlow>) =
                flows.forEach {
                    check(it.sourceRef)
                    check(it.targetRef)
                }

            fun checkData(dataAssociations: List<DataAssociation>) =
                dataAssociations.forEach {
                    check(it.sourceRef)
                    check(it.targetRef)
                }

            fun checkNotes(associations: List<BpmnAssociation>) = associations.forEach { check(it.link.targetId) }

            fun checkNodes(nodes: List<BpmnFlowNode>) {
                nodes.forEach { node ->
                    if (node is BpmnEvent) node.attachedToRef?.let { check(it) }
                    if (node is BpmnSubProcess) {
                        checkFlows(node.innerSequenceFlows)
                        checkData(node.innerDataAssociations)
                        checkNodes(node.flowElementNodes)
                    }
                }
            }

            fun checkLane(lane: BpmnLane) {
                lane.flowNodeRefs.forEach { check(it) }
                lane.childLanes.forEach { checkLane(it) }
            }
            processes.forEach {
                checkFlows(it.sequenceFlows)
                checkNodes(it.flowNodes)
                checkData(it.dataAssociations)
                checkNotes(it.associations)
            }
            // The `default` of gateways and activities, as written in the document.
            defaults.filter { it.isNotBlank() }.forEach { check(localRef(it)) }
            collaborations.forEach { collaboration ->
                collaboration.participants.forEach { p ->
                    p.processRef?.let { check(it) }
                    p.lanes.forEach { checkLane(it) }
                }
                checkNotes(collaboration.associations)
                collaboration.messageFlows.forEach {
                    check(it.sourceRef)
                    check(it.targetRef)
                }
            }
        }
    }

    private companion object {
        const val MAX_MESSAGE = 200
        const val MODEL_NS = "http://www.omg.org/spec/BPMN/20100524/MODEL"
        const val DI_NS = "http://www.omg.org/spec/BPMN/20100524/DI"
        const val XMLNS_NS = "http://www.w3.org/2000/xmlns/"
        const val XSI_NS = "http://www.w3.org/2001/XMLSchema-instance"

        val TASK_TAGS =
            setOf(
                "task",
                "userTask",
                "serviceTask",
                "sendTask",
                "receiveTask",
                "manualTask",
                "scriptTask",
                "businessRuleTask",
            )
        val LOOP_TAGS = setOf("standardLoopCharacteristics", "multiInstanceLoopCharacteristics")
        val FLOW_REFERENCES = setOf("incoming", "outgoing")
        val TASK_CHILDREN =
            FLOW_REFERENCES + LOOP_TAGS + setOf("dataInputAssociation", "dataOutputAssociation", "ioSpecification")
        val PROCESS_CHILDREN =
            TASK_TAGS +
                setOf(
                    "startEvent",
                    "endEvent",
                    "intermediateCatchEvent",
                    "intermediateThrowEvent",
                    "boundaryEvent",
                    "exclusiveGateway",
                    "inclusiveGateway",
                    "parallelGateway",
                    "eventBasedGateway",
                    "complexGateway",
                    "subProcess",
                    "transaction",
                    "adHocSubProcess",
                    "callActivity",
                    "ioSpecification",
                    "sequenceFlow",
                    "dataObject",
                    "dataObjectReference",
                    "dataStoreReference",
                    "dataInputAssociation",
                    "dataOutputAssociation",
                    "dataAssociation",
                    "textAnnotation",
                    "association",
                    "laneSet",
                )
        val SUB_PROCESS_CHILDREN = PROCESS_CHILDREN + TASK_CHILDREN
        val DEFINITIONS_ATTRIBUTES =
            setOf("id", "name", "targetNamespace", "exporter", "exporterVersion", "typeLanguage", "expressionLanguage")

        /** Attribute values that say nothing beyond the BPMN default. */
        val DEFAULT_VALUES =
            mapOf(
                "isExecutable" to "false",
                "processType" to "None",
                "isClosed" to "false",
                "isForCompensation" to "false",
                "startQuantity" to "1",
                "completionQuantity" to "1",
                "implementation" to "##WebService",
                "instantiate" to "false",
                "eventGatewayType" to "Exclusive",
                "parallelMultiple" to "false",
                "textFormat" to "text/plain",
            )
    }
}

private fun Element.childElements(): List<Element> {
    val result = mutableListOf<Element>()
    var child = firstChild
    while (child != null) {
        if (child is Element) result += child
        child = child.nextSibling
    }
    return result
}
