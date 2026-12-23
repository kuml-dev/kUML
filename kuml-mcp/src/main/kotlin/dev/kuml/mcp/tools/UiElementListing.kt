package dev.kuml.mcp.tools

import dev.kuml.ui.UiAction
import dev.kuml.ui.UiBox
import dev.kuml.ui.UiCard
import dev.kuml.ui.UiChip
import dev.kuml.ui.UiCollection
import dev.kuml.ui.UiColumn
import dev.kuml.ui.UiDetail
import dev.kuml.ui.UiDialog
import dev.kuml.ui.UiDivider
import dev.kuml.ui.UiField
import dev.kuml.ui.UiForm
import dev.kuml.ui.UiIcon
import dev.kuml.ui.UiImage
import dev.kuml.ui.UiModel
import dev.kuml.ui.UiNode
import dev.kuml.ui.UiNotice
import dev.kuml.ui.UiPlaceholder
import dev.kuml.ui.UiRegion
import dev.kuml.ui.UiRow
import dev.kuml.ui.UiScreen
import dev.kuml.ui.UiSection
import dev.kuml.ui.UiSpacer
import dev.kuml.ui.UiStat
import dev.kuml.ui.UiTabs
import dev.kuml.ui.UiText

/** One addressable element of a UI model, as `kuml.list_elements` and `kuml.describe` see it. */
internal data class UiElementEntry(
    val kind: String,
    val id: String,
    val label: String?,
    val depth: Int,
    val parentId: String?,
    val screenId: String?,
    val node: Any?,
)

/**
 * Flattens a [UiModel] into addressable entries (screens, regions, dialogs, nodes, tabs, columns, rows, entries).
 * Hostile-input safe: depth and entry count are capped; [truncated] says whether a cap was hit.
 */
internal class UiElementWalk(
    model: UiModel,
) {
    val entries: MutableList<UiElementEntry> = mutableListOf()
    var truncated: Boolean = false
        private set

    init {
        for (screen in model.screens) screen(screen)
    }

    private fun add(entry: UiElementEntry): Boolean {
        if (entries.size >= MAX_ENTRIES || entry.depth > MAX_DEPTH) {
            truncated = true
            return false
        }
        entries += entry
        return true
    }

    private fun screen(screen: UiScreen) {
        add(
            UiElementEntry(
                kind = "Screen",
                id = screen.id,
                label = screen.title,
                depth = 0,
                parentId = null,
                screenId = screen.id,
                node = screen,
            ),
        )
        screen.regions.forEach { region(screen = screen, region = it) }
        screen.dialogs.forEach { dialog(screen = screen, dialog = it) }
    }

    private fun region(
        screen: UiScreen,
        region: UiRegion,
    ) {
        if (!add(
                UiElementEntry(
                    kind = "Region",
                    id = region.id,
                    label = region.label ?: region.kind.name,
                    depth = 1,
                    parentId = screen.id,
                    screenId = screen.id,
                    node = region,
                ),
            )
        ) {
            return
        }
        region.children.forEach { visit(screenId = screen.id, parentId = region.id, node = it, depth = 2) }
    }

    private fun dialog(
        screen: UiScreen,
        dialog: UiDialog,
    ) {
        if (!add(
                UiElementEntry(
                    kind = "Dialog",
                    id = dialog.id,
                    label = dialog.title,
                    depth = 1,
                    parentId = screen.id,
                    screenId = screen.id,
                    node = dialog,
                ),
            )
        ) {
            return
        }
        dialog.children.forEach { visit(screenId = screen.id, parentId = dialog.id, node = it, depth = 2) }
        dialog.footer.forEach { visit(screenId = screen.id, parentId = dialog.id, node = it, depth = 2) }
    }

    private fun visit(
        screenId: String,
        parentId: String,
        node: UiNode,
        depth: Int,
    ) {
        if (!add(
                UiElementEntry(
                    kind = node::class.simpleName.orEmpty().removePrefix("Ui"),
                    id = node.id,
                    label = label(node),
                    depth = depth,
                    parentId = parentId,
                    screenId = screenId,
                    node = node,
                ),
            )
        ) {
            return
        }
        when (node) {
            is UiSection -> node.children.forEach { visit(screenId = screenId, parentId = node.id, node = it, depth = depth + 1) }
            is UiCard -> node.children.forEach { visit(screenId = screenId, parentId = node.id, node = it, depth = depth + 1) }
            is UiForm -> node.children.forEach { visit(screenId = screenId, parentId = node.id, node = it, depth = depth + 1) }
            is UiColumn -> node.children.forEach { visit(screenId = screenId, parentId = node.id, node = it, depth = depth + 1) }
            is UiRow -> node.children.forEach { visit(screenId = screenId, parentId = node.id, node = it, depth = depth + 1) }
            is UiBox -> node.children.forEach { visit(screenId = screenId, parentId = node.id, node = it, depth = depth + 1) }
            is UiDetail ->
                node.entries.forEach {
                    add(
                        UiElementEntry(
                            kind = "Entry",
                            id = it.id,
                            label = it.label,
                            depth = depth + 1,
                            parentId = node.id,
                            screenId = screenId,
                            node = it,
                        ),
                    )
                }
            is UiCollection -> {
                node.cols.forEach {
                    add(
                        UiElementEntry(
                            kind = "Col",
                            id = it.id,
                            label = it.header,
                            depth = depth + 1,
                            parentId = node.id,
                            screenId = screenId,
                            node = it,
                        ),
                    )
                }
                node.rows.forEach {
                    add(
                        UiElementEntry(
                            kind = "SampleRow",
                            id = it.id,
                            label = it.cells.joinToString(" | "),
                            depth = depth + 1,
                            parentId = node.id,
                            screenId = screenId,
                            node = it,
                        ),
                    )
                }
                val slots = node.slots
                slots.empty?.forEach { visit(screenId = screenId, parentId = node.id, node = it, depth = depth + 1) }
                slots.loading?.forEach { visit(screenId = screenId, parentId = node.id, node = it, depth = depth + 1) }
                slots.error?.forEach { visit(screenId = screenId, parentId = node.id, node = it, depth = depth + 1) }
            }
            is UiTabs ->
                node.tabs.forEach { tab ->
                    if (add(
                            UiElementEntry(
                                kind = "Tab",
                                id = tab.id,
                                label = tab.label,
                                depth = depth + 1,
                                parentId = node.id,
                                screenId = screenId,
                                node = tab,
                            ),
                        )
                    ) {
                        tab.children.forEach { visit(screenId = screenId, parentId = tab.id, node = it, depth = depth + 2) }
                    }
                }
            else -> Unit
        }
    }

    private fun label(node: UiNode): String? =
        when (node) {
            is UiText -> node.content
            is UiIcon -> node.label ?: node.name
            is UiImage -> node.alt
            is UiPlaceholder -> node.label
            is UiStat -> node.label
            is UiNotice -> node.message
            is UiDetail -> node.title
            is UiForm -> node.title
            is UiField -> node.label
            is UiAction -> node.label
            is UiCollection -> node.title
            is UiTabs -> node.label
            is UiChip -> node.label
            is UiSection -> node.title
            is UiCard -> node.title
            is UiDivider, is UiSpacer, is UiColumn, is UiRow, is UiBox -> null
        }

    internal companion object {
        const val MAX_DEPTH: Int = 12
        const val MAX_ENTRIES: Int = 500
    }
}

/** `kuml.list_elements` output for a UI model (ADR-0019 wave 2a). */
internal object UiElementListing {
    internal fun render(model: UiModel): String {
        val walk = UiElementWalk(model)
        val sb = StringBuilder()
        sb.appendLine("UI model: ${clean(model.name)} (lang=${clean(model.lang)}, ${model.screens.size} screens)")
        sb.appendLine("Reference elements by their id: elementRef(\"id\") / screenRef(\"id\").")
        for (screen in model.screens) {
            sb.appendLine()
            val variants = screen.variants.joinToString(", ") { clean(it.name) }
            sb.appendLine(
                "Screen \"${clean(screen.title)}\" (id: ${clean(screen.id)})" + if (variants.isEmpty()) "" else " variants: [$variants]",
            )
            for (e in walk.entries.filter { it.screenId == screen.id && it.kind != "Screen" }) {
                val label = e.label?.let { " ${'"'}${clean(it)}${'"'}" }.orEmpty()
                sb.appendLine("  ".repeat(e.depth) + "[${e.kind}]$label (id: ${clean(e.id)})")
            }
        }
        if (walk.truncated) sb.appendLine().appendLine("(listing truncated: depth or element limit reached)")
        return sb.toString().trimEnd()
    }

    private fun clean(text: String): String = UiScriptValidation.sanitizeUiText(text).take(80)
}
