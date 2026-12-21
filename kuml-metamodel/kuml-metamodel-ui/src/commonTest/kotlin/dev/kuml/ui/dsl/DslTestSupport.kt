package dev.kuml.ui.dsl

import dev.kuml.ui.RegionKind
import dev.kuml.ui.UiBox
import dev.kuml.ui.UiCard
import dev.kuml.ui.UiCollection
import dev.kuml.ui.UiColumn
import dev.kuml.ui.UiDetail
import dev.kuml.ui.UiForm
import dev.kuml.ui.UiModel
import dev.kuml.ui.UiNode
import dev.kuml.ui.UiRow
import dev.kuml.ui.UiScreen
import dev.kuml.ui.UiSection
import dev.kuml.ui.UiTabs
import io.kotest.assertions.throwables.shouldThrow

/** Builds a model with one short-form screen whose content is [block]. */
internal fun contentModel(block: ContentScope.() -> Unit): UiModel =
    ui(name = "m", lang = "en") {
        screen(title = "S", block = block)
    }

/** Content nodes of the (single) screen of [contentModel]. */
internal fun contentOf(block: ContentScope.() -> Unit): List<UiNode> = contentModel(block = block).screens.single().content()

internal fun UiScreen.content() = regions.single { it.kind == RegionKind.Content }.children

/** Builds one node through [block] and returns it. */
internal inline fun <reified T : UiNode> nodeOf(noinline block: ContentScope.() -> Unit): T = contentOf(block = block).single() as T

internal fun expectRule(
    ruleId: String?,
    block: () -> Unit,
): UiBuildException {
    val e = shouldThrow<UiBuildException> { block() }
    if (e.ruleId != ruleId) throw AssertionError("Expected rule $ruleId but was ${e.ruleId}: ${e.message}")
    return e
}

/** All ids of a model: screens, regions, dialogs, nodes, tabs, columns, rows and entries. */
internal fun allIds(model: UiModel): List<String> {
    val ids = mutableListOf<String>()

    fun walk(node: UiNode) {
        ids += node.id
        when (node) {
            is UiSection -> node.children.forEach(::walk)
            is UiCard -> node.children.forEach(::walk)
            is UiForm -> node.children.forEach(::walk)
            is UiColumn -> node.children.forEach(::walk)
            is UiRow -> node.children.forEach(::walk)
            is UiBox -> node.children.forEach(::walk)
            is UiDetail -> node.entries.forEach { ids += it.id }
            is UiTabs ->
                node.tabs.forEach { tab ->
                    ids += tab.id
                    tab.children.forEach(::walk)
                }
            is UiCollection -> {
                node.cols.forEach { ids += it.id }
                node.rows.forEach { ids += it.id }
                listOfNotNull(node.slots.empty, node.slots.loading, node.slots.error).flatten().forEach(::walk)
            }
            else -> Unit
        }
    }
    for (screen in model.screens) {
        ids += screen.id
        screen.regions.forEach { region ->
            ids += region.id
            region.children.forEach(::walk)
        }
        screen.dialogs.forEach { dialog ->
            ids += dialog.id
            dialog.children.forEach(::walk)
            dialog.footer.forEach(::walk)
        }
    }
    return ids
}

/** Builds the draft and resolves it, keeping the warnings. */
internal fun resolved(block: UiModelScope.() -> Unit): UiResolution =
    resolveDraft(draft = buildUiDraft(name = "m", lang = "en", schemaVersion = 1, block = block))

/** Every [UiNode] of a model (regions, dialogs, footers, tab content and slot content included). */
internal fun allNodes(model: UiModel): List<UiNode> {
    val out = mutableListOf<UiNode>()

    fun walk(node: UiNode) {
        out += node
        childNodesOf(node = node).forEach(::walk)
    }
    for (screen in model.screens) {
        screen.regions.forEach { region -> region.children.forEach(::walk) }
        screen.dialogs.forEach { dialog ->
            dialog.children.forEach(::walk)
            dialog.footer.forEach(::walk)
        }
    }
    return out
}

internal fun UiModel.nodeById(id: String): UiNode = allNodes(model = this).single { it.id == id }
