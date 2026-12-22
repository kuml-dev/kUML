package dev.kuml.ui.layout.internal

import dev.kuml.ui.RegionKind
import dev.kuml.ui.UiBox
import dev.kuml.ui.UiCard
import dev.kuml.ui.UiColumn
import dev.kuml.ui.UiForm
import dev.kuml.ui.UiIcon
import dev.kuml.ui.UiImage
import dev.kuml.ui.UiNode
import dev.kuml.ui.UiRow
import dev.kuml.ui.UiScreen
import dev.kuml.ui.UiSection
import dev.kuml.ui.UiTabs
import dev.kuml.ui.layout.UiLayoutTokens

/**
 * Reading order of a screen: the title first (even when visually hidden), then the regions in
 * canonical order, then the dialogs in declaration order. Hidden and decorative elements are left out.
 */
internal fun readingOrder(screen: UiScreen): List<String> {
    val out = ArrayList<String>()
    out += "${screen.id}/title"

    fun skip(n: UiNode): Boolean = n.a11y.hidden || n.a11y.decorative || (n is UiIcon && n.label == null) || (n is UiImage && n.alt == null)

    fun walk(
        nodes: List<UiNode>,
        depth: Int,
    ) {
        if (depth > UiLayoutTokens.MAX_DEPTH) return
        for (n in nodes) {
            if (skip(n)) continue
            out += n.id
            when (n) {
                is UiSection -> walk(n.children, depth + 1)
                is UiCard -> walk(n.children, depth + 1)
                is UiForm -> walk(n.children, depth + 1)
                is UiColumn -> walk(n.children, depth + 1)
                is UiRow -> walk(n.children, depth + 1)
                is UiBox ->
                    walk(
                        n.children
                            .withIndex()
                            .sortedWith(compareBy({ it.value.a11y.readingOrder ?: Int.MAX_VALUE }, { it.index }))
                            .map { it.value },
                        depth + 1,
                    )
                is UiTabs -> {
                    n.tabs.forEach { out += it.id }
                    val selected = n.tabs.firstOrNull { it.selected } ?: n.tabs.firstOrNull()
                    if (selected != null) walk(selected.children, depth + 1)
                }
                else -> Unit
            }
        }
    }
    for (kind in listOf(RegionKind.Header, RegionKind.Navigation, RegionKind.Content, RegionKind.Footer)) {
        for (r in screen.regions.filter { it.kind == kind }) {
            if (r.a11y.hidden) continue
            out += r.id
            walk(r.children, 1)
        }
    }
    for (d in screen.dialogs) {
        if (d.a11y.hidden) continue
        out += d.id
        walk(d.children, 1)
        walk(d.footer, 1)
    }
    return out
}
