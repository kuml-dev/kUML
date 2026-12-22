package dev.kuml.ui.dsl

import dev.kuml.ui.UiBlock
import dev.kuml.ui.UiCollection
import dev.kuml.ui.UiDetail
import dev.kuml.ui.UiNode
import dev.kuml.ui.UiScreen
import dev.kuml.ui.UiTabs
import dev.kuml.ui.toBlock

/** What a patch target is. */
internal enum class PatchKind { Region, Dialog, Node, Tab, SampleRow, Col, Entry }

/**
 * An element of a screen that an id can point at. [block] is the state-matrix block, `null` for an
 * element without state (a detail entry). [node] is set for a [PatchKind.Node].
 */
internal class PatchTarget(
    val id: String,
    val kind: PatchKind,
    val block: UiBlock?,
    val node: UiNode? = null,
) {
    /** Whether a patch may change this target at all (a column or detail entry has no state field). */
    val patchable: Boolean get() = kind != PatchKind.Col && kind != PatchKind.Entry
}

/**
 * Index of every element id of the final [screen] (regions, dialogs, nodes, tabs, sample rows,
 * columns, detail entries). The single source of what a patch can address; if an id occurs twice (a
 * loaded model), the later element wins.
 */
internal fun patchTargetIndex(screen: UiScreen): Map<String, PatchTarget> {
    val out = linkedMapOf<String, PatchTarget>()
    for (region in screen.regions) {
        out[region.id] = PatchTarget(id = region.id, kind = PatchKind.Region, block = UiBlock.Region)
        region.children.forEach { addNode(node = it, out = out) }
    }
    for (dialog in screen.dialogs) {
        out[dialog.id] = PatchTarget(id = dialog.id, kind = PatchKind.Dialog, block = UiBlock.Dialog)
        dialog.children.forEach { addNode(node = it, out = out) }
        dialog.footer.forEach { addNode(node = it, out = out) }
    }
    return out
}

private fun addNode(
    node: UiNode,
    out: MutableMap<String, PatchTarget>,
) {
    out[node.id] = PatchTarget(id = node.id, kind = PatchKind.Node, block = node.toBlock(), node = node)
    when (node) {
        is UiDetail -> node.entries.forEach { out[it.id] = PatchTarget(id = it.id, kind = PatchKind.Entry, block = null) }
        is UiTabs ->
            node.tabs.forEach { tab ->
                out[tab.id] = PatchTarget(id = tab.id, kind = PatchKind.Tab, block = UiBlock.Tab)
                tab.children.forEach { addNode(node = it, out = out) }
            }
        is UiCollection -> {
            node.cols.forEach { out[it.id] = PatchTarget(id = it.id, kind = PatchKind.Col, block = UiBlock.Col) }
            node.rows.forEach { out[it.id] = PatchTarget(id = it.id, kind = PatchKind.SampleRow, block = UiBlock.SampleRow) }
            childNodesOf(node = node).forEach { addNode(node = it, out = out) }
        }
        else -> childNodesOf(node = node).forEach { addNode(node = it, out = out) }
    }
}
