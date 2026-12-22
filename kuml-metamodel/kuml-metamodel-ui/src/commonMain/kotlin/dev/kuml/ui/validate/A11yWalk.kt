package dev.kuml.ui.validate

import dev.kuml.ui.UiCard
import dev.kuml.ui.UiCollection
import dev.kuml.ui.UiDialog
import dev.kuml.ui.UiForm
import dev.kuml.ui.UiNode
import dev.kuml.ui.UiScreen
import dev.kuml.ui.UiSection
import dev.kuml.ui.UiState
import dev.kuml.ui.UiTabs
import dev.kuml.ui.dsl.childNodesOf

/** Which part of the model a [Gate] switches on or off. */
internal enum class GateKind { Dialog, Tab, EmptySlot, LoadingSlot, ErrorSlot }

/**
 * A condition under which a subtree is on the screen: an open dialog, a selected tab or a collection slot
 * whose collection is in the matching state. Gates form a tree ([parent]); [baseState] is the state of the
 * collection in the base model (slot gates), [tabId] the tab (tab gates).
 */
internal class Gate(
    val kind: GateKind,
    val ownerId: String,
    val tabId: String?,
    val parent: Int,
    val baseState: UiState?,
    val baseOpen: Boolean = false,
)

/**
 * A node with the context of its position in the tree. [gate] is the index of the innermost [Gate] (or -1),
 * [hiddenAncestorId] the nearest hidden region, dialog or node above it, [formOrdinal] the number of its
 * nearest enclosing form in document order (or -1), [inErrorSlot] whether it sits in a collection error slot.
 */
internal class A11yScopedNode(
    val node: UiNode,
    val inDialog: UiDialog?,
    val titledAncestors: Int,
    val hiddenAncestorId: String?,
    val form: UiForm?,
    val formOrdinal: Int,
    val ownFormOrdinal: Int,
    val gate: Int,
    val inErrorSlot: Boolean,
)

/**
 * Iterative walk over every node of one screen (regions, dialog children and dialog footers) that, unlike
 * `childNodesOf`, keeps tabs and collection slots apart as [Gate]s. Linear in the number of nodes, no
 * recursion (a deep loaded tree cannot overflow the stack). A titled ancestor counts like in the resolver:
 * only a titled section, card or form.
 */
internal class A11yWalk(
    screen: UiScreen,
) {
    val nodes: List<A11yScopedNode>
    val formCount: Int
    val gates: List<Gate>

    /** Gate index of every dialog by position in `screen.dialogs`. */
    val dialogGates: List<Int>

    /** Selected tab id of every tabs element in the base model (first selected tab), by tabs id. */
    val baseSelectedTab: Map<String, String?>

    /** The position-dependent part of a scoped node, shared by all siblings. */
    private class Pos(
        val inDialog: UiDialog?,
        val titled: Int,
        val hidden: String?,
        val form: UiForm?,
        val formOrdinal: Int,
        val gate: Int,
        val inErrorSlot: Boolean,
    ) {
        fun inGate(
            gate: Int,
            errorSlot: Boolean,
        ): Pos =
            Pos(
                inDialog = inDialog,
                titled = titled,
                hidden = hidden,
                form = form,
                formOrdinal = formOrdinal,
                gate = gate,
                inErrorSlot = errorSlot,
            )
    }

    private class Item(
        val node: UiNode,
        val pos: Pos,
    )

    init {
        val outNodes = mutableListOf<A11yScopedNode>()
        val outGates = mutableListOf<Gate>()
        val selected = HashMap<String, String?>()
        val dialogGateIndex = mutableListOf<Int>()
        var formCounter = 0
        val stack = ArrayDeque<Item>()

        fun gate(
            kind: GateKind,
            owner: String,
            tabId: String?,
            parent: Int,
            baseState: UiState?,
            baseOpen: Boolean = false,
        ): Int {
            outGates +=
                Gate(kind = kind, ownerId = owner, tabId = tabId, parent = parent, baseState = baseState, baseOpen = baseOpen)
            return outGates.size - 1
        }

        fun push(
            roots: List<UiNode>,
            pos: Pos,
        ) {
            roots.asReversed().forEach { stack.addLast(Item(node = it, pos = pos)) }
        }

        fun drain() {
            while (stack.isNotEmpty()) {
                val item = stack.removeLast()
                val node = item.node
                val p = item.pos
                val ownOrdinal = if (node is UiForm) formCounter++ else -1
                outNodes +=
                    A11yScopedNode(
                        node = node,
                        inDialog = p.inDialog,
                        titledAncestors = p.titled,
                        hiddenAncestorId = p.hidden,
                        form = p.form,
                        formOrdinal = p.formOrdinal,
                        ownFormOrdinal = ownOrdinal,
                        gate = p.gate,
                        inErrorSlot = p.inErrorSlot,
                    )
                var form = p.form
                var formOrdinal = p.formOrdinal
                if (node is UiForm) {
                    form = node
                    formOrdinal = ownOrdinal
                }
                val below =
                    Pos(
                        inDialog = p.inDialog,
                        titled = if (isTitledContainer(node = node)) p.titled + 1 else p.titled,
                        hidden = if (node.a11y.hidden) node.id else p.hidden,
                        form = form,
                        formOrdinal = formOrdinal,
                        gate = p.gate,
                        inErrorSlot = p.inErrorSlot,
                    )
                when (node) {
                    is UiTabs -> {
                        selected[node.id] = node.tabs.firstOrNull { it.selected }?.id
                        for (tab in node.tabs.asReversed()) {
                            val g = gate(GateKind.Tab, node.id, tab.id, p.gate, null)
                            push(roots = tab.children, pos = below.inGate(gate = g, errorSlot = p.inErrorSlot))
                        }
                    }
                    is UiCollection -> {
                        val parts =
                            listOf(
                                node.slots.error to GateKind.ErrorSlot,
                                node.slots.loading to GateKind.LoadingSlot,
                                node.slots.empty to GateKind.EmptySlot,
                            )
                        for ((children, kind) in parts) {
                            if (children == null) continue
                            val g = gate(kind, node.id, null, p.gate, node.state)
                            push(roots = children, pos = below.inGate(gate = g, errorSlot = p.inErrorSlot || kind == GateKind.ErrorSlot))
                        }
                    }
                    else -> push(roots = childNodesOf(node = node), pos = below)
                }
            }
        }

        for (region in screen.regions) {
            val hidden = if (region.a11y.hidden) region.id else null
            push(
                roots = region.children,
                pos = Pos(inDialog = null, titled = 0, hidden = hidden, form = null, formOrdinal = -1, gate = -1, inErrorSlot = false),
            )
            drain()
        }
        for (dialog in screen.dialogs) {
            val g = gate(GateKind.Dialog, dialog.id, null, -1, null, dialog.open)
            dialogGateIndex += g
            val hidden = if (dialog.a11y.hidden) dialog.id else null
            val pos = Pos(inDialog = dialog, titled = 0, hidden = hidden, form = null, formOrdinal = -1, gate = g, inErrorSlot = false)
            push(roots = dialog.footer, pos = pos)
            push(roots = dialog.children, pos = pos)
            drain()
        }
        nodes = outNodes
        formCount = formCounter
        gates = outGates
        dialogGates = dialogGateIndex
        baseSelectedTab = selected
    }
}

/** A titled section, card or form starts a new heading scope (like in the resolver). */
internal fun isTitledContainer(node: UiNode): Boolean =
    when (node) {
        is UiSection -> node.title != null
        is UiCard -> node.title != null
        is UiForm -> node.title != null
        else -> false
    }
