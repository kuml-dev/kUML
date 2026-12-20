package dev.kuml.io.xmi

import dev.kuml.uml.AppliedStereotype
import dev.kuml.uml.PseudostateKind
import dev.kuml.uml.UmlFinalState
import dev.kuml.uml.UmlNamedElement
import dev.kuml.uml.UmlPseudostate
import dev.kuml.uml.UmlState
import dev.kuml.uml.UmlStateMachine
import dev.kuml.uml.UmlTimer
import dev.kuml.uml.UmlTransition
import dev.kuml.uml.UmlVertex

/**
 * Maps the state machines of a kUML model to UML 2.5.1 `StateMachine`, `Region`, `State`, `Pseudostate`,
 * `FinalState` and `Transition` nodes (UML-0086). The builder borrows the registration, naming, sanitising and
 * stereotype services of [OmgModelBuilder], so ids, dependencies, comments and stereotypes keep working.
 *
 * Triggers become a `SignalEvent` on a synthetic `Signal` of the trigger's name, timers a `TimeEvent`. The events
 * and signals are collected in [events] and belong into the model root.
 */
internal class OmgStateMachineBuilder(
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
) {
    /** Signals and events written for triggers and timers; to be added to the model root. */
    val events = mutableListOf<XNode>()

    private val signalByName = HashMap<String, XNode>()
    private val eventBySignalName = HashMap<String, XNode>()
    private var counter = 0

    /** A region on the way up to the machine; [parent] is the region that contains the owning state. */
    private class Ctx(
        val node: XNode,
        val parent: Ctx?,
    )

    private fun register(
        id: String,
        node: XNode,
        isNamed: Boolean,
    ) = registerNode(id, node, isNamed)

    private fun named(
        node: XNode,
        element: UmlNamedElement,
        label: String,
    ) = nameNode(node, element, label)

    private fun sanitize(
        value: String,
        label: String,
    ): String = sanitizeText(value, label)

    private fun stereotypes(
        label: String,
        names: List<String>,
        applied: List<AppliedStereotype>,
        node: XNode?,
        metaclass: String?,
    ) = applyStereotypes(label, names, applied, node, metaclass)

    private fun flagName(
        node: XNode,
        name: String,
        value: String,
        label: String,
    ) = setAttribute(node, name, value, label)

    fun fill(
        machine: UmlStateMachine,
        node: XNode,
        depth: Int,
    ) {
        val label = "state machine '${warnings.safe(machine.name)}'"
        val top = XNode(tag = "region", xmiType = "uml:Region", rawId = "${machine.id}::region")
        node.add(top)
        val topCtx = Ctx(node = top, parent = null)
        val vertexCtx = HashMap<String, Ctx>()
        val vertexNode = HashMap<String, XNode>()
        vertices(
            vertices = machine.vertices,
            ctx = topCtx,
            vertexCtx = vertexCtx,
            vertexNode = vertexNode,
            depth = depth,
        )
        machine.transitions.forEach {
            transition(machineLabel = label, transition = it, vertexCtx = vertexCtx, vertexNode = vertexNode)
        }
    }

    private fun vertices(
        vertices: List<UmlVertex>,
        ctx: Ctx,
        vertexCtx: MutableMap<String, Ctx>,
        vertexNode: MutableMap<String, XNode>,
        depth: Int,
    ) {
        if (depth > OmgXmi.MAX_PACKAGE_DEPTH) {
            throw OmgXmiUnsupportedModelException(
                message = "State machines are nested deeper than ${OmgXmi.MAX_PACKAGE_DEPTH} levels.",
                unsupported = emptyMap(),
            )
        }
        for (vertex in vertices) {
            val result =
                when (vertex) {
                    is UmlState -> state(state = vertex, ctx = ctx, vertexCtx = vertexCtx, vertexNode = vertexNode, depth = depth)
                    is UmlFinalState -> {
                        val node = XNode(tag = "subvertex", xmiType = "uml:FinalState", rawId = vertex.id)
                        val label = "final state '${warnings.safe(vertex.name)}'"
                        register(id = vertex.id, node = node, isNamed = true)
                        named(node = node, element = vertex, label = label)
                        stereotypes(label = label, names = vertex.stereotypes, applied = emptyList(), node = null, metaclass = null)
                        node
                    }
                    is UmlPseudostate -> {
                        val node = XNode(tag = "subvertex", xmiType = "uml:Pseudostate", rawId = vertex.id)
                        val label = "pseudostate '${warnings.safe(vertex.name)}'"
                        register(id = vertex.id, node = node, isNamed = true)
                        named(node = node, element = vertex, label = label)
                        node.attributes += "kind" to kindOf(vertex.kind)
                        stereotypes(label = label, names = vertex.stereotypes, applied = emptyList(), node = null, metaclass = null)
                        node
                    }
                }
            ctx.node.add(result)
            vertexCtx.putIfAbsent(vertex.id, ctx)
            vertexNode.putIfAbsent(vertex.id, result)
        }
    }

    private fun kindOf(kind: PseudostateKind): String =
        when (kind) {
            PseudostateKind.INITIAL -> "initial"
            PseudostateKind.CHOICE -> "choice"
            PseudostateKind.FORK -> "fork"
            PseudostateKind.JOIN -> "join"
            PseudostateKind.JUNCTION -> "junction"
            PseudostateKind.SHALLOW_HISTORY -> "shallowHistory"
            PseudostateKind.DEEP_HISTORY -> "deepHistory"
        }

    private fun state(
        state: UmlState,
        ctx: Ctx,
        vertexCtx: MutableMap<String, Ctx>,
        vertexNode: MutableMap<String, XNode>,
        depth: Int,
    ): XNode {
        val node = XNode(tag = "subvertex", xmiType = "uml:State", rawId = state.id)
        val label = "state '${warnings.safe(state.name)}'"
        register(id = state.id, node = node, isNamed = true)
        named(node = node, element = state, label = label)
        stereotypes(label = label, names = state.stereotypes, applied = state.appliedStereotypes, node = node, metaclass = "State")
        behaviour(owner = node, tag = "entry", text = state.entry, rawId = "${state.id}::entry", label = label)
        behaviour(owner = node, tag = "exit", text = state.exit, rawId = "${state.id}::exit", label = label)
        behaviour(owner = node, tag = "doActivity", text = state.doActivity, rawId = "${state.id}::doActivity", label = label)
        state.invariant?.takeIf { it.isNotBlank() }?.let { invariant(owner = node, id = state.id, text = it, label = label) }
        if (state.substates.isNotEmpty()) {
            region(
                owner = node,
                rawId = "${state.id}::region",
                name = null,
                content = state.substates,
                outer = ctx,
                vertexCtx = vertexCtx,
                vertexNode = vertexNode,
                depth = depth,
                label = label,
            )
        }
        for (region in state.regions) {
            region(
                owner = node,
                rawId = region.id,
                name = region.name,
                content = region.vertices,
                outer = ctx,
                vertexCtx = vertexCtx,
                vertexNode = vertexNode,
                depth = depth,
                label = label,
            )
        }
        return node
    }

    private fun region(
        owner: XNode,
        rawId: String,
        name: String?,
        content: List<UmlVertex>,
        outer: Ctx,
        vertexCtx: MutableMap<String, Ctx>,
        vertexNode: MutableMap<String, XNode>,
        depth: Int,
        label: String,
    ) {
        val region = XNode(tag = "region", xmiType = "uml:Region", rawId = rawId)
        if (!name.isNullOrEmpty()) flagName(node = region, name = "name", value = name, label = label)
        owner.add(region)
        vertices(
            vertices = content,
            ctx = Ctx(node = region, parent = outer),
            vertexCtx = vertexCtx,
            vertexNode = vertexNode,
            depth = depth + 1,
        )
    }

    private fun behaviour(
        owner: XNode,
        tag: String,
        text: String?,
        rawId: String,
        label: String,
    ) {
        if (text.isNullOrBlank()) return
        val node = XNode(tag = tag, xmiType = "uml:OpaqueBehavior", rawId = rawId)
        node.children += XChild.Text(tag = "body", value = sanitize(value = text, label = label))
        owner.add(node)
    }

    private fun invariant(
        owner: XNode,
        id: String,
        text: String,
        label: String,
    ) {
        val constraint = XNode(tag = "stateInvariant", xmiType = "uml:Constraint", rawId = "$id::invariant")
        constraint.ref(tag = "constrainedElement", target = owner)
        constraint.add(
            opaqueExpression(
                tag = "specification",
                rawId = "$id::invariant::specification",
                body = text,
                language = null,
                label = label,
            ),
        )
        owner.add(constraint)
    }

    private fun opaqueExpression(
        tag: String,
        rawId: String,
        body: String,
        language: String?,
        label: String,
    ): XNode {
        val node = XNode(tag = tag, xmiType = "uml:OpaqueExpression", rawId = rawId)
        if (language != null) node.children += XChild.Text(tag = "language", value = language)
        node.children += XChild.Text(tag = "body", value = sanitize(value = body, label = label))
        return node
    }

    private fun transition(
        machineLabel: String,
        transition: UmlTransition,
        vertexCtx: Map<String, Ctx>,
        vertexNode: Map<String, XNode>,
    ) {
        val label = "transition '${warnings.safe(transition.id)}' of $machineLabel"
        val sourceCtx = vertexCtx[transition.sourceId]
        val targetCtx = vertexCtx[transition.targetId]
        val source = vertexNode[transition.sourceId]
        val target = vertexNode[transition.targetId]
        if (sourceCtx == null || targetCtx == null || source == null || target == null) {
            warnings.warn("$label: source or target not found; left out")
            return
        }
        val container = commonRegion(source = sourceCtx, target = targetCtx)
        if (container == null) {
            warnings.warn("$label: source and target share no region; left out")
            return
        }
        val node = XNode(tag = "transition", xmiType = "uml:Transition", rawId = transition.id)
        register(id = transition.id, node = node, isNamed = false)
        countMetadata.invoke(transition.metadata)
        stereotypes(label = label, names = emptyList(), applied = transition.appliedStereotypes, node = node, metaclass = "Transition")
        node.ref(tag = "source", target = source)
        node.ref(tag = "target", target = target)
        trigger(owner = node, transition = transition, label = label)
        transition.guard?.takeIf { it.isNotBlank() }?.let { guard ->
            val constraint = XNode(tag = "guard", xmiType = "uml:Constraint", rawId = "${transition.id}::guard")
            val language = if (transition.guardIsProse) "natural language" else null
            constraint.add(
                opaqueExpression(
                    tag = "specification",
                    rawId = "${transition.id}::guard::specification",
                    body = guard,
                    language = language,
                    label = label,
                ),
            )
            node.add(constraint)
        }
        behaviour(owner = node, tag = "effect", text = transition.effect, rawId = "${transition.id}::effect", label = label)
        container.node.add(node)
    }

    private fun commonRegion(
        source: Ctx,
        target: Ctx,
    ): Ctx? {
        val targetChain = HashSet<Ctx>()
        var t: Ctx? = target
        while (t != null) {
            targetChain += t
            t = t.parent
        }
        var s: Ctx? = source
        while (s != null) {
            if (s in targetChain) return s
            s = s.parent
        }
        return null
    }

    private fun trigger(
        owner: XNode,
        transition: UmlTransition,
        label: String,
    ) {
        val text = transition.trigger?.trim().orEmpty()
        val timer = transition.timer
        if (text.isEmpty() && timer == null) return
        val event =
            if (timer != null) {
                timeEvent(id = transition.id, timer = timer, label = label)
            } else {
                signalEvent(text = text, label = label)
            }
        val trigger = XNode(tag = "trigger", xmiType = "uml:Trigger", rawId = "${transition.id}::trigger")
        if (text.isNotEmpty()) flagName(node = trigger, name = "name", value = text, label = label)
        trigger.ref(tag = "event", target = event)
        owner.add(trigger)
    }

    /**
     * The `uml:SignalEvent` for the signal named by [text] (the part before a parameter list), created once per name
     * together with its `uml:Signal`. Shared with the activity export (wave 79), so a state machine trigger and an
     * accept event action that name the same signal refer to one signal.
     */
    fun signalEvent(
        text: String,
        label: String,
    ): XNode {
        val name = bareSignalName(text)
        return eventBySignalName.getOrPut(name) {
            val index = ++counter
            val signal = signalNode(name = name, label = label, index = index)
            val event = XNode(tag = "packagedElement", xmiType = "uml:SignalEvent", rawId = "signal-event-$index")
            flagName(node = event, name = "name", value = name, label = label)
            event.ref(tag = "signal", target = signal)
            events += event
            event
        }
    }

    /** The `uml:Signal` named [name], created once per name (wave 79: the signal of a send signal action). */
    fun signal(
        name: String,
        label: String,
    ): XNode = signalNode(name = bareSignalName(name), label = label, index = null)

    /** `Foo(x)` names the signal `Foo`; sending and accepting it must meet the same `uml:Signal`. */
    private fun bareSignalName(text: String): String = text.substringBefore('(').trim().ifEmpty { text }

    private fun signalNode(
        name: String,
        label: String,
        index: Int?,
    ): XNode =
        signalByName.getOrPut(name) {
            val node = XNode(tag = "packagedElement", xmiType = "uml:Signal", rawId = "signal-${index ?: ++counter}")
            flagName(node = node, name = "name", value = name, label = label)
            events += node
            node
        }

    /**
     * A `uml:TimeEvent` whose `when` is the free text [text] (wave 79: the trigger of an accept time event action). A
     * text starting with `after` is relative, as in the UML notation `after 5 min`.
     */
    fun textTimeEvent(
        id: String,
        text: String,
        label: String,
    ): XNode {
        val event = XNode(tag = "packagedElement", xmiType = "uml:TimeEvent", rawId = "$id::event")
        if (text.trim().startsWith("after ", ignoreCase = true)) event.attributes += "isRelative" to "true"
        val whenNode = XNode(tag = "when", xmiType = "uml:TimeExpression", rawId = "$id::when")
        whenNode.add(opaqueExpression(tag = "expr", rawId = "$id::when::expr", body = text, language = null, label = label))
        event.add(whenNode)
        events += event
        return event
    }

    private fun timeEvent(
        id: String,
        timer: UmlTimer,
        label: String,
    ): XNode {
        val event = XNode(tag = "packagedElement", xmiType = "uml:TimeEvent", rawId = "$id::event")
        val text =
            when (timer) {
                is UmlTimer.After -> {
                    event.attributes += "isRelative" to "true"
                    "${timer.durationMs} ms"
                }
                is UmlTimer.At -> "${timer.epochMs}"
            }
        val whenNode = XNode(tag = "when", xmiType = "uml:TimeExpression", rawId = "$id::when")
        whenNode.add(opaqueExpression(tag = "expr", rawId = "$id::when::expr", body = text, language = null, label = label))
        event.add(whenNode)
        events += event
        return event
    }
}
