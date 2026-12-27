package dev.kuml.uml.constraint

import dev.kuml.core.model.KumlElement
import dev.kuml.uml.UmlActivityEdge
import dev.kuml.uml.UmlActivityNode
import dev.kuml.uml.UmlPin
import dev.kuml.uml.UmlPinDirection

/**
 * Checks for value pins and action input pins of wave D8 (UML 2.5.1 16.3 `ValuePin`, `ActionInputPin`).
 *
 * Errors:
 *  - `KUML-UML-E094`: a value or an action on an output pin (only input pins take a value).
 *  - `KUML-UML-E095`: a pin that has both a value and a `fromAction`.
 *  - `KUML-UML-E096`: an edge ends at a value pin (a value pin has no incoming edge).
 *  - `KUML-UML-E097`: the `fromAction` does not exist, belongs to another activity, or is no action that may carry pins.
 *  - `KUML-UML-E098`: the `fromAction` does not have exactly one output pin.
 *  - `KUML-UML-E099`: an input pin of the `fromAction` is no action input pin (a value pin or an ordinary pin); use a value
 *    specification action as `fromAction` for a constant.
 *  - `KUML-UML-E100`: an edge touches the `fromAction`.
 *  - `KUML-UML-E101`: the `fromAction` is owned twice (by two pins, or also a child of a structured node).
 *  - `KUML-UML-E102`: the chain of `fromAction`s has a cycle (including a pin that names its own node).
 *  - `KUML-UML-E103`: the chain is deeper than [UmlPin.MAX_FROM_ACTION_DEPTH].
 *  - `KUML-UML-E104`: a value is longer than [UmlActivityNode.MAX_EVENT_TEXT_CHARS] characters.
 *
 * Warnings:
 *  - `KUML-UML-W046`: an edge ends at an action input pin (the pin gets its value from its action, not from a flow).
 *  - `KUML-UML-W048`: the type of the pin and the type of the single output of its `fromAction` differ.
 *
 * Messages name IDs only, shortened. No recursion; the walk over the chain is iterative with an explicit stack.
 */
public object ActivityPinValueChecks {
    public const val VALUE_ON_OUTPUT_PIN: String = "KUML-UML-E094"
    public const val VALUE_AND_FROM_ACTION: String = "KUML-UML-E095"
    public const val VALUE_PIN_INCOMING_EDGE: String = "KUML-UML-E096"
    public const val FROM_ACTION_INVALID: String = "KUML-UML-E097"
    public const val FROM_ACTION_OUTPUT_COUNT: String = "KUML-UML-E098"
    public const val FROM_ACTION_NON_ACTION_INPUT: String = "KUML-UML-E099"
    public const val FROM_ACTION_HAS_EDGE: String = "KUML-UML-E100"
    public const val FROM_ACTION_SHARED: String = "KUML-UML-E101"
    public const val FROM_ACTION_CYCLE: String = "KUML-UML-E102"
    public const val FROM_ACTION_TOO_DEEP: String = "KUML-UML-E103"
    public const val VALUE_TEXT_TOO_LONG: String = "KUML-UML-E104"
    public const val ACTION_INPUT_PIN_INCOMING_EDGE: String = "KUML-UML-W046"
    public const val FROM_ACTION_TYPE_MISMATCH: String = "KUML-UML-W048"

    private const val MAX_NAME = 80

    /** Runs on a flattened element list. */
    public fun check(flat: List<KumlElement>): List<UmlReferenceFinding> {
        val allNodes = flat.filterIsInstance<UmlActivityNode>()
        val owners = allNodes.filter { n -> n.pins.any { it.valueText != null || it.fromActionId != null } }
        if (owners.isEmpty()) return emptyList()
        val byId = HashMap<String, UmlActivityNode>()
        for (n in allNodes) if (n.id !in byId) byId[n.id] = n
        val edges = flat.filterIsInstance<UmlActivityEdge>()
        val incomingByPin = HashMap<String, Int>()
        val touchedNodes = HashSet<String>()
        for (e in edges) {
            e.targetPinId?.let { incomingByPin[it] = (incomingByPin[it] ?: 0) + 1 }
            touchedNodes += e.sourceId
            touchedNodes += e.targetId
        }
        val referenceCount = HashMap<String, Int>()
        for (n in owners) {
            for (p in n.pins.take(UmlPin.MAX_PER_ACTION)) {
                p.fromActionId?.let {
                    referenceCount[it] =
                        (referenceCount[it] ?: 0) + 1
                }
            }
        }
        val buckets = linkedMapOf<String, MutableList<UmlReferenceFinding>>()

        fun add(
            code: String,
            subject: String,
            message: String,
            isError: Boolean = true,
        ) {
            buckets.getOrPut(code) { mutableListOf() } +=
                UmlReferenceFinding(code = code, subjectId = subject, message = message, isError = isError)
        }

        // children[node] = the valid fromActions of the node, in pin order; used by the chain walk below.
        val children = LinkedHashMap<String, List<String>>()
        for (n in owners) {
            val nodeId = n.id.take(MAX_NAME)
            val valid = ArrayList<String>()
            for (p in n.pins.take(UmlPin.MAX_PER_ACTION)) {
                val value = p.valueText
                val from = p.fromActionId
                if (value == null && from == null) continue
                val pinId = p.id.take(MAX_NAME)
                if (p.direction == UmlPinDirection.OUT) {
                    add(
                        VALUE_ON_OUTPUT_PIN,
                        p.id,
                        "Output pin '$pinId' of node '$nodeId' has a value or a fromAction; only input pins can.",
                    )
                    continue
                }
                if (value != null && from != null) {
                    add(VALUE_AND_FROM_ACTION, p.id, "Pin '$pinId' of node '$nodeId' has both a value and a fromAction.")
                }
                if (value != null) {
                    if (value.length > UmlActivityNode.MAX_EVENT_TEXT_CHARS) {
                        add(
                            VALUE_TEXT_TOO_LONG,
                            p.id,
                            "Value of pin '$pinId' is longer than ${UmlActivityNode.MAX_EVENT_TEXT_CHARS} characters.",
                        )
                    }
                    if ((incomingByPin[p.id] ?: 0) > 0) {
                        add(VALUE_PIN_INCOMING_EDGE, p.id, "Value pin '$pinId' of node '$nodeId' has an incoming edge; it must have none.")
                    }
                }
                if (from != null) {
                    if ((incomingByPin[p.id] ?: 0) > 0) {
                        add(
                            ACTION_INPUT_PIN_INCOMING_EDGE,
                            p.id,
                            "Action input pin '$pinId' of node '$nodeId' has an incoming edge; its value comes from its action.",
                            false,
                        )
                    }
                    if (checkFromAction(
                            p = p,
                            owner = n,
                            from = from,
                            byId = byId,
                            touched = touchedNodes,
                            refs = referenceCount,
                            add = ::add,
                        )
                    ) {
                        valid += from
                    }
                }
            }
            if (valid.isNotEmpty()) children[n.id] = valid
        }
        checkChains(children = children, referenced = referenceCount.keys, add = ::add)
        return buckets.entries.flatMap { UmlReferenceChecks.capped(findings = it.value, code = it.key) }
    }

    /** Checks the `fromAction` [from] of pin [p]; returns `true` if the reference is usable for the chain walk. */
    private fun checkFromAction(
        p: UmlPin,
        owner: UmlActivityNode,
        from: String,
        byId: Map<String, UmlActivityNode>,
        touched: Set<String>,
        refs: Map<String, Int>,
        add: (String, String, String, Boolean) -> Unit,
    ): Boolean {
        val pinId = p.id.take(MAX_NAME)
        val fromId = from.take(MAX_NAME)
        val target = byId[from]
        if (from == owner.id) {
            add(FROM_ACTION_CYCLE, p.id, "Pin '$pinId' names its own node '$fromId' as fromAction.", true)
            return false
        }
        if (target == null ||
            target.ownerActivityId != owner.ownerActivityId ||
            !ActivityPinChecks.canCarryPins(target.kind)
        ) {
            add(
                FROM_ACTION_INVALID,
                p.id,
                "fromAction '$fromId' of pin '$pinId' does not exist in the activity, or is no action that carries pins.",
                true,
            )
            return false
        }
        if ((refs[from] ?: 0) > 1) {
            add(FROM_ACTION_SHARED, p.id, "fromAction '$fromId' is the fromAction of more than one pin.", true)
        }
        if (target.parentNodeId != null) {
            add(FROM_ACTION_SHARED, p.id, "fromAction '$fromId' is also a child of a structured node; it must have one owner.", true)
        }
        if (from in touched) {
            add(FROM_ACTION_HAS_EDGE, p.id, "fromAction '$fromId' of pin '$pinId' has an edge; an owned action takes no edge.", true)
        }
        val outputs = target.pins.take(UmlPin.MAX_PER_ACTION).filter { it.direction == UmlPinDirection.OUT }
        if (outputs.size != 1) {
            add(
                FROM_ACTION_OUTPUT_COUNT,
                p.id,
                "fromAction '$fromId' of pin '$pinId' has ${outputs.size} output pins; exactly one is required.",
                true,
            )
        } else {
            val a = p.type?.trim().orEmpty()
            val b =
                outputs
                    .single()
                    .type
                    ?.trim()
                    .orEmpty()
            if (a.isNotEmpty() && b.isNotEmpty() && a != b) {
                add(
                    FROM_ACTION_TYPE_MISMATCH,
                    p.id,
                    "Pin '$pinId' has type '${a.take(MAX_NAME)}' but its fromAction yields '${b.take(MAX_NAME)}'.",
                    false,
                )
            }
        }
        val badInput =
            target.pins
                .take(UmlPin.MAX_PER_ACTION)
                .firstOrNull { it.direction == UmlPinDirection.IN && it.fromActionId == null }
        if (badInput != null) {
            add(
                FROM_ACTION_NON_ACTION_INPUT,
                p.id,
                "Input pin '${badInput.id.take(MAX_NAME)}' of fromAction '$fromId' is no action input pin; " +
                    "use a value specification action as the fromAction for a constant.",
                true,
            )
        }
        return true
    }

    /** Iterative depth-first walk over the fromAction chains: reports cycles (E102) and chains that are too deep (E103). */
    private fun checkChains(
        children: Map<String, List<String>>,
        referenced: Set<String>,
        add: (String, String, String, Boolean) -> Unit,
    ) {
        val state = HashMap<String, Int>() // 1 = on the stack, 2 = done
        val reportedDeep = HashSet<String>()
        // Roots (not owned by any pin) first, then whatever is left (a pure cycle has no root).
        val order = children.keys.filter { it !in referenced } + children.keys.filter { it in referenced }
        for (start in order) {
            if (state[start] != null) continue
            val stack = ArrayList<Pair<String, Int>>() // node and index of the next child to visit
            stack += start to 0
            state[start] = 1
            while (stack.isNotEmpty()) {
                val (node, index) = stack.last()
                val kids = children[node].orEmpty()
                if (index >= kids.size) {
                    state[node] = 2
                    stack.removeAt(stack.lastIndex)
                    continue
                }
                stack[stack.lastIndex] = node to index + 1
                val kid = kids[index]
                when (state[kid]) {
                    1 -> add(FROM_ACTION_CYCLE, kid, "The fromAction chain through '${kid.take(MAX_NAME)}' is a cycle.", true)
                    2 -> Unit
                    else -> {
                        // The start node has depth 0; the kid is at depth stack.size. The walk goes on below the limit (it is
                        // linear) so that the rest of a long chain is not reported again as the start of a chain of its own.
                        if (stack.size > UmlPin.MAX_FROM_ACTION_DEPTH && reportedDeep.add(start)) {
                            add(
                                FROM_ACTION_TOO_DEEP,
                                start,
                                "The fromAction chain below '${start.take(MAX_NAME)}' is deeper than ${UmlPin.MAX_FROM_ACTION_DEPTH}.",
                                true,
                            )
                        }
                        state[kid] = 1
                        stack += kid to 0
                    }
                }
            }
        }
    }
}
