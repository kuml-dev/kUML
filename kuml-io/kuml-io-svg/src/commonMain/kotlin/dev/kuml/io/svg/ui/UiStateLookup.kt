package dev.kuml.io.svg.ui

import dev.kuml.ui.A11y
import dev.kuml.ui.CollectionCol
import dev.kuml.ui.CollectionRow
import dev.kuml.ui.DetailEntry
import dev.kuml.ui.UiBox
import dev.kuml.ui.UiCard
import dev.kuml.ui.UiCollection
import dev.kuml.ui.UiColumn
import dev.kuml.ui.UiDetail
import dev.kuml.ui.UiDialog
import dev.kuml.ui.UiForm
import dev.kuml.ui.UiModel
import dev.kuml.ui.UiNode
import dev.kuml.ui.UiRegion
import dev.kuml.ui.UiRow
import dev.kuml.ui.UiScreen
import dev.kuml.ui.UiSection
import dev.kuml.ui.UiState
import dev.kuml.ui.UiTab
import dev.kuml.ui.UiTabs
import dev.kuml.ui.layout.UiLayoutTokens

/**
 * Index of the model by id. A layout node carries no state, only a `sourceId`; the renderer looks the
 * state, intent, severity and required flag up here. Expansion ids (`<parent>/<slot>`) already name their
 * owner in `sourceId`, so no id parsing is needed. First occurrence wins on duplicate ids.
 */
internal class UiStateLookup(
    model: UiModel,
) {
    private val items = HashMap<String, Any>()

    init {
        for (s in model.screens) indexScreen(s)
    }

    fun item(id: String): Any? = items[id]

    fun stateOf(id: String): UiState = stateOfItem(items[id])

    private fun put(
        id: String,
        item: Any,
    ) {
        if (!items.containsKey(id)) items[id] = item
    }

    private fun indexScreen(s: UiScreen) {
        put(id = s.id, item = s)
        val work = ArrayDeque<Pair<UiNode, Int>>()
        for (r in s.regions) {
            put(id = r.id, item = r)
            r.children.forEach { work.addLast(it to 1) }
        }
        for (d in s.dialogs) {
            put(id = d.id, item = d)
            d.children.forEach { work.addLast(it to 1) }
            d.footer.forEach { work.addLast(it to 1) }
        }
        while (work.isNotEmpty()) {
            val (n, depth) = work.removeFirst()
            put(id = n.id, item = n)
            if (depth > UiLayoutTokens.MAX_DEPTH) continue

            fun add(kids: List<UiNode>) = kids.forEach { work.addLast(it to depth + 1) }
            when (n) {
                is UiSection -> add(n.children)
                is UiCard -> add(n.children)
                is UiForm -> add(n.children)
                is UiColumn -> add(n.children)
                is UiRow -> add(n.children)
                is UiBox -> add(n.children)
                is UiTabs ->
                    for (t in n.tabs) {
                        put(id = t.id, item = t)
                        add(t.children)
                    }
                is UiCollection -> {
                    n.cols.forEach { put(id = it.id, item = it) }
                    n.rows.forEach { put(id = it.id, item = it) }
                    n.slots.empty?.let { add(it) }
                    n.slots.loading?.let { add(it) }
                    n.slots.error?.let { add(it) }
                }
                is UiDetail -> n.entries.forEach { put(id = it.id, item = it) }
                else -> Unit
            }
        }
    }
}

internal fun stateOfItem(item: Any?): UiState =
    when (item) {
        is UiNode -> item.state
        is UiRegion -> item.state
        is UiDialog -> item.state
        is UiScreen -> item.state
        is UiTab -> item.state
        is CollectionRow -> item.state
        else -> UiState.Default
    }

internal fun a11yOfItem(item: Any?): A11y? =
    when (item) {
        is UiNode -> item.a11y
        is UiRegion -> item.a11y
        is UiDialog -> item.a11y
        is UiScreen -> item.a11y
        else -> null
    }

internal fun isKnownItem(item: Any?): Boolean =
    item is UiNode ||
        item is UiRegion ||
        item is UiDialog ||
        item is UiScreen ||
        item is UiTab ||
        item is CollectionRow ||
        item is CollectionCol ||
        item is DetailEntry
