package dev.kuml.mcp.tools

import dev.kuml.ui.CollectionCol
import dev.kuml.ui.CollectionRow
import dev.kuml.ui.DetailEntry
import dev.kuml.ui.UiAction
import dev.kuml.ui.UiCollection
import dev.kuml.ui.UiDialog
import dev.kuml.ui.UiField
import dev.kuml.ui.UiModel
import dev.kuml.ui.UiNode
import dev.kuml.ui.UiRegion
import dev.kuml.ui.UiScreen
import dev.kuml.ui.UiState
import dev.kuml.ui.UiTab

/** `kuml.describe` output for one element of a UI model (ADR-0019 wave 2a). */
internal object UiElementDescription {
    /** Returns the description, or null when no element with [elementId] exists in [model]. */
    internal fun describe(
        model: UiModel,
        elementId: String,
    ): String? {
        val walk = UiElementWalk(model)
        val entry = walk.entries.firstOrNull { it.id == elementId } ?: return null
        val sb = StringBuilder()
        sb.appendLine("[${entry.kind}] ${entry.label?.let { clean(it) } ?: "(no label)"} (id: ${clean(entry.id)})")
        entry.screenId?.let { sb.appendLine("Screen: ${clean(it)}") }
        entry.parentId?.let { sb.appendLine("Parent: ${clean(it)}") }
        properties(entry.node).forEach { sb.appendLine("  $it") }
        val children = walk.entries.filter { it.parentId == entry.id }
        if (children.isNotEmpty()) {
            sb.appendLine("Children: " + children.joinToString(", ") { "${clean(it.id)} (${it.kind})" })
        }
        val screen = model.screens.firstOrNull { it.id == entry.screenId }
        val patches =
            screen?.variants.orEmpty().flatMap { v ->
                v.patches.filter { it.targetId == entry.id }.map { p ->
                    val parts =
                        listOfNotNull(
                            p.state?.let { "state=${stateText(it)}" },
                            p.open?.let { "open=$it" },
                            p.selectedTabId?.let { "selectedTab=${clean(it)}" },
                        )
                    "variant \"${clean(v.name)}\": ${parts.joinToString(", ")}"
                }
            }
        if (patches.isNotEmpty()) sb.appendLine("Variant patches: " + patches.joinToString("; "))
        sb.appendLine("Reference: ${if (entry.kind == "Screen") "screenRef" else "elementRef"}(\"${clean(entry.id)}\")")
        return sb.toString().trimEnd()
    }

    private fun properties(node: Any?): List<String> =
        when (node) {
            is UiScreen ->
                listOf(
                    "device=${node.device}",
                    "state=${stateText(node.state)}",
                    "variants=${node.variants.joinToString { clean(it.name) }}",
                )
            is UiRegion -> listOf("kind=${node.kind}")
            is UiDialog -> listOf("open=${node.open}", "closeOnEscape=${node.closeOnEscape}", "actions=${node.actions}")
            is UiField ->
                listOf(
                    "kind=${node.kind::class.simpleName}",
                    "required=${node.required}",
                    "state=${stateText(node.state)}",
                    "autocomplete=${node.autocomplete ?: "(derived)"}",
                )
            is UiAction ->
                listOf(
                    "intent=${node.intent}",
                    "emphasis=${node.emphasis}",
                    "target=${node.target ?: "(none)"}",
                    "state=${stateText(node.state)}",
                )
            is UiCollection ->
                listOf(
                    "presentation=${node.presentation}",
                    "columns=${node.cols.size}",
                    "sampleRows=${node.rows.size}",
                    "rowTarget=${node.rowTarget ?: "(none)"}",
                )
            is UiTab -> listOf("selected=${node.selected}")
            is DetailEntry -> listOf("value=${clean(node.value)}")
            is CollectionCol -> listOf("align=${node.align}")
            is CollectionRow -> listOf("cells=${node.cells.size}")
            is UiNode -> listOf("state=${stateText(node.state)}")
            else -> emptyList()
        }

    private fun stateText(state: UiState): String =
        when (state) {
            is UiState.Error -> "Error(${clean(state.message)})"
            else -> state::class.simpleName.orEmpty()
        }

    private fun clean(text: String): String = UiScriptValidation.sanitizeUiText(text).take(120)
}
