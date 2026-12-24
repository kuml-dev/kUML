package dev.kuml.io.xmi

import dev.kuml.uml.ActivityFrames
import dev.kuml.uml.ActivityPartitionTree
import dev.kuml.uml.AppliedStereotype
import dev.kuml.uml.Multiplicity
import dev.kuml.uml.UmlActivity
import dev.kuml.uml.UmlActivityEdge
import dev.kuml.uml.UmlActivityNode
import dev.kuml.uml.UmlActivityNodeKind
import dev.kuml.uml.UmlActivityPartition
import dev.kuml.uml.UmlExceptionHandler
import dev.kuml.uml.UmlExpansionKind
import dev.kuml.uml.UmlExpansionNode
import dev.kuml.uml.UmlInterruptibleRegion
import dev.kuml.uml.UmlLinkEndData
import dev.kuml.uml.UmlNamedElement
import dev.kuml.uml.UmlParameter
import dev.kuml.uml.UmlPin
import dev.kuml.uml.UmlPinDirection
import dev.kuml.uml.UmlPinExpressions
import dev.kuml.uml.canOwnChildren
import dev.kuml.uml.isAssociationAction
import dev.kuml.uml.isEventAction
import dev.kuml.uml.isExpansionRegion
import dev.kuml.uml.isSimpleAction
import dev.kuml.uml.isStructuralFeatureAction
import dev.kuml.uml.isStructuredControlKind
import dev.kuml.uml.isValidMultiplicitySymbol
import dev.kuml.uml.isVariableAction

/**
 * Maps the activities of a kUML model to UML 2.5.1 `Activity` nodes (UML-0086): parameters, nodes with pins and
 * expansion nodes, edges, partitions and interruptible regions. The property names are the ones of the specification
 * text (`node`, `edge`, `partition`, `subpartition`, `group`), not the EMF names. The builder borrows the services of
 * [OmgModelBuilder] (registration, naming, sanitising, stereotypes, types), so ids and stereotypes keep working.
 *
 * Ownership and caps follow the Eclipse export (`UmlToEmfConverter`): with one activity and no owner reference it owns
 * every node and edge; with several or nested frames an activity owns the nodes whose owner it is and the edges that start
 * at such a node. All loops over model input are iterative and bounded.
 */
internal class OmgActivityBuilder(
    private val warnings: Warnings,
    private val registerNode: (id: String, node: XNode, isNamed: Boolean) -> Unit,
    private val nameNode: (node: XNode, element: UmlNamedElement, label: String) -> Unit,
    private val sanitizeText: (value: String, label: String) -> String,
    private val applyStereotypes: (
        label: String,
        names: List<String>,
        applied: List<AppliedStereotype>,
        node: XNode?,
        metaclass: String?,
    ) -> Unit,
    private val countMetadata: (Map<String, *>) -> Unit,
    private val setAttribute: (node: XNode, name: String, value: String, label: String) -> Unit,
    private val parameterNode: (parameter: UmlParameter, ownerLabel: String) -> XNode,
    private val typeByName: (owner: XNode, typeName: String, label: String) -> Unit,
    private val multiplicityNode: (owner: XNode, multiplicity: Multiplicity, label: String) -> Unit,
    /** Wave 79: the shared `uml:Signal` of this name (see `OmgStateMachineBuilder.signal`). */
    private val signalNode: (name: String, label: String) -> XNode,
    /** Wave 79: the shared `uml:SignalEvent` of this signal name (see `OmgStateMachineBuilder.signalEvent`). */
    private val signalEventNode: (name: String, label: String) -> XNode,
    /** Wave 79: a new `uml:TimeEvent` with the given time expression (see `OmgStateMachineBuilder.textTimeEvent`). */
    private val timeEventNode: (id: String, text: String, label: String) -> XNode,
    /** Wave D1: the classifier of an exception type name: the same-named exported class, else a deterministic stub class. */
    private val exceptionTypeNode: (handlerId: String, index: Int, name: String) -> XNode,
    /** Wave D5: the exported `ownedAttribute` of the exported class with this name, or `null` if the model has none. */
    private val featureNode: (className: String, featureName: String) -> XNode? = { _, _ -> null },
) {
    /** An activity found while walking the model: its XML node and the node it hangs in. */
    class Shell(
        val activity: UmlActivity,
        val node: XNode,
        val parent: XNode,
    )

    private val nodeXml = HashMap<String, XNode>()
    private val nodeContainer = HashMap<String, XNode>()
    private val structuredContainers = HashSet<XNode>()
    private val pinXml = HashMap<String, XNode>()
    private val pinOwner = HashMap<String, String>()
    private val variableXml = HashMap<String, XNode>()
    private val edgeXml = HashMap<String, XNode>()
    private val activityXml = HashMap<String, XNode>()
    private val pendingCalls = mutableListOf<Pair<XNode, String>>()
    private val pendingRepresents = mutableListOf<Triple<XNode, String, String>>()
    private val warned = HashMap<String, Int>()

    private class Content(
        val shell: Shell,
        val nodes: List<UmlActivityNode>,
        val edges: List<UmlActivityEdge>,
    )

    fun fill(
        shells: List<Shell>,
        nodes: List<UmlActivityNode>,
        edges: List<UmlActivityEdge>,
        grouped: Boolean,
    ) {
        val activities = shells.map { it.activity }
        for (shell in shells) activityXml.putIfAbsent(shell.activity.id, shell.node)
        val parameterOwners = ActivityFrames.parameterOwners(activities)
        val nodeOwner = nodes.associate { it.id to ActivityFrames.effectiveOwner(node = it, parameterOwners = parameterOwners) }
        val exportedParameterIds = activities.flatMapTo(HashSet()) { a -> a.parameters.take(UmlActivity.MAX_PARAMETERS).map { it.id } }
        nodes
            .filter { it.kind == UmlActivityNodeKind.ACTIVITY_PARAMETER && it.parameterId !in exportedParameterIds }
            .forEach {
                limited(
                    key = "param",
                ) { warnings.warn("Activity parameter node '${warnings.safe(it.id)}' names no exported parameter and was left out") }
            }
        if (grouped) {
            nodes
                .filter { nodeOwner[it.id] == null }
                .forEach {
                    limited(
                        key = "frame",
                    ) { warnings.warn("Activity node '${warnings.safe(it.id)}' belongs to no activity frame and was left out") }
                }
            val frameIds = shells.mapTo(HashSet()) { it.activity.id }
            edges
                .filter { nodeOwner[it.sourceId] !in frameIds }
                .forEach {
                    limited(
                        key = "edge-frame",
                    ) {
                        warnings.warn(
                            "Activity edge '${warnings.safe(
                                it.id,
                            )}' starts at a node that belongs to no activity frame (or is unknown) and was left out",
                        )
                    }
                }
        }
        val contents = contents(shells = shells, nodes = nodes, edges = edges, grouped = grouped, nodeOwner = nodeOwner)
        // Nodes of every activity first, so that an edge may end at a node of another activity.
        val parameterNodesById =
            nodes
                .withIndex()
                .filter {
                    it.value.kind == UmlActivityNodeKind.ACTIVITY_PARAMETER
                }.groupBy { it.value.parameterId }
        for (shell in shells) parametersAndParameterNodes(shell = shell, parameterNodesById = parameterNodesById)
        for (shell in shells) variables(shell = shell)
        for (content in contents) activityNodes(content = content)
        for (content in contents) activityEdges(content = content)
        for (content in contents) {
            partitions(content = content)
            regions(content = content)
            exceptionHandlers(content = content)
        }
        resolveCalls()
        nest(shells = shells, grouped = grouped)
    }

    /**
     * Wave D6: an association action waits here until the associations are exported; [resolveAssociations] then writes the
     * `association` reference of a clear association action and the `endData` of a link action.
     */
    private val pendingAssociationActions = mutableListOf<Pair<UmlActivityNode, XNode>>()

    /**
     * Wave D6: writes the `association` reference (clear association) and the `endData` (link actions) of the actions seen
     * so far. [associationNode] is the exported association with this name, [endNode] the exported member end property of
     * the association for this end name; both return `null` if the model has no unique match. Without a match the
     * reference or end data is left out with a bounded warning; no substitute is invented. Set last, because the
     * associations are exported after the activities.
     */
    fun resolveAssociations(
        associationNode: (name: String) -> XNode?,
        endNode: (associationName: String, endName: String) -> XNode?,
    ) {
        for ((node, xml) in pendingAssociationActions) {
            val name = node.associationName?.take(UmlActivityNode.MAX_EVENT_TEXT_CHARS).orEmpty()
            val label = "activity node '${warnings.safe(node.name.ifEmpty { node.id })}'"
            if (node.kind == UmlActivityNodeKind.CLEAR_ASSOCIATION) {
                val target = if (name.isBlank()) null else associationNode(name)
                if (target == null) {
                    limited(key = "association") {
                        warnings.warn(
                            "Clear association action '${warnings.safe(node.id)}' names no exported association; association left out",
                        )
                    }
                } else {
                    xml.ref(tag = "association", target = target)
                }
                continue
            }
            node.linkEnds.take(UmlLinkEndData.MAX_PER_ACTION).forEachIndexed { index, end ->
                val property = if (name.isBlank()) null else endNode(name, end.endName.take(UmlActivityNode.MAX_EVENT_TEXT_CHARS))
                if (property == null) {
                    limited(key = "linkend") {
                        warnings.warn(
                            "Link action '${warnings.safe(
                                node.id,
                            )}' names an association or end that is not exported; link end data left out",
                        )
                    }
                    return@forEachIndexed
                }
                val type =
                    when (node.kind) {
                        UmlActivityNodeKind.CREATE_LINK -> "uml:LinkEndCreationData"
                        UmlActivityNodeKind.DESTROY_LINK -> "uml:LinkEndDestructionData"
                        else -> "uml:LinkEndData"
                    }
                val data = XNode(tag = "endData", xmiType = type, rawId = "${node.id}::end$index")
                data.ref(tag = "end", target = property)
                end.valuePinId?.let { pinXml[it] }?.let { data.ref(tag = "value", target = it) }
                end.positionPinId?.let { pinXml[it] }?.let {
                    data.ref(tag = if (node.kind == UmlActivityNodeKind.CREATE_LINK) "insertAt" else "destroyAt", target = it)
                }
                if (end.isReplaceAll) setAttribute(data, "isReplaceAll", "true", label)
                if (end.isDestroyDuplicates) setAttribute(data, "isDestroyDuplicates", "true", label)
                xml.add(data)
            }
        }
        pendingAssociationActions.clear()
    }

    /** The UML role name of a pin of an association action: `inputValue` and `result` (link actions), `object` and `result` (clear association). */
    private fun associationPinTag(
        kind: UmlActivityNodeKind,
        isInput: Boolean,
    ): String =
        when {
            kind == UmlActivityNodeKind.CLEAR_ASSOCIATION && isInput -> "object"
            isInput -> "inputValue"
            else -> "result"
        }

    /** `represents` may name any element of the export, so it is set last; [resolve] knows the elements by id. */
    fun resolveRepresents(resolve: (String) -> XNode?) {
        for ((partition, partitionId, targetId) in pendingRepresents) {
            val target = resolve(targetId)
            if (target != null) {
                partition.ref(tag = "represents", target = target)
            } else {
                limited(key = "represents") {
                    warnings.warn(
                        "Activity partition '${warnings.safe(partitionId)}' represents '${warnings.safe(targetId)}', " +
                            "which is not an element of the XMI export; left out",
                    )
                }
            }
        }
        pendingRepresents.clear()
    }

    private fun contents(
        shells: List<Shell>,
        nodes: List<UmlActivityNode>,
        edges: List<UmlActivityEdge>,
        grouped: Boolean,
        nodeOwner: Map<String, String?>,
    ): List<Content> {
        if (!grouped) {
            shells.drop(1).forEach { shell ->
                limited(key = "extra") {
                    warnings.warn(
                        "Activity '${warnings.safe(shell.activity.name)}': nodes and edges are written into the first activity only",
                    )
                }
            }
            return shells.take(1).map { Content(shell = it, nodes = nodes, edges = edges) }
        }
        val nodesByOwner = nodes.groupBy { nodeOwner[it.id] }
        val edgesByOwner = edges.groupBy { nodeOwner[it.sourceId] }
        return shells.map { shell ->
            Content(
                shell = shell,
                nodes = nodesByOwner[shell.activity.id].orEmpty(),
                edges = edgesByOwner[shell.activity.id].orEmpty(),
            )
        }
    }

    // ── Parameters ──────────────────────────────────────────────────────────────

    private fun parametersAndParameterNodes(
        shell: Shell,
        parameterNodesById: Map<String?, List<IndexedValue<UmlActivityNode>>>,
    ) {
        val activity = shell.activity
        val label = "activity '${warnings.safe(activity.name)}'"
        val parameters = LinkedHashMap<String, XNode>()
        for (parameter in activity.parameters.take(UmlActivity.MAX_PARAMETERS)) {
            val xml = parameterNode(parameter, label)
            shell.node.add(xml)
            parameters.putIfAbsent(parameter.id, xml)
        }
        parameters.entries
            .flatMap { (id, xml) -> parameterNodesById[id].orEmpty().map { it to xml } }
            .sortedBy { it.first.index }
            .forEach { (indexed, parameter) ->
                val node = indexed.value
                if (node.id in nodeXml) {
                    limited(key = "dup") { warnings.warn("Activity node '${warnings.safe(node.id)}' repeats an id and was left out") }
                    return@forEach
                }
                val xml = XNode(tag = "node", xmiType = "uml:ActivityParameterNode", rawId = node.id)
                finishNode(node = node, xml = xml, container = shell.node)
                xml.ref(tag = "parameter", target = parameter)
            }
    }

    // ── Nodes ───────────────────────────────────────────────────────────────────

    private fun activityNodes(content: Content) {
        // Wave D8: the actions owned by an action input pin hang below their pin (`fromAction`), not in the activity.
        nodesInContent = content.nodes.associateBy { it.id }
        val owned = UmlPinExpressions.embeddedActionIds(content.nodes)
        val candidates = content.nodes.filter { it.kind != UmlActivityNodeKind.ACTIVITY_PARAMETER && it.id !in owned }
        if (candidates.size > UmlActivity.MAX_NODES) {
            warnings.warn(
                "${candidates.size - UmlActivity.MAX_NODES} activity node(s) beyond the limit of ${UmlActivity.MAX_NODES} were left out",
            )
        }
        // A node inside a structured node hangs in its parent, so parents come first: passes over a waiting list, at most
        // MAX_STRUCTURE_DEPTH + 1 of them; what is left (cycle, too deep) is exported flat.
        var pending = candidates.take(UmlActivity.MAX_NODES)
        val pendingIds = pending.mapTo(HashSet()) { it.id }
        var pass = 0
        while (pending.isNotEmpty()) {
            val last = pass >= UmlActivityNode.MAX_STRUCTURE_DEPTH + 1
            val waiting = ArrayList<UmlActivityNode>()
            var progressed = false
            for (node in pending) {
                val parentId = node.parentNodeId
                val parentXml = parentId?.let { nodeXml[it] }?.takeIf { it in structuredContainers }
                val mustWait = parentId != null && parentXml == null && parentId in pendingIds && parentId != node.id
                if (mustWait && !last) {
                    waiting += node
                    continue
                }
                if (parentId != null && parentXml == null) {
                    limited(key = "parent") {
                        warnings.warn(
                            "Activity node '${warnings.safe(node.id)}' names parent '${warnings.safe(parentId)}', " +
                                "which is not an exported structured node; exported flat",
                        )
                    }
                }
                pendingIds.remove(node.id)
                progressed = true
                exportNode(node = node, parent = parentXml, activity = content.shell.node)
            }
            pending = waiting
            pass++
            if (!progressed && !last) pass = UmlActivityNode.MAX_STRUCTURE_DEPTH + 1
        }
    }

    /** The nodes of the activity that is exported just now, by ID (to find the action an action input pin owns, wave D8). */
    private var nodesInContent: Map<String, UmlActivityNode> = emptyMap()

    /** Nesting depth of the action input pin that is exported just now; bounded by [UmlPin.MAX_FROM_ACTION_DEPTH]. */
    private var embedDepth: Int = 0

    private fun exportNode(
        node: UmlActivityNode,
        parent: XNode?,
        activity: XNode,
        tag: String = "node",
    ) {
        if (node.id in nodeXml) {
            limited(key = "dup") { warnings.warn("Activity node '${warnings.safe(node.id)}' repeats an id and was left out") }
            return
        }
        val xmiType = xmiType(node) ?: return
        val xml = XNode(tag = tag, xmiType = xmiType, rawId = node.id)
        val container = parent ?: activity
        finishNode(node = node, xml = xml, container = container)
        if (xmiType == STRUCTURED || xmiType == EXPANSION_REGION || node.canOwnChildren) structuredContainers += xml
        if (node.kind.isStructuredControlKind) controlNode(node = node, xml = xml)
        if (node.kind == UmlActivityNodeKind.CALL_BEHAVIOR) {
            val calledId = node.calledActivityId
            if (calledId.isNullOrBlank()) {
                limited(
                    key = "call",
                ) { warnings.warn("Call behavior action '${warnings.safe(node.id)}' names no activity; behavior left out") }
            } else {
                pendingCalls += xml to calledId
            }
        }
        if (node.kind.isEventAction) eventAction(node = node, action = xml)
        if (node.kind.isSimpleAction) simpleAction(node = node, action = xml)
        if (node.kind.isVariableAction) variableAction(node = node, action = xml)
        if (node.kind.isStructuralFeatureAction) structuralFeatureAction(node = node, action = xml)
        if (node.kind.isAssociationAction) pendingAssociationActions += node to xml
        if (xmiType == EXPANSION_REGION) {
            expansionNodes(node = node, region = xml, activity = activity)
        } else if (node.expansionMode != null || node.expansionNodes.isNotEmpty()) {
            limited(key = "expansion") {
                warnings.warn("Expansion data of activity node '${warnings.safe(node.id)}' was left out: it is no expansion region")
            }
        }
        if (node.pins.isNotEmpty()) {
            if (xmiType == OPAQUE_ACTION ||
                xmiType == CALL_BEHAVIOR_ACTION ||
                node.kind.isSimpleAction ||
                node.kind.isVariableAction ||
                node.kind.isStructuralFeatureAction ||
                node.kind.isAssociationAction
            ) {
                pins(node = node, action = xml)
            } else {
                limited(key = "pins") {
                    warnings.warn("Pins of activity node '${warnings.safe(node.id)}' were left out: only an action has pins")
                }
            }
        }
    }

    /**
     * Wave D7: the flags of a conditional or loop node. The clauses, sections and loop variables are not exported: they are
     * references between nodes and pins that this builder writes only for the structure it already knows. One warning per
     * kind says so; the nodes themselves hang in their parent as for a structured node.
     */
    private fun controlNode(
        node: UmlActivityNode,
        xml: XNode,
    ) {
        when (node.kind) {
            UmlActivityNodeKind.CONDITIONAL_NODE -> {
                xml.attributes += "isAssured" to node.isAssured.toString()
                xml.attributes += "isDeterminate" to node.isDeterminate.toString()
            }
            UmlActivityNodeKind.LOOP_NODE -> xml.attributes += "isTestedFirst" to node.isTestedFirst.toString()
            else -> Unit
        }
        if (node.kind != UmlActivityNodeKind.SEQUENCE_NODE) {
            limited(key = "control") {
                warnings.warn(
                    "Clauses, sections and loop variables of '${warnings.safe(
                        node.id,
                    )}' were not exported; only the node, its flags and its content",
                )
            }
        }
    }

    /**
     * Wave 79: the signal of a send signal action (`signal` plus the required `target` input pin, which kUML does not
     * model and writes untyped with the name `target`), or the trigger of an accept event action (`uml:Trigger` with a
     * `uml:SignalEvent` or a `uml:TimeEvent`). A missing signal or time expression is reported once per node and left
     * out; validation reports it as `KUML-UML-E061`.
     */
    private fun eventAction(
        node: UmlActivityNode,
        action: XNode,
    ) {
        val label = "activity node '${warnings.safe(node.name.ifEmpty { node.id })}'"
        when (node.kind) {
            UmlActivityNodeKind.SEND_SIGNAL -> {
                val signal = node.signalName?.trim()?.takeIf { it.isNotEmpty() }
                if (signal == null) {
                    limited(
                        key = "signal",
                    ) { warnings.warn("Send signal action '${warnings.safe(node.id)}' names no signal; signal left out") }
                } else {
                    action.ref(tag = "signal", target = signalNode(cut(text = signal, max = UmlActivityNode.MAX_EVENT_TEXT_CHARS), label))
                }
                val target = XNode(tag = "target", xmiType = "uml:InputPin", rawId = "${node.id}::target")
                setAttribute(target, "name", "target", label)
                action.add(target)
            }
            UmlActivityNodeKind.ACCEPT_EVENT, UmlActivityNodeKind.ACCEPT_TIME_EVENT -> {
                val time = node.kind == UmlActivityNodeKind.ACCEPT_TIME_EVENT
                val text = (if (time) node.timeExpression else node.signalName)?.trim()?.takeIf { it.isNotEmpty() }
                if (text == null) {
                    limited(key = "trigger") {
                        warnings.warn("Accept event action '${warnings.safe(node.id)}' has no signal or time expression; trigger left out")
                    }
                    return
                }
                val value = cut(text = text, max = UmlActivityNode.MAX_EVENT_TEXT_CHARS)
                val event = if (time) timeEventNode(node.id, value, label) else signalEventNode(value, label)
                val trigger = XNode(tag = "trigger", xmiType = "uml:Trigger", rawId = "${node.id}::trigger")
                trigger.ref(tag = "event", target = event)
                action.add(trigger)
            }
            else -> Unit
        }
    }

    /**
     * Wave D3: the metaclass-specific parts of the six simple actions: the classifier of a create object action (named
     * only, so the same-named exported class or a stub class), the destroy flags, the literal of a value specification
     * action and the signal of a broadcast signal action. The pins follow in [pins] under their UML role names.
     */
    private fun simpleAction(
        node: UmlActivityNode,
        action: XNode,
    ) {
        val label = "activity node '${warnings.safe(node.name.ifEmpty { node.id })}'"
        val max = UmlActivityNode.MAX_EVENT_TEXT_CHARS
        when (node.kind) {
            UmlActivityNodeKind.CREATE_OBJECT -> {
                val name = node.classifierName?.trim()?.takeIf { it.isNotEmpty() }
                if (name == null) {
                    limited(
                        key = "classifier",
                    ) { warnings.warn("Create object action '${warnings.safe(node.id)}' names no classifier; classifier left out") }
                } else {
                    action.ref(tag = "classifier", target = exceptionTypeNode(node.id, 0, cut(text = name, max = max)))
                }
            }
            UmlActivityNodeKind.DESTROY_OBJECT -> {
                if (node.isDestroyLinks) setAttribute(action, "isDestroyLinks", "true", label)
                if (node.isDestroyOwnedObjects) setAttribute(action, "isDestroyOwnedObjects", "true", label)
            }
            UmlActivityNodeKind.VALUE_SPECIFICATION -> {
                val text = node.valueText?.takeIf { it.isNotBlank() }
                if (text == null) {
                    limited(
                        key = "value",
                    ) { warnings.warn("Value specification action '${warnings.safe(node.id)}' has no value; value left out") }
                } else {
                    val literal = XNode(tag = "value", xmiType = "uml:LiteralString", rawId = "${node.id}::value")
                    setAttribute(literal, "value", cut(text = text, max = max), label)
                    action.add(literal)
                }
            }
            UmlActivityNodeKind.BROADCAST_SIGNAL -> {
                val signal = node.signalName?.trim()?.takeIf { it.isNotEmpty() }
                if (signal == null) {
                    limited(
                        key = "signal",
                    ) { warnings.warn("Broadcast signal action '${warnings.safe(node.id)}' names no signal; signal left out") }
                } else {
                    action.ref(tag = "signal", target = signalNode(cut(text = signal, max = max), label))
                }
            }
            else -> Unit
        }
    }

    // ── Variables (wave D4) ─────────────────────────────────────────────────────

    /** The variables of an activity, as `uml:Variable` children (`variable`); at most [UmlActivity.MAX_VARIABLES]. */
    private fun variables(shell: Shell) {
        val activity = shell.activity
        if (activity.variables.size > UmlActivity.MAX_VARIABLES) {
            warnings.warn(
                "Activity '${warnings.safe(activity.name)}' has more than ${UmlActivity.MAX_VARIABLES} variables; the rest were left out",
            )
        }
        for (variable in activity.variables.take(UmlActivity.MAX_VARIABLES)) {
            if (variable.id in variableXml) {
                limited(key = "var-dup") { warnings.warn("Variable '${warnings.safe(variable.id)}' repeats an id and was left out") }
                continue
            }
            val xml = XNode(tag = "variable", xmiType = "uml:Variable", rawId = variable.id)
            val label = "variable '${warnings.safe(variable.name.ifEmpty { variable.id })}'"
            registerNode(variable.id, xml, true)
            if (variable.name.isNotEmpty()) setAttribute(xml, "name", variable.name, label)
            variable.type?.takeIf { it.isNotBlank() }?.let { typeByName(xml, it, label) }
            variable.multiplicity?.let { spec ->
                val multiplicity = parsePinMultiplicity(spec)
                if (multiplicity == null) {
                    warnings.warn("Multiplicity of $label is not valid and was left out")
                } else {
                    multiplicityNode(xml, multiplicity, label)
                }
            }
            if (variable.isOrdered) setAttribute(xml, "isOrdered", "true", label)
            if (!variable.isUnique) setAttribute(xml, "isUnique", "false", label)
            shell.node.add(xml)
            variableXml[variable.id] = xml
        }
    }

    /** The `variable` reference and the flags of a variable action. The pins follow in [pins] under their UML role names. */
    private fun variableAction(
        node: UmlActivityNode,
        action: XNode,
    ) {
        val label = "activity node '${warnings.safe(node.name.ifEmpty { node.id })}'"
        val target = node.variableId?.let { variableXml[it] }
        if (target == null) {
            limited(key = "variable") {
                warnings.warn("Variable action '${warnings.safe(node.id)}' names no exported variable; variable left out")
            }
        } else {
            action.ref(tag = "variable", target = target)
        }
        if (node.isReplaceAll) setAttribute(action, "isReplaceAll", "true", label)
        if (node.isRemoveDuplicates) setAttribute(action, "isRemoveDuplicates", "true", label)
    }

    /**
     * The `structuralFeature` reference (only if the class and attribute are exported; a feature the model does not
     * contain is left out with a warning, and no substitute property is invented) and the flags of a structural feature
     * action. The pins follow in [pins] under their UML role names.
     */
    private fun structuralFeatureAction(
        node: UmlActivityNode,
        action: XNode,
    ) {
        val label = "activity node '${warnings.safe(node.name.ifEmpty { node.id })}'"
        val cls = node.featuringClassifierName?.take(UmlActivityNode.MAX_EVENT_TEXT_CHARS).orEmpty()
        val feature = node.structuralFeatureName?.take(UmlActivityNode.MAX_EVENT_TEXT_CHARS).orEmpty()
        val target = if (cls.isBlank() || feature.isBlank()) null else featureNode(cls, feature)
        if (target == null) {
            limited(key = "feature") {
                warnings.warn("Structural feature action '${warnings.safe(node.id)}' names no exported feature; structuralFeature left out")
            }
        } else {
            action.ref(tag = "structuralFeature", target = target)
        }
        if (node.isReplaceAll) setAttribute(action, "isReplaceAll", "true", label)
        if (node.isRemoveDuplicates) setAttribute(action, "isRemoveDuplicates", "true", label)
    }

    /** The UML role name of a pin of a structural feature action: `object`, `value`, `insertAt`, `removeAt` or `result`. */
    private fun structuralFeaturePinTag(
        pinName: String,
        isInput: Boolean,
    ): String =
        when {
            pinName == "object" || pinName == "value" || pinName == "insertAt" || pinName == "removeAt" || pinName == "result" -> pinName
            isInput -> "value"
            else -> "result"
        }

    /** The UML role name of a pin of a variable action: `result`, `value`, `insertAt` or `removeAt` (the pin name). */
    private fun variablePinTag(
        pinName: String,
        isInput: Boolean,
    ): String =
        when {
            pinName == "insertAt" || pinName == "removeAt" || pinName == "value" || pinName == "result" -> pinName
            isInput -> "value"
            else -> "result"
        }

    /** The UML role name of a pin of a simple action: `result`, `target`, `exception` or `argument`. */
    private fun simplePinTag(
        kind: UmlActivityNodeKind,
        isInput: Boolean,
    ): String =
        when (kind) {
            UmlActivityNodeKind.DESTROY_OBJECT -> "target"
            UmlActivityNodeKind.RAISE_EXCEPTION -> "exception"
            UmlActivityNodeKind.BROADCAST_SIGNAL -> "argument"
            else -> if (isInput) "argument" else "result"
        }

    /** Names, registers, stereotypes and placement shared by all nodes. */
    private fun finishNode(
        node: UmlActivityNode,
        xml: XNode,
        container: XNode,
    ) {
        val label = "activity node '${warnings.safe(node.name.ifEmpty { node.id })}'"
        registerNode(node.id, xml, true)
        nameNode(xml, node, label)
        applyStereotypes(label, node.stereotypes, node.appliedStereotypes, xml, xml.xmiType.removePrefix("uml:"))
        container.add(xml)
        nodeXml[node.id] = xml
        nodeContainer[node.id] = container
    }

    private fun xmiType(node: UmlActivityNode): String? =
        when (node.kind) {
            UmlActivityNodeKind.ACTION ->
                when {
                    node.isExpansionRegion -> EXPANSION_REGION
                    node.isStructured -> STRUCTURED
                    else -> OPAQUE_ACTION
                }
            UmlActivityNodeKind.CALL_BEHAVIOR -> CALL_BEHAVIOR_ACTION
            // Wave D7: the three structured control nodes are metaclasses of their own (UML 2.5.1 16.11).
            UmlActivityNodeKind.CONDITIONAL_NODE -> "uml:ConditionalNode"
            UmlActivityNodeKind.LOOP_NODE -> "uml:LoopNode"
            UmlActivityNodeKind.SEQUENCE_NODE -> "uml:SequenceNode"
            UmlActivityNodeKind.SEND_SIGNAL -> "uml:SendSignalAction"
            UmlActivityNodeKind.ACCEPT_EVENT, UmlActivityNodeKind.ACCEPT_TIME_EVENT -> "uml:AcceptEventAction"
            UmlActivityNodeKind.INITIAL -> "uml:InitialNode"
            UmlActivityNodeKind.ACTIVITY_FINAL -> "uml:ActivityFinalNode"
            UmlActivityNodeKind.FLOW_FINAL -> "uml:FlowFinalNode"
            UmlActivityNodeKind.DECISION -> "uml:DecisionNode"
            UmlActivityNodeKind.MERGE -> "uml:MergeNode"
            UmlActivityNodeKind.FORK -> "uml:ForkNode"
            UmlActivityNodeKind.JOIN -> "uml:JoinNode"
            // ObjectNode is abstract; a central buffer is the plain object node.
            UmlActivityNodeKind.OBJECT -> "uml:CentralBufferNode"
            // Wave D1: a data store is an object node of its own metaclass.
            UmlActivityNodeKind.DATA_STORE -> "uml:DataStoreNode"
            UmlActivityNodeKind.CREATE_OBJECT -> "uml:CreateObjectAction"
            UmlActivityNodeKind.DESTROY_OBJECT -> "uml:DestroyObjectAction"
            UmlActivityNodeKind.READ_SELF -> "uml:ReadSelfAction"
            UmlActivityNodeKind.VALUE_SPECIFICATION -> "uml:ValueSpecificationAction"
            UmlActivityNodeKind.RAISE_EXCEPTION -> "uml:RaiseExceptionAction"
            UmlActivityNodeKind.BROADCAST_SIGNAL -> "uml:BroadcastSignalAction"
            UmlActivityNodeKind.READ_VARIABLE -> "uml:ReadVariableAction"
            UmlActivityNodeKind.ADD_VARIABLE_VALUE -> "uml:AddVariableValueAction"
            UmlActivityNodeKind.REMOVE_VARIABLE_VALUE -> "uml:RemoveVariableValueAction"
            UmlActivityNodeKind.CLEAR_VARIABLE -> "uml:ClearVariableAction"
            UmlActivityNodeKind.READ_STRUCTURAL_FEATURE -> "uml:ReadStructuralFeatureAction"
            UmlActivityNodeKind.CLEAR_STRUCTURAL_FEATURE -> "uml:ClearStructuralFeatureAction"
            UmlActivityNodeKind.ADD_STRUCTURAL_FEATURE_VALUE -> "uml:AddStructuralFeatureValueAction"
            UmlActivityNodeKind.REMOVE_STRUCTURAL_FEATURE_VALUE -> "uml:RemoveStructuralFeatureValueAction"
            UmlActivityNodeKind.READ_LINK -> "uml:ReadLinkAction"
            UmlActivityNodeKind.CREATE_LINK -> "uml:CreateLinkAction"
            UmlActivityNodeKind.DESTROY_LINK -> "uml:DestroyLinkAction"
            UmlActivityNodeKind.CLEAR_ASSOCIATION -> "uml:ClearAssociationAction"
            UmlActivityNodeKind.ACTIVITY_PARAMETER -> null
        }

    /** Mode and expansion nodes of an expansion region. The expansion nodes are nodes of the activity; the region refers to them. */
    private fun expansionNodes(
        node: UmlActivityNode,
        region: XNode,
        activity: XNode,
    ) {
        val mode =
            when (node.expansionMode) {
                UmlExpansionKind.PARALLEL -> "parallel"
                UmlExpansionKind.STREAM -> "stream"
                else -> "iterative"
            }
        region.attributes += "mode" to mode
        val limit = UmlExpansionNode.MAX_EXPANSION_NODES
        if (node.expansionNodes.size > limit) {
            warnings.warn("Expansion region '${warnings.safe(node.id)}' has more than $limit expansion nodes; the rest were left out")
        }
        for (expansion in node.expansionNodes.take(limit)) {
            if (expansion.id in pinXml) {
                warnings.warn("Expansion node '${warnings.safe(expansion.id)}' repeats an id and was left out")
                continue
            }
            val xml = XNode(tag = "node", xmiType = "uml:ExpansionNode", rawId = expansion.id)
            val label = "expansion node '${warnings.safe(expansion.name.ifEmpty { expansion.id })}'"
            registerNode(expansion.id, xml, true)
            if (expansion.name.isNotEmpty()) setAttribute(xml, "name", expansion.name, label)
            expansion.type?.takeIf { it.isNotBlank() }?.let { typeByName(xml, it, label) }
            activity.add(xml)
            region.ref(tag = if (expansion.direction == UmlPinDirection.IN) "inputElement" else "outputElement", target = xml)
            pinXml[expansion.id] = xml
            pinOwner[expansion.id] = node.id
        }
    }

    private fun pins(
        node: UmlActivityNode,
        action: XNode,
    ) {
        val call = action.xmiType == CALL_BEHAVIOR_ACTION
        if (node.pins.size > UmlPin.MAX_PER_ACTION) {
            warnings.warn("Action '${warnings.safe(node.id)}' has more than ${UmlPin.MAX_PER_ACTION} pins; the rest were left out")
        }
        for (pin in node.pins.take(UmlPin.MAX_PER_ACTION)) {
            if (pin.id in pinXml) {
                warnings.warn("Pin '${warnings.safe(pin.id)}' repeats an id and was left out")
                continue
            }
            val isInput = pin.direction == UmlPinDirection.IN
            // A call behavior action holds its pins in argument/result, an opaque action in inputValue/outputValue.
            val tag =
                when {
                    node.kind.isSimpleAction -> simplePinTag(kind = node.kind, isInput = isInput)
                    node.kind.isVariableAction -> variablePinTag(pinName = pin.name, isInput = isInput)
                    node.kind.isStructuralFeatureAction -> structuralFeaturePinTag(pinName = pin.name, isInput = isInput)
                    node.kind.isAssociationAction -> associationPinTag(kind = node.kind, isInput = isInput)
                    call -> if (isInput) "argument" else "result"
                    else -> if (isInput) "inputValue" else "outputValue"
                }
            val owned = if (isInput) pin.fromActionId?.let { nodesInContent[it] } else null
            val pinType =
                when {
                    !isInput -> "uml:OutputPin"
                    pin.valueText != null && pin.fromActionId == null -> "uml:ValuePin"
                    owned != null &&
                        pin.valueText == null &&
                        embedDepth < UmlPin.MAX_FROM_ACTION_DEPTH &&
                        owned.id !in nodeXml -> "uml:ActionInputPin"
                    else -> "uml:InputPin"
                }
            val xml = XNode(tag = tag, xmiType = pinType, rawId = pin.id)
            val label = "pin '${warnings.safe(pin.name.ifEmpty { pin.id })}'"
            registerNode(pin.id, xml, true)
            if (isInput && pinType == "uml:InputPin" && (pin.valueText != null || pin.fromActionId != null)) {
                limited(key = "pin-value") {
                    warnings.warn(
                        "Value or action of $label could not be exported (both set, action missing, repeated or too deep); written as a plain input pin",
                    )
                }
            }
            if (pinType == "uml:ValuePin") {
                val expression = XNode(tag = "value", xmiType = "uml:OpaqueExpression", rawId = "${pin.id}::value")
                expression.children +=
                    XChild.Text(
                        tag = "body",
                        value = sanitizeText(cut(text = pin.valueText.orEmpty(), max = UmlActivityNode.MAX_EVENT_TEXT_CHARS), label),
                    )
                xml.add(expression)
            }
            if (pin.name.isNotEmpty()) setAttribute(xml, "name", pin.name, label)
            pin.type?.takeIf { it.isNotBlank() }?.let { typeByName(xml, it, label) }
            pin.multiplicity?.let { spec ->
                val multiplicity = parsePinMultiplicity(spec)
                if (multiplicity == null) {
                    warnings.warn("Multiplicity of $label is not valid and was left out")
                } else {
                    multiplicityNode(xml, multiplicity, label)
                }
            }
            if (pin.effect != null || pin.isStream || pin.isException) {
                warnings.warn("$label: effect, stream and exception flags are not written")
            }
            action.add(xml)
            pinXml[pin.id] = xml
            pinOwner[pin.id] = node.id
            if (pinType == "uml:ActionInputPin" && owned != null) {
                embedDepth++
                try {
                    exportNode(node = owned, parent = xml, activity = xml, tag = "fromAction")
                } finally {
                    embedDepth--
                }
            }
        }
    }

    /** `null` for text that is not a multiplicity. A copy of `parsePinMultiplicity` in `kuml-io-emf` (`UmlToEmfConverter`). */
    private fun parsePinMultiplicity(spec: String): Multiplicity? {
        val s = spec.trim()
        if (s == "*") return Multiplicity(lower = 0, upper = null, starShorthand = true)
        val parts = s.split("..")
        if (parts.size > 2 || parts.any { it.isBlank() }) return null
        val low = parts[0].trim()
        val lowInt = low.toIntOrNull()
        if (lowInt == null && !isValidMultiplicitySymbol(low)) return null
        if (parts.size == 1) {
            return if (lowInt != null) Multiplicity(lower = lowInt, upper = lowInt) else Multiplicity(lowerSymbol = low, upperSymbol = low)
        }
        val up = parts[1].trim()
        val upInt = up.toIntOrNull()
        if (up != "*" && upInt == null && !isValidMultiplicitySymbol(up)) return null
        if (lowInt != null && lowInt < 0 || upInt != null && upInt < 0) return null
        return Multiplicity(
            lower = lowInt ?: 0,
            upper = if (up == "*") null else upInt,
            lowerSymbol = if (lowInt == null) low else null,
            upperSymbol = if (up != "*" && upInt == null) up else null,
        )
    }

    // ── Edges ───────────────────────────────────────────────────────────────────

    private fun activityEdges(content: Content) {
        val edges = content.edges
        if (edges.size > UmlActivity.MAX_EDGES) {
            warnings.warn(
                "${edges.size - UmlActivity.MAX_EDGES} activity edge(s) beyond the limit of ${UmlActivity.MAX_EDGES} were left out",
            )
        }
        for (edge in edges.take(UmlActivity.MAX_EDGES)) {
            val label = "activity edge '${warnings.safe(edge.id)}'"
            if (edge.id in edgeXml) {
                limited(key = "dup") { warnings.warn("Activity edge '${warnings.safe(edge.id)}' repeats an id and was left out") }
                continue
            }
            val source = resolveEnd(nodeId = edge.sourceId, pinId = edge.sourcePinId)
            val target = resolveEnd(nodeId = edge.targetId, pinId = edge.targetPinId)
            if (source == null || target == null) {
                limited(key = "end") {
                    warnings.warn(
                        "Activity edge '${warnings.safe(
                            edge.id,
                        )}' was left out: its ${if (source == null) "source" else "target"} is not exported",
                    )
                }
                continue
            }
            // An edge whose two ends hang in the same structured node belongs to it; any other edge to the activity.
            val sourceContainer = nodeContainer[edge.sourceId]
            val owner =
                sourceContainer?.takeIf { it in structuredContainers && it === nodeContainer[edge.targetId] } ?: content.shell.node
            val xml = XNode(tag = "edge", xmiType = if (edge.isObjectFlow) "uml:ObjectFlow" else "uml:ControlFlow", rawId = edge.id)
            registerNode(edge.id, xml, true)
            countMetadata(edge.metadata)
            xml.ref(tag = "source", target = source)
            xml.ref(tag = "target", target = target)
            edge.guard?.takeIf { it.isNotBlank() }?.let { guard ->
                val expression = XNode(tag = "guard", xmiType = "uml:OpaqueExpression", rawId = "${edge.id}::guard")
                expression.children += XChild.Text(tag = "body", value = sanitizeText(guard, label))
                xml.add(expression)
            }
            edge.weight?.let { weight ->
                if (UmlActivityEdge.isValidWeight(weight)) {
                    val all = weight == UmlActivityEdge.WEIGHT_ALL
                    val literal =
                        XNode(
                            tag = "weight",
                            xmiType = if (all) "uml:LiteralUnlimitedNatural" else "uml:LiteralInteger",
                            rawId = "${edge.id}::weight",
                        )
                    literal.attributes += "value" to weight
                    xml.add(literal)
                } else {
                    warnings.warn("$label has an invalid weight; weight left out")
                }
            }
            owner.add(xml)
            edgeXml[edge.id] = xml
        }
    }

    /** The node or pin an edge end names; a pin must belong to the named node. */
    private fun resolveEnd(
        nodeId: String,
        pinId: String?,
    ): XNode? {
        if (pinId == null) return nodeXml[nodeId]
        if (pinOwner[pinId] != nodeId) return null
        return pinXml[pinId]
    }

    // ── Partitions and regions ──────────────────────────────────────────────────

    private fun partitions(content: Content) {
        val activity = content.shell.activity
        val limit = UmlActivity.MAX_PARTITIONS
        if (activity.partitions.size > limit) {
            warnings.warn("${activity.partitions.size - limit} activity partition(s) beyond the limit of $limit were left out")
        }
        val seen = HashSet<String>()
        for (partition in activity.partitions.take(limit)) {
            if (!seen.add(partition.id)) warnings.warn("Activity partition '${warnings.safe(partition.id)}' repeats an id and was left out")
        }
        val tree = ActivityPartitionTree.of(activity.partitions)
        val xmlById = HashMap<String, XNode>()
        val memberIds = HashMap<String, HashSet<String>>()
        for (partition in tree.preorder) {
            if (partition.id in tree.defects) {
                warnings.warn(
                    "Activity partition '${warnings.safe(partition.id)}' has an unusable super partition and was exported at the top level",
                )
            }
            val parent = tree.parentOf(partition.id)?.let { xmlById[it] }
            val xml =
                XNode(
                    tag =
                        if (parent ==
                            null
                        ) {
                            "partition"
                        } else {
                            "subpartition"
                        },
                    xmiType = "uml:ActivityPartition",
                    rawId = partition.id,
                )
            val label = "activity partition '${warnings.safe(partition.name.ifEmpty { partition.id })}'"
            registerNode(partition.id, xml, true)
            if (partition.name.isNotEmpty()) {
                setAttribute(
                    xml,
                    "name",
                    cut(text = partition.name, max = UmlActivityPartition.MAX_NAME_CHARS),
                    label,
                )
            }
            if (partition.isDimension) xml.attributes += "isDimension" to "true"
            if (partition.isExternal) xml.attributes += "isExternal" to "true"
            (parent ?: content.shell.node).add(xml)
            xmlById[partition.id] = xml
            partition.representsId?.let { pendingRepresents += Triple(xml, partition.id, it) }
            for (edgeId in partition.edgeIds.take(UmlActivityPartition.MAX_EDGES_PER_PARTITION).distinct()) {
                val edge = edgeXml[edgeId]
                if (edge != null) {
                    xml.ref(tag = "edge", target = edge)
                } else {
                    limited(key = "partitionEdge") {
                        warnings.warn(
                            "Activity partition '${warnings.safe(
                                partition.id,
                            )}' names edge '${warnings.safe(edgeId)}' of no exported edge; left out",
                        )
                    }
                }
            }
        }
        for (node in content.nodes) {
            val xml = nodeXml[node.id] ?: continue
            for (pid in node.partitionIds.take(UmlActivityNode.MAX_PARTITIONS_PER_NODE).distinct()) {
                val partition = xmlById[pid]
                if (partition == null) {
                    limited(key = "member") {
                        warnings.warn(
                            "Activity node '${warnings.safe(
                                node.id,
                            )}' names partition '${warnings.safe(pid)}' of no exported partition; membership left out",
                        )
                    }
                } else if (memberIds.getOrPut(pid) { HashSet() }.add(node.id)) {
                    partition.ref(tag = "node", target = xml)
                }
            }
        }
    }

    private fun regions(content: Content) {
        val activity = content.shell.activity
        val limit = UmlActivity.MAX_REGIONS
        if (activity.regions.size > limit) {
            warnings.warn("${activity.regions.size - limit} interruptible region(s) beyond the limit of $limit were left out")
        }
        val xmlById = HashMap<String, XNode>()
        val memberIds = HashMap<String, HashSet<String>>()
        for (region in activity.regions.take(limit)) {
            if (region.id in xmlById) {
                warnings.warn("Interruptible region '${warnings.safe(region.id)}' repeats an id and was left out")
                continue
            }
            val xml = XNode(tag = "group", xmiType = "uml:InterruptibleActivityRegion", rawId = region.id)
            val label = "interruptible region '${warnings.safe(region.name.ifEmpty { region.id })}'"
            registerNode(region.id, xml, true)
            if (region.name.isNotEmpty()) {
                setAttribute(
                    xml,
                    "name",
                    cut(text = region.name, max = UmlInterruptibleRegion.MAX_NAME_CHARS),
                    label,
                )
            }
            content.shell.node.add(xml)
            xmlById[region.id] = xml
            for (edgeId in region.interruptingEdgeIds.take(UmlInterruptibleRegion.MAX_INTERRUPTING_EDGES).distinct()) {
                val edge = edgeXml[edgeId]
                if (edge == null) {
                    limited(key = "interrupting") {
                        warnings.warn(
                            "Interruptible region '${warnings.safe(
                                region.id,
                            )}' names interrupting edge '${warnings.safe(edgeId)}' of no exported edge; left out",
                        )
                    }
                } else {
                    xml.ref(tag = "interruptingEdge", target = edge)
                }
            }
        }
        for (node in content.nodes) {
            val xml = nodeXml[node.id] ?: continue
            for (rid in node.regionIds.take(UmlActivityNode.MAX_REGIONS_PER_NODE).distinct()) {
                val region = xmlById[rid]
                if (region == null) {
                    limited(key = "regionMember") {
                        warnings.warn(
                            "Activity node '${warnings.safe(
                                node.id,
                            )}' names region '${warnings.safe(rid)}' of no exported region; membership left out",
                        )
                    }
                } else if (memberIds.getOrPut(rid) { HashSet() }.add(node.id)) {
                    region.ref(tag = "node", target = xml)
                }
            }
        }
    }

    /**
     * Wave D1: the exception handlers of an activity as `uml:ExceptionHandler` children (`handler`) of the protected
     * node, with `handlerBody`, `exceptionInput` and one `exceptionType` per type name. Handlers that name nodes or a pin
     * of no exported element are reported once and left out. Bounded by [UmlExceptionHandler.MAX_PER_ACTIVITY].
     */
    private fun exceptionHandlers(content: Content) {
        val handlers = content.shell.activity.exceptionHandlers
        val limit = UmlExceptionHandler.MAX_PER_ACTIVITY
        if (handlers.size > limit) warnings.warn("${handlers.size - limit} exception handler(s) beyond the limit of $limit were left out")
        val seen = HashSet<String>()
        for (handler in handlers.take(limit)) {
            val label = "exception handler '${warnings.safe(handler.id)}'"
            if (!seen.add(handler.id)) {
                warnings.warn("$label repeats an id and was left out")
                continue
            }
            val protectedXml = nodeXml[handler.protectedNodeId]
            val bodyXml = nodeXml[handler.handlerBodyId]
            val pinXml = pinXml[handler.exceptionInputPinId]
            if (protectedXml == null || bodyXml == null || pinXml == null) {
                warnings.warn("$label names a node or pin of no exported element and was left out")
                continue
            }
            val xml = XNode(tag = "handler", xmiType = "uml:ExceptionHandler", rawId = handler.id)
            registerNode(handler.id, xml, false)
            xml.ref(tag = "handlerBody", target = bodyXml)
            xml.ref(tag = "exceptionInput", target = pinXml)
            handler.exceptionTypes.take(UmlExceptionHandler.MAX_EXCEPTION_TYPES).forEachIndexed { index, name ->
                if (name.isBlank()) return@forEachIndexed
                xml.ref(
                    tag = "exceptionType",
                    target = exceptionTypeNode(handler.id, index + 1, name.take(UmlExceptionHandler.MAX_TYPE_NAME_CHARS)),
                )
            }
            protectedXml.add(xml)
        }
    }

    // ── Behaviors and nesting ───────────────────────────────────────────────────

    private fun resolveCalls() {
        for ((call, calledId) in pendingCalls) {
            val target = activityXml[calledId]
            if (target == null) {
                limited(key = "callTarget") {
                    warnings.warn("Call behavior action '${warnings.safe(call.rawId)}' names no exported activity; behavior left out")
                }
            } else {
                call.ref(tag = "behavior", target = target)
            }
        }
        pendingCalls.clear()
    }

    /** An inner activity becomes an `ownedBehavior` of its outer activity; a cycle or a too deep chain stays at the top. */
    private fun nest(
        shells: List<Shell>,
        grouped: Boolean,
    ) {
        if (!grouped) return
        val byId = ActivityFrames.activitiesById(shells.map { it.activity })
        for (shell in shells) {
            val ownerId = shell.activity.ownerActivityId ?: continue
            val outer = activityXml[ownerId]
            if (outer == null) {
                warnings.warn("Activity '${warnings.safe(shell.activity.name)}' names an unknown outer activity; exported at the top level")
                continue
            }
            if (outer === shell.node || ActivityFrames.depth(activity = shell.activity, byId = byId) > UmlActivity.MAX_NESTING_DEPTH) {
                warnings.warn(
                    "Activity '${warnings.safe(shell.activity.name)}' is nested in a cycle or too deeply; exported at the top level",
                )
                continue
            }
            shell.parent.children.remove(XChild.Element(shell.node))
            shell.node.tag = "ownedBehavior"
            outer.add(shell.node)
        }
    }

    // ── Helpers ─────────────────────────────────────────────────────────────────

    /** At most [MAX_PER_KIND] warnings per [key]; Warnings caps the total anyway, this saves building the text. */
    private inline fun limited(
        key: String,
        warn: () -> Unit,
    ) {
        val n = warned.merge(key, 1, Int::plus) ?: 1
        if (n <= MAX_PER_KIND) warn()
    }

    /** Shortens to [max] characters without cutting a surrogate pair. */
    private fun cut(
        text: String,
        max: Int,
    ): String {
        if (text.length <= max) return text
        val end = if (Character.isHighSurrogate(text[max - 1])) max - 1 else max
        return text.substring(0, end)
    }

    private companion object {
        const val MAX_PER_KIND = 20
        const val OPAQUE_ACTION = "uml:OpaqueAction"
        const val CALL_BEHAVIOR_ACTION = "uml:CallBehaviorAction"
        const val STRUCTURED = "uml:StructuredActivityNode"
        const val EXPANSION_REGION = "uml:ExpansionRegion"
    }
}
