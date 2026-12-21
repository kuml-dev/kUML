package dev.kuml.io.xmi.reader

import dev.kuml.io.xmi.OmgXmi
import dev.kuml.io.xmi.Warnings
import dev.kuml.uml.PseudostateKind
import dev.kuml.uml.UmlFinalState
import dev.kuml.uml.UmlPseudostate
import dev.kuml.uml.UmlRegion
import dev.kuml.uml.UmlState
import dev.kuml.uml.UmlStateMachine
import dev.kuml.uml.UmlTimer
import dev.kuml.uml.UmlTransition
import dev.kuml.uml.UmlVertex
import dev.kuml.uml.Visibility

private val MACHINE_ATTRIBUTES = setOf("name", "visibility", "isReentrant", "isAbstract", "isLeaf")
private val STATE_ATTRIBUTES =
    setOf("name", "visibility", "isComposite", "isOrthogonal", "isSimple", "isSubmachineState", "submachine")
private val VERTEX_ATTRIBUTES = setOf("name", "visibility")
private val PSEUDOSTATE_ATTRIBUTES = setOf("name", "visibility", "kind")
private val TRANSITION_ATTRIBUTES = setOf("name", "visibility", "kind", "source", "target")

private val AFTER_MS = Regex("^-?\\d{1,18} ms$")
private val AT_EPOCH = Regex("^-?\\d{1,18}$")

/** A region on the explicit stack: its children are consumed one by one, the vertices are collected bottom up. */
private class RegionFrame(
    val element: XElement,
    val depth: Int,
    val owner: StateFrame?,
) {
    val queue = ArrayDeque(element.children)
    val vertices = ArrayList<UmlVertex>()
}

private class StateFrame(
    val element: XElement,
    val id: String,
    val name: String,
    val visibility: Visibility,
    val entry: String?,
    val exit: String?,
    val doActivity: String?,
    val invariant: String?,
    val parentRegion: RegionFrame,
    val pending: ArrayDeque<XElement>,
) {
    val done = ArrayList<Pair<XElement, List<UmlVertex>>>()
}

private class EventReading(
    val text: String?,
    val timer: UmlTimer?,
)

/**
 * State machines of an OMG XMI document (UML 2.5.1 `StateMachine`, `Region`, `State`, `FinalState`, `Pseudostate`,
 * `Transition`). The region tree is read with an explicit stack (hostile input may nest deeply), the whole document shares
 * the vertex and transition budgets, and event lookups are map lookups cached per event element.
 */
internal class OmgImportStateMachines(
    private val limits: OmgXmiReadLimits,
    private val warnings: Warnings,
    private val index: OmgImportIndex,
    private val profiles: OmgImportProfiles,
    private val idOf: (element: XElement, ownerId: String, hint: String) -> String,
    private val chargeCopied: (chars: Int) -> Unit,
    private val checkAttributes: (element: XElement, known: Set<String>) -> Unit,
    private val kindOf: (element: XElement) -> String,
    private val visibility: (element: XElement, label: () -> String) -> Visibility,
    private val addComment: (element: XElement, ownerId: String) -> Unit,
) {
    /** Event and signal elements a trigger used; the builder reports the rest as left out. */
    val consumed: MutableSet<XElement> = HashSet()

    private var verticesLeft = limits.maxStateVertices.toLong()
    private var transitionsLeft = limits.maxTransitions.toLong()
    private val vertexIds = HashSet<String>()
    private val transitionIds = HashSet<String>()
    private val events = HashMap<XElement, EventReading>()

    fun machine(
        element: XElement,
        ownerId: String,
    ): UmlStateMachine {
        val name = element.attr(localName = "name").orEmpty()
        val id = idOf(element, ownerId, name.ifEmpty { "stateMachine" })
        val label = "state machine '${warnings.safe(name)}'"
        checkAttributes(element, MACHINE_ATTRIBUTES)
        val regions = ArrayList<XElement>()
        for (child in element.children) {
            if (child.nsUri.isNotEmpty()) {
                warnings.ignored(kindOf(child))
                continue
            }
            when (child.localName) {
                "region" -> regions += child
                "connectionPoint" -> warnings.leftOut("uml:Pseudostate (connection point)")
                "ownedComment" -> addComment(child, id)
                else -> warnings.leftOut(kindOf(child))
            }
        }
        if (regions.isEmpty()) warnings.warn("$label has no region; imported empty")
        if (regions.size > 1) {
            warnings.warn("$label: orthogonal regions of a state machine are not in the kUML metamodel; merged into one")
        }
        val vertexIdByElement = HashMap<XElement, String>()
        val leftOutVertices = HashSet<XElement>()
        val transitionElements = ArrayList<XElement>()
        val vertices =
            readRegions(
                topRegions = regions,
                machineId = id,
                vertexIdByElement = vertexIdByElement,
                leftOutVertices = leftOutVertices,
                transitionElements = transitionElements,
            )
        val transitions = ArrayList<UmlTransition>(transitionElements.size)
        for (t in transitionElements) {
            transition(element = t, machineId = id, vertexIdByElement = vertexIdByElement, leftOutVertices = leftOutVertices)?.let {
                transitions +=
                    it
            }
        }
        return UmlStateMachine(
            id = id,
            name = name,
            visibility = visibility(element) { label },
            vertices = vertices,
            transitions = transitions,
            appliedStereotypes = profiles.appliedFor(element.xmiAttr("id")),
        )
    }

    // ── region tree ────────────────────────────────────────────────────────────

    private fun readRegions(
        topRegions: List<XElement>,
        machineId: String,
        vertexIdByElement: MutableMap<XElement, String>,
        leftOutVertices: MutableSet<XElement>,
        transitionElements: MutableList<XElement>,
    ): List<UmlVertex> {
        val result = ArrayList<UmlVertex>()
        val topPending = ArrayDeque(topRegions)
        val stack = ArrayDeque<RegionFrame>()

        fun pushRegion(
            region: XElement,
            depth: Int,
            owner: StateFrame?,
        ) {
            if (depth > limits.maxStateDepth) {
                throw OmgXmiImportException(message = "state machine regions are nested deeper than ${limits.maxStateDepth} levels")
            }
            stack.addLast(RegionFrame(element = region, depth = depth, owner = owner))
        }

        fun completeState(state: StateFrame) {
            val built = buildState(state)
            state.parentRegion.vertices += built
        }

        fun nextTop() {
            val next = topPending.removeFirstOrNull()
            if (next != null) pushRegion(next, 1, null)
        }
        nextTop()
        while (stack.isNotEmpty()) {
            val frame = stack.last()
            val child = frame.queue.removeFirstOrNull()
            if (child == null) {
                stack.removeLast()
                val owner = frame.owner
                if (owner == null) {
                    result += frame.vertices
                    nextTop()
                } else {
                    owner.done += frame.element to frame.vertices
                    val next = owner.pending.removeFirstOrNull()
                    if (next != null) pushRegion(next, frame.depth, owner) else completeState(owner)
                }
                continue
            }
            if (child.nsUri.isNotEmpty()) {
                warnings.ignored(kindOf(child))
                continue
            }
            when (child.localName) {
                "subvertex" -> {
                    val state =
                        subvertex(
                            element = child,
                            machineId = machineId,
                            parent = frame,
                            vertexIdByElement = vertexIdByElement,
                            leftOutVertices = leftOutVertices,
                        )
                    if (state != null) {
                        val next = state.pending.removeFirstOrNull()
                        if (next != null) pushRegion(next, frame.depth + 1, state) else completeState(state)
                    }
                }
                "transition" -> {
                    transitionsLeft--
                    if (transitionsLeft < 0) {
                        throw OmgXmiImportException(message = "more than ${limits.maxTransitions} transitions in the document")
                    }
                    transitionElements += child
                }
                else -> warnings.leftOut(kindOf(child))
            }
        }
        return result
    }

    /** Reads one `subvertex`. Simple vertices go straight into [parent]; a state with regions is returned to be descended into. */
    private fun subvertex(
        element: XElement,
        machineId: String,
        parent: RegionFrame,
        vertexIdByElement: MutableMap<XElement, String>,
        leftOutVertices: MutableSet<XElement>,
    ): StateFrame? {
        verticesLeft--
        if (verticesLeft < 0) throw OmgXmiImportException(message = "more than ${limits.maxStateVertices} states in the document")
        val type = element.xmiType?.takeIf { it.nsUri == OmgXmi.UML_NS }?.localName
        val name = element.attr(localName = "name").orEmpty()
        if (type != "State" && type != "FinalState" && type != "Pseudostate") {
            warnings.leftOut(kindOf(element))
            leftOutVertices += element
            return null
        }
        val kind = if (type == "Pseudostate") (element.attr(localName = "kind") ?: "initial") else null
        val pseudoKind = kind?.let { pseudostateKind(it) }
        if (type == "Pseudostate" && pseudoKind == null) {
            warnings.leftOut("uml:Pseudostate kind=${warnings.safe(kind.orEmpty())}")
            leftOutVertices += element
            return null
        }
        val id = idOf(element, machineId, name.ifEmpty { "state" })
        if (!vertexIds.add(id)) {
            warnings.warn("state '${warnings.safe(id)}' was left out: its xmi:id is already used by another state")
            leftOutVertices += element
            return null
        }
        vertexIdByElement[element] = id
        val label = "state '${warnings.safe(name)}'"
        when (type) {
            "FinalState" -> {
                checkAttributes(element, VERTEX_ATTRIBUTES)
                checkChildren(element = element, ownerId = id)
                parent.vertices +=
                    UmlFinalState(id = id, name = name, visibility = visibility(element) { label })
                return null
            }
            "Pseudostate" -> {
                checkAttributes(element, PSEUDOSTATE_ATTRIBUTES)
                checkChildren(element = element, ownerId = id)
                parent.vertices +=
                    UmlPseudostate(id = id, name = name, visibility = visibility(element) { label }, kind = pseudoKind!!)
                return null
            }
        }
        checkAttributes(element, STATE_ATTRIBUTES)
        var entry: String? = null
        var exit: String? = null
        var doActivity: String? = null
        var invariant: String? = null
        val regions = ArrayDeque<XElement>()
        if (element.attr(localName = "submachine") != null) warnings.warn("$label: submachine reference not imported; read as simple state")
        for (child in element.children) {
            if (child.nsUri.isNotEmpty()) {
                warnings.ignored(kindOf(child))
                continue
            }
            when (child.localName) {
                "entry" -> entry = behaviourText(element = child, label = label)
                "exit" -> exit = behaviourText(element = child, label = label)
                "doActivity" -> doActivity = behaviourText(element = child, label = label)
                "stateInvariant" -> invariant = constraintText(child)
                "region" -> regions.addLast(child)
                "submachine" -> warnings.warn("$label: submachine reference not imported; read as simple state")
                "ownedComment" -> addComment(child, id)
                else -> warnings.leftOut(kindOf(child))
            }
        }
        return StateFrame(
            element = element,
            id = id,
            name = name,
            visibility = visibility(element) { label },
            entry = entry,
            exit = exit,
            doActivity = doActivity,
            invariant = invariant,
            parentRegion = parent,
            pending = regions,
        )
    }

    private fun checkChildren(
        element: XElement,
        ownerId: String,
    ) {
        for (child in element.children) {
            when {
                child.nsUri.isNotEmpty() -> warnings.ignored(kindOf(child))
                child.localName == "ownedComment" -> addComment(child, ownerId)
                else -> warnings.leftOut(kindOf(child))
            }
        }
    }

    private fun pseudostateKind(kind: String): PseudostateKind? =
        when (kind) {
            "initial" -> PseudostateKind.INITIAL
            "choice" -> PseudostateKind.CHOICE
            "fork" -> PseudostateKind.FORK
            "join" -> PseudostateKind.JOIN
            "junction" -> PseudostateKind.JUNCTION
            "shallowHistory" -> PseudostateKind.SHALLOW_HISTORY
            "deepHistory" -> PseudostateKind.DEEP_HISTORY
            else -> null
        }

    /** Sorts the finished regions of a state into the implicit `substates` region and explicit regions. */
    private fun buildState(state: StateFrame): UmlState {
        // The writer maps `::` to `.` in ids, so the implicit region of state `s` is written as `s.region`.
        val implicitIds = setOf("${state.id}.region", "${state.id}::region")
        var substates: List<UmlVertex> = emptyList()
        var implicitTaken = false
        val explicit = ArrayList<UmlRegion>()
        val single = state.done.size == 1
        for ((region, vertices) in state.done) {
            val regionName = region.attr(localName = "name")
            val isImplicit =
                !implicitTaken && (region.xmiAttr("id") in implicitIds || (single && regionName.isNullOrEmpty()))
            if (isImplicit) {
                substates = vertices
                implicitTaken = true
            } else {
                if (single && !regionName.isNullOrEmpty()) {
                    warnings.warn(
                        "state '${warnings.safe(state.name)}' has a single named region '${warnings.safe(regionName)}', kept as an " +
                            "explicit region; its substates and transitions are not printed in the script (only a // TODO line)",
                    )
                }
                if (region.xmiAttr("id") in implicitIds) {
                    warnings.warn(
                        "state '${warnings.safe(state.name)}' has several implicit regions; the further ones are read as explicit",
                    )
                }
                explicit +=
                    UmlRegion(
                        id = idOf(region, state.id, regionName?.takeIf { it.isNotEmpty() } ?: "region"),
                        name = regionName?.takeIf { it.isNotEmpty() },
                        vertices = vertices,
                    )
            }
        }
        return UmlState(
            id = state.id,
            name = state.name,
            visibility = state.visibility,
            entry = state.entry,
            exit = state.exit,
            doActivity = state.doActivity,
            substates = substates,
            appliedStereotypes = profiles.appliedFor(state.element.xmiAttr("id")),
            regions = explicit,
            invariant = state.invariant,
        )
    }

    // ── texts ──────────────────────────────────────────────────────────────────

    private fun bodyOf(element: XElement): String? =
        element
            .childNamed("body")
            ?.text
            ?.toString()
            ?.takeIf { it.isNotBlank() }
            ?: element.attr(localName = "body")?.takeIf { it.isNotBlank() }
            ?: element.attr(localName = "value")?.takeIf { it.isNotBlank() }

    private fun behaviourText(
        element: XElement,
        label: String,
    ): String? {
        val type = element.xmiType
        if (type != null && !(type.nsUri == OmgXmi.UML_NS && type.localName == "OpaqueBehavior")) {
            warnings.warn("$label: behaviour of kind ${kindOf(element)} read as text")
        }
        val text = bodyOf(element) ?: element.attr(localName = "name")?.takeIf { it.isNotBlank() }
        if (text == null && element.xmiAttr("idref") != null) warnings.ignored("behaviour reference")
        return text
    }

    /** Body of a constraint: its `specification` child, or the constraint itself when a tool wrote the text there. */
    private fun constraintText(constraint: XElement): String? {
        val spec = constraint.childNamed("specification") ?: return null
        return bodyOf(spec)
    }

    // ── transitions ────────────────────────────────────────────────────────────

    private fun transition(
        element: XElement,
        machineId: String,
        vertexIdByElement: Map<XElement, String>,
        leftOutVertices: Set<XElement>,
    ): UmlTransition? {
        val id = idOf(element, machineId, "transition")
        val label = "transition '${warnings.safe(id)}'"
        checkAttributes(element, TRANSITION_ATTRIBUTES)
        val kind = element.attr(localName = "kind")
        if (kind != null && kind != "external") warnings.warn("$label: transition kind '${warnings.safe(kind)}' read as external")
        val source =
            vertexOf(
                transition = element,
                feature = "source",
                label = label,
                vertexIdByElement = vertexIdByElement,
                leftOutVertices = leftOutVertices,
            )
        val target =
            vertexOf(
                transition = element,
                feature = "target",
                label = label,
                vertexIdByElement = vertexIdByElement,
                leftOutVertices = leftOutVertices,
            )
        var trigger: String? = null
        var timer: UmlTimer? = null
        var guard: String? = null
        var guardIsProse = false
        var effect: String? = null
        var triggers = 0
        for (child in element.children) {
            if (child.nsUri.isNotEmpty()) {
                warnings.ignored(kindOf(child))
                continue
            }
            when (child.localName) {
                "trigger" ->
                    if (++triggers == 1) {
                        triggerOf(trigger = child, label = label).let { (t, tm) ->
                            trigger = t
                            timer = tm
                        }
                    }
                "guard" -> {
                    guard = constraintText(child)
                    val language =
                        child.childNamed("specification")?.let {
                            it.childNamed("language")?.textValue()
                                ?: it.attr(localName = "language")
                        }
                    guardIsProse = guard != null && language.equals("natural language", ignoreCase = true)
                }
                "effect" -> effect = behaviourText(element = child, label = label)
                "ownedComment" -> addComment(child, id)
                "source", "target" -> Unit
                else -> warnings.leftOut(kindOf(child))
            }
        }
        if (triggers > 1) warnings.warn("$label: ${triggers - 1} further trigger(s) left out")
        if (source == null || target == null) return null
        if (!transitionIds.add(id)) {
            warnings.warn("$label was left out: its xmi:id is already used by another transition")
            return null
        }
        return UmlTransition(
            id = id,
            sourceId = source,
            targetId = target,
            trigger = trigger,
            guard = guard,
            effect = effect,
            appliedStereotypes = profiles.appliedFor(element.xmiAttr("id")),
            timer = timer,
            guardIsProse = guardIsProse,
        )
    }

    private fun vertexOf(
        transition: XElement,
        feature: String,
        label: String,
        vertexIdByElement: Map<XElement, String>,
        leftOutVertices: Set<XElement>,
    ): String? {
        val ref = index.ref(owner = transition, feature = feature) { label }
        when (ref) {
            is Ref.Id -> {
                vertexIdByElement[ref.element]?.let { return it }
                val why =
                    if (ref.element in leftOutVertices) {
                        "a vertex that was not imported"
                    } else {
                        "an element that is not a vertex of this state machine"
                    }
                warnings.warn("$label was left out: its $feature is $why")
            }
            null -> warnings.warn("$label was left out: it has no $feature")
            is Ref.Dangling -> warnings.warn("$label was left out: its $feature does not resolve")
            else -> warnings.warn("$label was left out: its $feature is not a vertex of this document")
        }
        return null
    }

    private fun triggerOf(
        trigger: XElement,
        label: String,
    ): Pair<String?, UmlTimer?> {
        val name = trigger.attr(localName = "name")?.takeIf { it.isNotEmpty() }
        val ref = index.ref(owner = trigger, feature = "event") { label }
        val reading = (ref as? Ref.Id)?.let { readEvent(it.element) }
        val timer = reading?.timer
        if (timer != null) {
            if (name != null) warnings.warn("$label: the name of a timed trigger is left out")
            return null to timer
        }
        if (name != null) return name to null
        val text = reading?.text ?: return null to null
        chargeCopied(text.length)
        return text to null
    }

    private fun readEvent(event: XElement): EventReading =
        events.getOrPut(event) {
            consumed += event
            val type = event.xmiType?.takeIf { it.nsUri == OmgXmi.UML_NS }?.localName
            val name = event.attr(localName = "name")?.takeIf { it.isNotEmpty() }
            when (type) {
                "SignalEvent" -> {
                    val signal = (index.ref(owner = event, feature = "signal") { "signal event" } as? Ref.Id)?.element
                    signal?.let { consumed += it }
                    EventReading(text = name ?: signal?.attr(localName = "name")?.takeIf { it.isNotEmpty() }, timer = null)
                }
                "TimeEvent" -> timeEvent(event = event, name = name)
                "CallEvent", "ChangeEvent", "AnyReceiveEvent" -> {
                    warnings.warn("event kind ${kindOf(event)} read as trigger text")
                    EventReading(text = name, timer = null)
                }
                else -> {
                    consumed -= event
                    warnings.warn("trigger event of kind ${kindOf(event)} read as trigger text")
                    EventReading(text = name, timer = null)
                }
            }
        }

    private fun timeEvent(
        event: XElement,
        name: String?,
    ): EventReading {
        val expr = event.childNamed("when")?.let { w -> w.childNamed("expr")?.let { bodyOf(it) } ?: bodyOf(w) }?.trim()
        val relative = event.attr(localName = "isRelative") == "true"
        if (expr != null) {
            if (relative && AFTER_MS.matches(expr)) {
                expr.removeSuffix(" ms").toLongOrNull()?.let { return EventReading(text = null, timer = UmlTimer.After(it)) }
            }
            if (!relative && AT_EPOCH.matches(expr)) {
                expr.toLongOrNull()?.let { return EventReading(text = null, timer = UmlTimer.At(it)) }
            }
        }
        warnings.warn("time event is not in milliseconds; read as trigger text")
        return EventReading(text = name ?: expr, timer = null)
    }
}
