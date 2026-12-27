package dev.kuml.uml.constraint

import dev.kuml.core.model.KumlElement
import dev.kuml.uml.UmlActivityEdge
import dev.kuml.uml.UmlActivityNode
import dev.kuml.uml.UmlActivityNodeKind
import dev.kuml.uml.UmlClause
import dev.kuml.uml.UmlPin
import dev.kuml.uml.UmlPinDirection
import dev.kuml.uml.isStructuredControlKind

/**
 * Checks for the structured control nodes of wave D7 (UML 2.5.1 16.11): conditional node, loop node and sequence node.
 *
 * Errors:
 *  - `KUML-UML-E084`: a control node that is not structured or has an expansion mode; a field that does not belong to the kind of the node.
 *  - `KUML-UML-E085`: a conditional node without clause, a clause without test or body nodes, a repeated clause ID.
 *  - `KUML-UML-E086`: a decider that is no output pin of a node of the test section of its clause or loop.
 *  - `KUML-UML-E087`: a section node that does not exist, is no direct child of the container, or is in more than one section.
 *  - `KUML-UML-E088`: a wrong number of body output pins, or a body output pin that is no output pin of a body node.
 *  - `KUML-UML-E089`: a loop node without test section or decider.
 *  - `KUML-UML-E090`: the input pins of a loop node and its loop variable pins do not match; a loop variable pin that is no output pin of the loop node.
 *  - `KUML-UML-E091`: a predecessor clause that does not exist, or a cycle of predecessor clauses.
 *  - `KUML-UML-E092`: the execution order of a sequence node names a node that is no child, repeats a node, or misses a child.
 *  - `KUML-UML-E093`: a limit is exceeded (clauses, nodes per section, pin IDs per list).
 *
 * Warnings:
 *  - `KUML-UML-W043`: the type of a decider pin is not `Boolean`.
 *  - `KUML-UML-W044`: a conditional node with result pins that is not assured.
 *  - `KUML-UML-W045`: a control flow edge between two children of a sequence node (the order already says it).
 *
 * Messages name IDs only, shortened. No recursion; every list is capped before it is walked.
 */
public object ActivityStructuredControlChecks {
    public const val CONTROL_NODE_STRUCTURE: String = "KUML-UML-E084"
    public const val CONDITIONAL_CLAUSES: String = "KUML-UML-E085"
    public const val DECIDER_INVALID: String = "KUML-UML-E086"
    public const val SECTION_MEMBERSHIP: String = "KUML-UML-E087"
    public const val OUTPUT_COUNT: String = "KUML-UML-E088"
    public const val LOOP_NO_TEST: String = "KUML-UML-E089"
    public const val LOOP_VARIABLE_COUNT: String = "KUML-UML-E090"
    public const val CLAUSE_PREDECESSOR: String = "KUML-UML-E091"
    public const val SEQUENCE_ORDER: String = "KUML-UML-E092"
    public const val LIMIT_EXCEEDED: String = "KUML-UML-E093"
    public const val DECIDER_NOT_BOOLEAN: String = "KUML-UML-W043"
    public const val CONDITIONAL_NOT_ASSURED: String = "KUML-UML-W044"
    public const val SEQUENCE_REDUNDANT_FLOW: String = "KUML-UML-W045"

    private const val MAX_NAME = 80
    private const val MAX_LISTED = 32

    private fun UmlActivityNode.misplacedFields(): List<String> {
        val out = mutableListOf<String>()
        val k = kind
        if (k != UmlActivityNodeKind.CONDITIONAL_NODE) {
            if (clauses.isNotEmpty()) out += "clauses"
            if (isDeterminate) out += "isDeterminate"
            if (isAssured) out += "isAssured"
        }
        if (k != UmlActivityNodeKind.LOOP_NODE) {
            if (setupNodeIds.isNotEmpty()) out += "setupNodeIds"
            if (testNodeIds.isNotEmpty()) out += "testNodeIds"
            if (bodyNodeIds.isNotEmpty()) out += "bodyNodeIds"
            if (isTestedFirst) out += "isTestedFirst"
            if (deciderPinId != null) out += "deciderPinId"
            if (bodyOutputPinIds.isNotEmpty()) out += "bodyOutputPinIds"
            if (loopVariablePinIds.isNotEmpty()) out += "loopVariablePinIds"
        }
        if (k != UmlActivityNodeKind.SEQUENCE_NODE && executableNodeIds.isNotEmpty()) out += "executableNodeIds"
        return out
    }

    private fun UmlActivityNode.hasControlData(): Boolean = kind.isStructuredControlKind || misplacedFields().isNotEmpty()

    /** Runs on a flattened element list. */
    public fun check(flat: List<KumlElement>): List<UmlReferenceFinding> {
        val allNodes = flat.filterIsInstance<UmlActivityNode>()
        val controls = allNodes.filter { it.hasControlData() }
        if (controls.isEmpty()) return emptyList()
        val childrenByParent = HashMap<String, MutableList<UmlActivityNode>>()
        val nodesById = HashMap<String, UmlActivityNode>()
        val pinOwner = HashMap<String, Pair<UmlActivityNode, UmlPin>>()
        for (n in allNodes) {
            if (n.id !in nodesById) nodesById[n.id] = n
            n.parentNodeId?.let { childrenByParent.getOrPut(it) { mutableListOf() } += n }
            for (p in n.pins.take(UmlPin.MAX_PER_ACTION)) if (p.id !in pinOwner) pinOwner[p.id] = n to p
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

        for (n in controls) {
            val id = n.id.take(MAX_NAME)
            val misplaced = n.misplacedFields()
            if (misplaced.isNotEmpty()) {
                add(
                    CONTROL_NODE_STRUCTURE,
                    n.id,
                    "Node '$id' of kind ${n.kind} has field ${misplaced.first()}, which is not valid on this kind.",
                )
            }
            if (!n.kind.isStructuredControlKind) continue
            if (!n.isStructured || n.expansionMode != null || n.expansionNodes.isNotEmpty()) {
                add(CONTROL_NODE_STRUCTURE, n.id, "Control node '$id' must be structured and cannot be an expansion region.")
            }
            val children = childrenByParent[n.id].orEmpty()
            when (n.kind) {
                UmlActivityNodeKind.CONDITIONAL_NODE ->
                    checkConditional(
                        n = n,
                        id = id,
                        nodesById = nodesById,
                        pinOwner = pinOwner,
                        add = ::add,
                    )
                UmlActivityNodeKind.LOOP_NODE -> checkLoop(n = n, id = id, nodesById = nodesById, pinOwner = pinOwner, add = ::add)
                else -> checkSequence(n = n, id = id, children = children, flat = flat, add = ::add)
            }
        }
        return buckets.entries.flatMap { (code, list) -> UmlReferenceChecks.capped(findings = list, code = code) }
    }

    private fun resultPins(n: UmlActivityNode): List<UmlPin> =
        n.pins.take(UmlPin.MAX_PER_ACTION).filter {
            it.direction == UmlPinDirection.OUT &&
                it.id !in n.loopVariablePinIds.take(UmlPin.MAX_PER_ACTION)
        }

    private fun checkLimitedList(
        ids: List<String>,
        what: String,
        id: String,
        subject: String,
        limit: Int,
        add: (String, String, String, Boolean) -> Unit,
    ): List<String> {
        if (ids.size > limit) add(LIMIT_EXCEEDED, subject, "Node '$id' has more than $limit entries in $what.", true)
        return ids.take(limit)
    }

    /** Checks the nodes of one section; returns the (capped) IDs. */
    private fun checkSection(
        container: UmlActivityNode,
        id: String,
        label: String,
        ids: List<String>,
        nodesById: Map<String, UmlActivityNode>,
        claimed: MutableSet<String>,
        add: (String, String, String, Boolean) -> Unit,
    ): List<String> {
        val capped =
            checkLimitedList(ids = ids, what = label, id = id, subject = container.id, limit = UmlClause.MAX_SECTION_NODES, add = add)
        for (nid in capped) {
            val short = nid.take(MAX_NAME)
            val node = nodesById[nid]
            when {
                node == null ->
                    add(
                        SECTION_MEMBERSHIP,
                        container.id,
                        "Section $label of '$id' names node '$short', which does not exist.",
                        true,
                    )
                node.parentNodeId != container.id ->
                    add(SECTION_MEMBERSHIP, container.id, "Section $label of '$id' names node '$short', which is no direct child.", true)
                !claimed.add(nid) ->
                    add(SECTION_MEMBERSHIP, container.id, "Node '$short' is in more than one section of '$id'.", true)
            }
        }
        return capped
    }

    private fun checkDecider(
        container: UmlActivityNode,
        id: String,
        label: String,
        deciderPinId: String?,
        testIds: Set<String>,
        pinOwner: Map<String, Pair<UmlActivityNode, UmlPin>>,
        add: (String, String, String, Boolean) -> Unit,
    ) {
        val entry = deciderPinId?.let { pinOwner[it] }
        if (entry == null || entry.second.direction != UmlPinDirection.OUT || entry.first.id !in testIds) {
            add(DECIDER_INVALID, container.id, "Decider of $label in '$id' is no output pin of a test node.", true)
            return
        }
        val type = entry.second.type
        if (type != null && !type.trim().equals("Boolean", ignoreCase = true)) {
            add(DECIDER_NOT_BOOLEAN, container.id, "Decider pin '${entry.second.id.take(MAX_NAME)}' of '$id' is not typed Boolean.", false)
        }
    }

    private fun checkBodyOutputs(
        container: UmlActivityNode,
        id: String,
        label: String,
        outputs: List<String>,
        expected: Int,
        bodyIds: Set<String>,
        pinOwner: Map<String, Pair<UmlActivityNode, UmlPin>>,
        add: (String, String, String, Boolean) -> Unit,
    ) {
        val capped =
            checkLimitedList(
                ids = outputs,
                what = "$label body outputs",
                id = id,
                subject = container.id,
                limit = UmlPin.MAX_PER_ACTION,
                add = add,
            )
        if (capped.size != expected) {
            add(OUTPUT_COUNT, container.id, "$label of '$id' has ${capped.size} body output pins, expected $expected.", true)
        }
        for (pid in capped) {
            val entry = pinOwner[pid]
            if (entry == null || entry.second.direction != UmlPinDirection.OUT || entry.first.id !in bodyIds) {
                add(
                    OUTPUT_COUNT,
                    container.id,
                    "Body output '${pid.take(MAX_NAME)}' of $label in '$id' is no output pin of a body node.",
                    true,
                )
            }
        }
    }

    private fun checkConditional(
        n: UmlActivityNode,
        id: String,
        nodesById: Map<String, UmlActivityNode>,
        pinOwner: Map<String, Pair<UmlActivityNode, UmlPin>>,
        add: (String, String, String, Boolean) -> Unit,
    ) {
        if (n.clauses.isEmpty()) add(CONDITIONAL_CLAUSES, n.id, "Conditional node '$id' has no clause.", true)
        if (n.clauses.size > UmlClause.MAX_PER_NODE) {
            add(LIMIT_EXCEEDED, n.id, "Conditional node '$id' has more than ${UmlClause.MAX_PER_NODE} clauses.", true)
        }
        val clauses = n.clauses.take(UmlClause.MAX_PER_NODE)
        val results = resultPins(n)
        if (results.isNotEmpty() && !n.isAssured) {
            add(CONDITIONAL_NOT_ASSURED, n.id, "Conditional node '$id' has result pins but is not assured.", false)
        }
        val seenClauses = HashSet<String>()
        val claimed = HashSet<String>()
        for (c in clauses) {
            val cid = c.id.take(MAX_NAME)
            if (!seenClauses.add(c.id)) add(CONDITIONAL_CLAUSES, n.id, "Clause '$cid' of '$id' is repeated.", true)
            if (c.testNodeIds.isEmpty()) add(CONDITIONAL_CLAUSES, n.id, "Clause '$cid' of '$id' has no test node.", true)
            if (c.bodyNodeIds.isEmpty()) add(CONDITIONAL_CLAUSES, n.id, "Clause '$cid' of '$id' has no body node.", true)
            val tests =
                checkSection(
                    container = n,
                    id = id,
                    label = "$cid test",
                    ids = c.testNodeIds,
                    nodesById = nodesById,
                    claimed = claimed,
                    add = add,
                )
            val bodies =
                checkSection(
                    container = n,
                    id = id,
                    label = "$cid body",
                    ids = c.bodyNodeIds,
                    nodesById = nodesById,
                    claimed = claimed,
                    add = add,
                )
            checkDecider(
                container = n,
                id = id,
                label = "clause '$cid'",
                deciderPinId = c.deciderPinId,
                testIds = tests.toHashSet(),
                pinOwner = pinOwner,
                add = add,
            )
            checkBodyOutputs(
                container = n,
                id = id,
                label = "clause '$cid'",
                outputs = c.bodyOutputPinIds,
                expected = results.size,
                bodyIds = bodies.toHashSet(),
                pinOwner = pinOwner,
                add = add,
            )
            checkLimitedList(
                ids = c.predecessorClauseIds,
                what = "predecessors of '$cid'",
                id = id,
                subject = n.id,
                limit = UmlClause.MAX_PER_NODE,
                add = add,
            )
        }
        checkPredecessors(n = n, id = id, clauses = clauses, add = add)
    }

    private fun checkPredecessors(
        n: UmlActivityNode,
        id: String,
        clauses: List<UmlClause>,
        add: (String, String, String, Boolean) -> Unit,
    ) {
        val byId = HashMap<String, UmlClause>()
        for (c in clauses) if (c.id !in byId) byId[c.id] = c
        for (c in clauses) {
            for (p in c.predecessorClauseIds.take(UmlClause.MAX_PER_NODE)) {
                if (p !in
                    byId
                ) {
                    add(
                        CLAUSE_PREDECESSOR,
                        n.id,
                        "Clause '${c.id.take(MAX_NAME)}' of '$id' names unknown predecessor '${p.take(MAX_NAME)}'.",
                        true,
                    )
                }
            }
        }
        // Iterative cycle search: 0 = unseen, 1 = on stack, 2 = done.
        val state = HashMap<String, Int>()
        var reported = false
        for (start in clauses) {
            if (reported || state[start.id] == 2) continue
            val stack = ArrayDeque<Pair<String, Int>>()
            stack.addLast(start.id to 0)
            state[start.id] = 1
            var steps = 0
            while (stack.isNotEmpty() && !reported && steps++ < 10_000) {
                val (cur, idx) = stack.removeLast()
                val preds = byId[cur]?.predecessorClauseIds?.take(UmlClause.MAX_PER_NODE).orEmpty()
                if (idx >= preds.size) {
                    state[cur] = 2
                    continue
                }
                stack.addLast(cur to idx + 1)
                val next = preds[idx]
                if (next !in byId) continue
                when (state[next]) {
                    1 -> {
                        add(CLAUSE_PREDECESSOR, n.id, "Clauses of '$id' have a predecessor cycle at '${next.take(MAX_NAME)}'.", true)
                        reported = true
                    }
                    2 -> Unit
                    else -> {
                        state[next] = 1
                        stack.addLast(next to 0)
                    }
                }
            }
        }
    }

    private fun checkLoop(
        n: UmlActivityNode,
        id: String,
        nodesById: Map<String, UmlActivityNode>,
        pinOwner: Map<String, Pair<UmlActivityNode, UmlPin>>,
        add: (String, String, String, Boolean) -> Unit,
    ) {
        val claimed = HashSet<String>()
        checkSection(container = n, id = id, label = "setup", ids = n.setupNodeIds, nodesById = nodesById, claimed = claimed, add = add)
        val tests =
            checkSection(container = n, id = id, label = "test", ids = n.testNodeIds, nodesById = nodesById, claimed = claimed, add = add)
        val bodies =
            checkSection(container = n, id = id, label = "body", ids = n.bodyNodeIds, nodesById = nodesById, claimed = claimed, add = add)
        if (n.testNodeIds.isEmpty() || n.deciderPinId == null) {
            add(LOOP_NO_TEST, n.id, "Loop node '$id' needs a test section and a decider.", true)
        } else {
            checkDecider(
                container = n,
                id = id,
                label = "loop",
                deciderPinId = n.deciderPinId,
                testIds = tests.toHashSet(),
                pinOwner = pinOwner,
                add = add,
            )
        }
        val vars =
            checkLimitedList(
                ids = n.loopVariablePinIds,
                what = "loop variables",
                id = id,
                subject = n.id,
                limit = UmlPin.MAX_PER_ACTION,
                add = add,
            )
        val inCount = n.pins.take(UmlPin.MAX_PER_ACTION).count { it.direction == UmlPinDirection.IN }
        if (inCount != vars.size) {
            add(LOOP_VARIABLE_COUNT, n.id, "Loop node '$id' has $inCount input pins but ${vars.size} loop variables.", true)
        }
        val ownOut =
            n.pins
                .take(UmlPin.MAX_PER_ACTION)
                .filter { it.direction == UmlPinDirection.OUT }
                .map { it.id }
                .toHashSet()
        for (v in vars) {
            if (v !in
                ownOut
            ) {
                add(LOOP_VARIABLE_COUNT, n.id, "Loop variable '${v.take(MAX_NAME)}' of '$id' is no output pin of the loop.", true)
            }
        }
        val results = resultPins(n)
        checkBodyOutputs(
            container = n,
            id = id,
            label = "loop",
            outputs = n.bodyOutputPinIds,
            expected = vars.size,
            bodyIds = bodies.toHashSet(),
            pinOwner = pinOwner,
            add = add,
        )
        if (results.size != vars.size) {
            add(OUTPUT_COUNT, n.id, "Loop node '$id' has ${results.size} result pins, expected ${vars.size}.", true)
        }
    }

    private fun checkSequence(
        n: UmlActivityNode,
        id: String,
        children: List<UmlActivityNode>,
        flat: List<KumlElement>,
        add: (String, String, String, Boolean) -> Unit,
    ) {
        val order =
            checkLimitedList(
                ids = n.executableNodeIds,
                what = "execution order",
                id = id,
                subject = n.id,
                limit = UmlClause.MAX_SECTION_NODES,
                add = add,
            )
        if (children.size > UmlClause.MAX_SECTION_NODES) {
            add(LIMIT_EXCEEDED, n.id, "Sequence node '$id' has more than ${UmlClause.MAX_SECTION_NODES} children.", true)
        }
        val childIds = children.take(UmlClause.MAX_SECTION_NODES).map { it.id }.toHashSet()
        val seen = HashSet<String>()
        for (o in order) {
            val short = o.take(MAX_NAME)
            if (o !in childIds) add(SEQUENCE_ORDER, n.id, "Execution order of '$id' names '$short', which is no child.", true)
            if (!seen.add(o)) add(SEQUENCE_ORDER, n.id, "Execution order of '$id' repeats '$short'.", true)
        }
        for (c in childIds) {
            if (c !in seen && n.executableNodeIds.size <= UmlClause.MAX_SECTION_NODES) {
                add(SEQUENCE_ORDER, n.id, "Execution order of '$id' misses child '${c.take(MAX_NAME)}'.", true)
            }
        }
        for (e in flat.asSequence().filterIsInstance<UmlActivityEdge>()) {
            if (!e.isObjectFlow && e.sourcePinId == null && e.targetPinId == null && e.sourceId in childIds && e.targetId in childIds) {
                add(
                    SEQUENCE_REDUNDANT_FLOW,
                    n.id,
                    "Edge '${e.id.take(MAX_NAME)}' joins two children of sequence '$id'; the order already says it.",
                    false,
                )
            }
        }
    }
}
