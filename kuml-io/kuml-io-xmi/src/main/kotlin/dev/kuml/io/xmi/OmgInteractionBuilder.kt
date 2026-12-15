package dev.kuml.io.xmi

import dev.kuml.uml.AppliedStereotype
import dev.kuml.uml.InteractionOperator
import dev.kuml.uml.MessageSort
import dev.kuml.uml.UmlCombinedFragment
import dev.kuml.uml.UmlInteraction
import dev.kuml.uml.UmlInteractionOperand
import dev.kuml.uml.UmlLifeline
import dev.kuml.uml.UmlMessage
import dev.kuml.uml.UmlNamedElement
import dev.kuml.uml.UmlTypeRef

/**
 * Maps the interactions of a kUML model to UML 2.5.1 `Interaction` nodes (UML-0086): lifelines, messages with their
 * occurrence specifications, combined fragments with operands and guards. The property names are the ones of the
 * specification text (`lifeline`, `message`, `fragment`, `operand`, `guard`), not the EMF names.
 *
 * The metamodel stores no position for a combined fragment and no execution specifications, state invariants,
 * interaction uses or general orderings; the fragment is placed at the smallest `sequence` of the messages it contains
 * (a documented heuristic) and the other kinds are not written. All loops over model input are iterative and bounded.
 */
internal class OmgInteractionBuilder(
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
    private val classifierOf: (UmlTypeRef) -> XNode?,
) {
    /** An interaction found while walking the model: its XML node and the node it hangs in. */
    class Shell(
        val interaction: UmlInteraction,
        val node: XNode,
        val parent: XNode,
    )

    private val warned = HashMap<String, Int>()

    /** A combined fragment that was placed in the tree, with the operands it owns. */
    private class Placed(
        val fragment: UmlCombinedFragment,
        val node: XNode,
        val index: Int,
        val operands: List<OperandPlan>,
    ) {
        var minSequence: Long = Long.MAX_VALUE
        val covered = LinkedHashSet<String>()
    }

    private class OperandPlan(
        val operand: UmlInteractionOperand,
        val index: Int,
        val messages: MutableList<IndexedValue<UmlMessage>> = mutableListOf(),
        val children: MutableList<Placed> = mutableListOf(),
    )

    /** One entry of a fragment list, before ordering: sequence, kind (0 message, 1 fragment) and position. */
    private class Item(
        val sequence: Long,
        val kind: Int,
        val index: Int,
        val nodes: List<XNode>,
    )

    fun fill(shell: Shell) {
        warned.clear()
        val interaction = shell.interaction
        val node = shell.node
        val label = "interaction '${warnings.safe(interaction.name)}'"

        val lifelineXml = lifelines(interaction = interaction, node = node, label = label)
        val written = messages(interaction = interaction, node = node, label = label, lifelineXml = lifelineXml)

        val coveredBy = LinkedHashMap<String, MutableList<XNode>>()
        val occurrences = HashMap<String, Pair<XNode, XNode>>()
        for ((message, _) in written.values) {
            val send = occurrence(message = message, suffix = "send", xmiType = MOS)
            val receive =
                occurrence(
                    message = message,
                    suffix = "receive",
                    xmiType = if (message.sort == MessageSort.DELETE) DESTRUCTION else MOS,
                )
            send.ref(tag = "covered", target = lifelineXml.getValue(message.fromLifelineId))
            receive.ref(tag = "covered", target = lifelineXml.getValue(message.toLifelineId))
            coveredBy.getOrPut(message.fromLifelineId) { mutableListOf() } += send
            coveredBy.getOrPut(message.toLifelineId) { mutableListOf() } += receive
            val xml = written.getValue(message.id).second
            xml.ref(tag = "sendEvent", target = send)
            xml.ref(tag = "receiveEvent", target = receive)
            occurrences[message.id] = send to receive
        }

        val placedMessages = HashSet<String>()
        val allPlaced = place(interaction = interaction, label = label, written = written, placedMessages = placedMessages)
        // Children are created after their parents, so reversed creation order sees every child before its parent; the
        // summary of a parent then needs only its direct children.
        for (placed in allPlaced.reversed()) summarise(placed)
        for (placed in allPlaced) {
            fillFragment(placed = placed, label = label, lifelineXml = lifelineXml, occurrences = occurrences, coveredBy = coveredBy)
        }

        val topLevel = mutableListOf<Item>()
        val childPlaced = allPlaced.flatMapTo(HashSet()) { p -> p.operands.flatMap { it.children } }
        allPlaced.filter { it !in childPlaced }.forEach {
            topLevel += Item(sequence = it.minSequence, kind = 1, index = it.index, nodes = listOf(it.node))
        }
        for ((id, entry) in written) {
            if (id in placedMessages) continue
            val (send, receive) = occurrences.getValue(id)
            topLevel += Item(sequence = entry.first.sequence.toLong(), kind = 0, index = entry.third, nodes = listOf(send, receive))
        }
        sorted(topLevel).forEach { item -> item.nodes.forEach(node::add) }

        for ((id, nodes) in coveredBy) {
            val lifeline = lifelineXml[id] ?: continue
            nodes.forEach { lifeline.ref(tag = "coveredBy", target = it) }
        }
    }

    // ── Lifelines ──────────────────────────────────────────────────────────────

    private fun lifelines(
        interaction: UmlInteraction,
        node: XNode,
        label: String,
    ): LinkedHashMap<String, XNode> {
        val result = LinkedHashMap<String, XNode>()
        val all = interaction.lifelines
        if (all.size > MAX_LIFELINES) {
            warnings.warn("$label has ${all.size - MAX_LIFELINES} lifeline(s) beyond the limit of $MAX_LIFELINES; left out")
        }
        var actors = 0
        for (lifeline in all.take(MAX_LIFELINES)) {
            if (lifeline.id in result) {
                limited(key = "dup-lifeline") { warnings.warn("$label has a second lifeline '${warnings.safe(lifeline.id)}'; left out") }
                continue
            }
            val xml = XNode(tag = "lifeline", xmiType = "uml:Lifeline", rawId = lifeline.id)
            val lifelineLabel = "lifeline '${warnings.safe(lifeline.name)}'"
            registerNode(lifeline.id, xml, true)
            nameNode(xml, lifeline, lifelineLabel)
            applyStereotypes(lifelineLabel, lifeline.stereotypes, emptyList(), null, null)
            if (lifeline.isActor) actors++
            represents(lifeline = lifeline, xml = xml, owner = node, label = lifelineLabel)
            node.add(xml)
            result[lifeline.id] = xml
        }
        if (actors > 0) warnings.warn("$label: the actor flag of $actors lifeline(s) is not written")
        return result
    }

    /** A lifeline represents a connectable element, not a type: a property of the interaction typed by the classifier. */
    private fun represents(
        lifeline: UmlLifeline,
        xml: XNode,
        owner: XNode,
        label: String,
    ) {
        val type = lifeline.represents ?: return
        if (type.name.isBlank() && type.referencedId == null) return
        val classifier = classifierOf(type)
        if (classifier == null) {
            limited(key = "represents") {
                warnings.warn("$label represents '${warnings.safe(type.name)}', which is not an exported classifier; written without")
            }
            return
        }
        val property = XNode(tag = "ownedAttribute", xmiType = "uml:Property", rawId = "${lifeline.id}::represents")
        if (lifeline.name.isNotEmpty()) setAttribute(property, "name", lifeline.name, label)
        property.ref(tag = "type", target = classifier)
        owner.add(property)
        xml.ref(tag = "represents", target = property)
    }

    // ── Messages ───────────────────────────────────────────────────────────────

    /** Written messages by id: the message, its XML node and its position in the list. */
    private fun messages(
        interaction: UmlInteraction,
        node: XNode,
        label: String,
        lifelineXml: Map<String, XNode>,
    ): LinkedHashMap<String, Triple<UmlMessage, XNode, Int>> {
        val result = LinkedHashMap<String, Triple<UmlMessage, XNode, Int>>()
        val all = interaction.messages
        if (all.size > MAX_MESSAGES) {
            warnings.warn("$label has ${all.size - MAX_MESSAGES} message(s) beyond the limit of $MAX_MESSAGES; left out")
        }
        for ((index, message) in all.take(MAX_MESSAGES).withIndex()) {
            if (message.id in result) {
                limited(key = "dup-message") { warnings.warn("$label has a second message '${warnings.safe(message.id)}'; left out") }
                continue
            }
            if (message.fromLifelineId !in lifelineXml || message.toLifelineId !in lifelineXml) {
                limited(key = "message-end") {
                    warnings.warn("Message '${warnings.safe(message.id)}' was left out: an end is not an exported lifeline")
                }
                continue
            }
            val xml = XNode(tag = "message", xmiType = "uml:Message", rawId = message.id)
            val messageLabel = "message '${warnings.safe(message.id)}'"
            registerNode(message.id, xml, true)
            countMetadata(message.metadata)
            if (message.label.isNotEmpty()) setAttribute(xml, "name", message.label, messageLabel)
            setAttribute(xml, "messageSort", sortName(message.sort), messageLabel)
            node.add(xml)
            result[message.id] = Triple(message, xml, index)
        }
        return result
    }

    private fun sortName(sort: MessageSort): String =
        when (sort) {
            MessageSort.SYNC_CALL -> "synchCall"
            MessageSort.ASYNC_CALL -> "asynchCall"
            MessageSort.REPLY -> "reply"
            MessageSort.CREATE -> "createMessage"
            MessageSort.DELETE -> "deleteMessage"
        }

    /** A synthetic occurrence specification; not registered, so no comment or dependency anchors on it. */
    private fun occurrence(
        message: UmlMessage,
        suffix: String,
        xmiType: String,
    ): XNode = XNode(tag = "fragment", xmiType = xmiType, rawId = "${message.id}::$suffix")

    // ── Combined fragments ─────────────────────────────────────────────────────

    /**
     * Decides which fragment owns which message and which fragment; every fragment and message is placed once. Returns the
     * placed fragments in creation order (a parent before its children).
     */
    private fun place(
        interaction: UmlInteraction,
        label: String,
        written: Map<String, Triple<UmlMessage, XNode, Int>>,
        placedMessages: MutableSet<String>,
    ): List<Placed> {
        val all = interaction.fragments
        if (all.size > MAX_FRAGMENTS) {
            warnings.warn("$label has ${all.size - MAX_FRAGMENTS} combined fragment(s) beyond the limit of $MAX_FRAGMENTS; left out")
        }
        val byId = LinkedHashMap<String, UmlCombinedFragment>()
        for (fragment in all.take(MAX_FRAGMENTS)) {
            if (byId.putIfAbsent(fragment.id, fragment) != null) {
                limited(key = "dup-fragment") {
                    warnings.warn("$label has a second combined fragment '${warnings.safe(fragment.id)}'; left out")
                }
            }
        }
        val named = HashSet<String>()
        for (fragment in byId.values) {
            for (operand in fragment.operands.take(MAX_OPERANDS)) named.addAll(operand.fragmentIds)
        }
        val placedFragments = HashSet<String>()
        val result = mutableListOf<Placed>()
        val stack = ArrayDeque<Pair<Placed, Int>>()

        fun create(fragment: UmlCombinedFragment): Placed {
            placedFragments += fragment.id
            val placed = newPlaced(fragment = fragment, index = result.size, label = label)
            result += placed
            return placed
        }

        fun descend(
            start: UmlCombinedFragment,
            depth: Int,
        ) {
            stack.addLast(create(start) to depth)
            while (stack.isNotEmpty()) {
                val (current, level) = stack.removeLast()
                if (level > OmgXmi.MAX_PACKAGE_DEPTH) {
                    throw OmgXmiUnsupportedModelException(
                        message = "Interactions are nested deeper than ${OmgXmi.MAX_PACKAGE_DEPTH} levels.",
                        unsupported = emptyMap(),
                    )
                }
                for (plan in current.operands) {
                    for (id in plan.operand.messageIds) claimMessage(id = id, plan = plan, written = written, placed = placedMessages)
                    for (id in plan.operand.fragmentIds) {
                        val child = byId[id]
                        if (child == null || id in placedFragments) {
                            limited(key = "operand-fragment") {
                                warnings.warn(
                                    "An operand of combined fragment '${warnings.safe(current.fragment.id)}' names fragment " +
                                        "'${warnings.safe(id)}', which is unknown or already placed; ignored there",
                                )
                            }
                            continue
                        }
                        val placed = create(child)
                        plan.children += placed
                        stack.addLast(placed to level + 1)
                    }
                }
            }
        }

        for (fragment in byId.values) if (fragment.id !in named) descend(start = fragment, depth = 1)
        for (fragment in byId.values) {
            if (fragment.id in placedFragments) continue
            limited(key = "cycle") {
                warnings.warn("Combined fragment '${warnings.safe(fragment.id)}' is part of a reference cycle; written at the top level")
            }
            descend(start = fragment, depth = 1)
        }
        return result
    }

    private fun claimMessage(
        id: String,
        plan: OperandPlan,
        written: Map<String, Triple<UmlMessage, XNode, Int>>,
        placed: MutableSet<String>,
    ) {
        val entry = written[id]
        if (entry == null || !placed.add(id)) {
            limited(key = "operand-message") {
                warnings.warn(
                    "An operand names message '${warnings.safe(id)}', which is unknown, left out or already placed; ignored there",
                )
            }
            return
        }
        plan.messages += IndexedValue(index = entry.third, value = entry.first)
    }

    private fun newPlaced(
        fragment: UmlCombinedFragment,
        index: Int,
        label: String,
    ): Placed {
        val node = XNode(tag = "fragment", xmiType = "uml:CombinedFragment", rawId = fragment.id)
        val fragmentLabel = "combined fragment '${warnings.safe(fragment.id)}'"
        registerNode(fragment.id, node, false)
        countMetadata(fragment.metadata)
        setAttribute(node, "interactionOperator", operatorName(fragment.operator), fragmentLabel)
        val operands = fragment.operands
        if (operands.size > MAX_OPERANDS) {
            warnings.warn("$fragmentLabel has ${operands.size - MAX_OPERANDS} operand(s) beyond the limit of $MAX_OPERANDS; left out")
        }
        val single = fragment.operator in SINGLE_OPERAND
        when {
            operands.isEmpty() -> warnings.warn("$fragmentLabel in $label has no operand; written without")
            single && operands.size > 1 ->
                warnings.warn(
                    "$fragmentLabel ('${operatorName(fragment.operator)}') has ${operands.size} operands; written as is",
                )
            !single && operands.size < 2 ->
                warnings.warn(
                    "$fragmentLabel ('${operatorName(fragment.operator)}') has fewer than two operands; written as is",
                )
        }
        val plans = operands.take(MAX_OPERANDS).mapIndexed { i, operand -> OperandPlan(operand = operand, index = i) }
        return Placed(fragment = fragment, node = node, index = index, operands = plans)
    }

    private fun operatorName(operator: InteractionOperator): String =
        when (operator) {
            InteractionOperator.ALT -> "alt"
            InteractionOperator.OPT -> "opt"
            InteractionOperator.LOOP -> "loop"
            InteractionOperator.PAR -> "par"
            InteractionOperator.BREAK -> "break"
        }

    /** Smallest sequence and covered lifelines of a fragment, from its own messages and the summaries of its children. */
    private fun summarise(placed: Placed) {
        for (plan in placed.operands) {
            for ((_, message) in plan.messages) {
                placed.minSequence = minOf(placed.minSequence, message.sequence.toLong())
                placed.covered += message.fromLifelineId
                placed.covered += message.toLifelineId
            }
            for (child in plan.children) {
                placed.minSequence = minOf(placed.minSequence, child.minSequence)
                placed.covered += child.covered
            }
        }
    }

    private fun fillFragment(
        placed: Placed,
        label: String,
        lifelineXml: Map<String, XNode>,
        occurrences: Map<String, Pair<XNode, XNode>>,
        coveredBy: MutableMap<String, MutableList<XNode>>,
    ) {
        val node = placed.node
        for (id in placed.covered) {
            val lifeline = lifelineXml[id] ?: continue
            node.ref(tag = "covered", target = lifeline)
            coveredBy.getOrPut(id) { mutableListOf() } += node
        }
        for (plan in placed.operands) {
            val xml = XNode(tag = "operand", xmiType = "uml:InteractionOperand", rawId = "${placed.fragment.id}::operand${plan.index}")
            guard(plan = plan, owner = placed, xml = xml, label = label)
            val items = mutableListOf<Item>()
            for ((position, message) in plan.messages) {
                val (send, receive) = occurrences.getValue(message.id)
                items += Item(sequence = message.sequence.toLong(), kind = 0, index = position, nodes = listOf(send, receive))
            }
            for (child in plan.children) {
                items += Item(sequence = child.minSequence, kind = 1, index = child.index, nodes = listOf(child.node))
            }
            sorted(items).forEach { item -> item.nodes.forEach(xml::add) }
            node.add(xml)
        }
    }

    private fun guard(
        plan: OperandPlan,
        owner: Placed,
        xml: XNode,
        label: String,
    ) {
        var text = plan.operand.guard?.trim() ?: return
        if (text.length >= 2 && text.first() == '[' && text.last() == ']') text = text.substring(1, text.length - 1).trim()
        if (text.isEmpty()) return
        val rawId = "${owner.fragment.id}::operand${plan.index}"
        val guard = XNode(tag = "guard", xmiType = "uml:InteractionConstraint", rawId = "$rawId::guard")
        val specification = XNode(tag = "specification", xmiType = "uml:OpaqueExpression", rawId = "$rawId::specification")
        specification.children += XChild.Text(tag = "body", value = sanitizeText(text, "a guard in $label"))
        guard.add(specification)
        xml.add(guard)
    }

    private fun sorted(items: MutableList<Item>): List<Item> =
        items.sortedWith(compareBy<Item> { it.sequence }.thenBy { it.kind }.thenBy { it.index })

    /** At most [MAX_PER_KIND] warnings per [key]; Warnings caps the total anyway, this saves building the text. */
    private inline fun limited(
        key: String,
        warn: () -> Unit,
    ) {
        val n = warned.merge(key, 1, Int::plus) ?: 1
        if (n <= MAX_PER_KIND) warn()
    }

    private companion object {
        const val MAX_PER_KIND = 20
        const val MAX_LIFELINES = 500
        const val MAX_MESSAGES = 10_000
        const val MAX_FRAGMENTS = 2_000
        const val MAX_OPERANDS = 64
        const val MOS = "uml:MessageOccurrenceSpecification"
        const val DESTRUCTION = "uml:DestructionOccurrenceSpecification"
        val SINGLE_OPERAND = setOf(InteractionOperator.OPT, InteractionOperator.LOOP, InteractionOperator.BREAK)
    }
}
