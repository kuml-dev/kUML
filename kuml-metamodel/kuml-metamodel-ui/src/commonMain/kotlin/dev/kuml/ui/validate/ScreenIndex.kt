package dev.kuml.ui.validate

import dev.kuml.ui.A11y
import dev.kuml.ui.UiCollection
import dev.kuml.ui.UiDetail
import dev.kuml.ui.UiDialog
import dev.kuml.ui.UiNode
import dev.kuml.ui.UiScreen
import dev.kuml.ui.UiState
import dev.kuml.ui.UiTab
import dev.kuml.ui.UiTabs
import dev.kuml.ui.dsl.childNodesOf

/** What an id of a screen belongs to. */
internal enum class ElementKind { Region, Dialog, Node, Tab, Col, Row, Entry }

/**
 * An addressable element of a screen. [a11y] and [state] are `null` where the element has none (a
 * column or detail entry has neither, a tab and a sample row have no a11y).
 */
internal class IndexedElement(
    val id: String,
    val kind: ElementKind,
    val a11y: A11y?,
    val state: UiState?,
    val node: UiNode?,
) {
    /** A tab counts as focusable although it has no a11y; a column, sample row and entry do not. */
    val focusable: Boolean
        get() =
            when (kind) {
                ElementKind.Tab -> true
                ElementKind.Col, ElementKind.Row, ElementKind.Entry -> false
                ElementKind.Region, ElementKind.Dialog, ElementKind.Node -> a11y?.focusable == true
            }

    val hidden: Boolean get() = a11y?.hidden == true
}

/** The elements inside one dialog (its `children` first, then its `footer`), without the dialog itself. */
internal class DialogScope(
    val dialog: UiDialog,
    val elements: List<IndexedElement>,
    val childCount: Int,
) {
    val ids: Set<String> = elements.mapTo(HashSet()) { it.id }

    /** Focusable, not hidden elements in document order. */
    val focusTargets: List<IndexedElement> = elements.filter { it.focusable && !it.hidden }
}

/**
 * Every element id of one screen in document order, built once per screen. The walk is iterative with an
 * explicit stack, so a deep (loaded) node tree cannot overflow the stack.
 */
internal class ScreenIndex(
    val screen: UiScreen,
) {
    val elements: List<IndexedElement>
    val dialogScopes: List<DialogScope>

    /** Number of occurrences per id, in document order. */
    val idCounts: Map<String, Int>

    /** First element per id. */
    val byId: Map<String, IndexedElement>

    init {
        val all = mutableListOf<IndexedElement>()
        for (region in screen.regions) {
            all += IndexedElement(id = region.id, kind = ElementKind.Region, a11y = region.a11y, state = region.state, node = null)
            collectNodes(roots = region.children, out = all)
        }
        val scopes = mutableListOf<DialogScope>()
        for (dialog in screen.dialogs) {
            all += IndexedElement(id = dialog.id, kind = ElementKind.Dialog, a11y = dialog.a11y, state = dialog.state, node = null)
            val local = mutableListOf<IndexedElement>()
            collectNodes(roots = dialog.children, out = local)
            val childCount = local.size
            collectNodes(roots = dialog.footer, out = local)
            scopes += DialogScope(dialog = dialog, elements = local, childCount = childCount)
            all += local
        }
        elements = all
        dialogScopes = scopes
        val counts = linkedMapOf<String, Int>()
        val first = linkedMapOf<String, IndexedElement>()
        for (element in all) {
            counts[element.id] = (counts[element.id] ?: 0) + 1
            if (element.id !in first) first[element.id] = element
        }
        idCounts = counts
        byId = first
    }
}

private fun collectNodes(
    roots: List<UiNode>,
    out: MutableList<IndexedElement>,
) {
    val stack = ArrayDeque<Any>()
    roots.asReversed().forEach { stack.addLast(it) }
    while (stack.isNotEmpty()) {
        when (val item = stack.removeLast()) {
            is UiTab -> {
                out += IndexedElement(id = item.id, kind = ElementKind.Tab, a11y = null, state = item.state, node = null)
                item.children.asReversed().forEach { stack.addLast(it) }
            }
            is UiNode -> {
                out += IndexedElement(id = item.id, kind = ElementKind.Node, a11y = item.a11y, state = item.state, node = item)
                addParts(node = item, out = out)
                pushChildren(node = item, stack = stack)
            }
        }
    }
}

private fun addParts(
    node: UiNode,
    out: MutableList<IndexedElement>,
) {
    when (node) {
        is UiDetail ->
            node.entries.forEach {
                out +=
                    IndexedElement(id = it.id, kind = ElementKind.Entry, a11y = null, state = null, node = null)
            }
        is UiCollection -> {
            node.cols.forEach { out += IndexedElement(id = it.id, kind = ElementKind.Col, a11y = null, state = null, node = null) }
            node.rows.forEach { out += IndexedElement(id = it.id, kind = ElementKind.Row, a11y = null, state = it.state, node = null) }
        }
        else -> Unit
    }
}

private fun pushChildren(
    node: UiNode,
    stack: ArrayDeque<Any>,
) {
    if (node is UiTabs) {
        node.tabs.asReversed().forEach { stack.addLast(it) }
    } else {
        childNodesOf(node = node).asReversed().forEach { stack.addLast(it) }
    }
}
