package dev.kuml.ui.validate

import dev.kuml.ui.A11y
import dev.kuml.ui.A11yRole
import dev.kuml.ui.UiAction
import dev.kuml.ui.UiChip
import dev.kuml.ui.UiCollection
import dev.kuml.ui.UiField
import dev.kuml.ui.UiIcon
import dev.kuml.ui.UiImage
import dev.kuml.ui.UiTabs

/**
 * The accessible name a resolved node exposes: the resolved `a11y.label` when it is set (the model stores
 * the exposed value, so a blank override means no name), otherwise the element's own text.
 */
private fun exposedName(
    a11y: A11y,
    own: String?,
): String? = a11y.label ?: own

private fun String?.isNameless(): Boolean = this == null || this.isBlank()

/** UI-A11Y-001, -004, -005, -015 and -019 (names, alternatives and roles). */
internal object A11yNameRules {
    fun check(
        ctx: ScreenContext,
        walk: A11yWalk,
    ) {
        for (scoped in walk.nodes) {
            val node = scoped.node
            when (node) {
                is UiAction ->
                    if (exposedName(a11y = node.a11y, own = node.label).isNameless()) {
                        nameless(ctx = ctx, id = node.id, what = "action")
                    }
                is UiChip ->
                    if (node.selectable && exposedName(a11y = node.a11y, own = node.label).isNameless()) {
                        nameless(ctx = ctx, id = node.id, what = "selectable chip")
                    }
                is UiField -> field(ctx = ctx, node = node)
                is UiImage ->
                    if (node.alt != null && node.alt.isBlank()) {
                        ctx.sink.add(
                            ruleId = "UI-A11Y-004",
                            message = "Image ${shown(text = node.id)} has an empty alt text; use null for a decorative image.",
                            elementId = node.id,
                        )
                    }
                is UiCollection -> collection(ctx = ctx, node = node)
                is UiTabs -> tabs(ctx = ctx, node = node)
                else -> Unit
            }
            presentational(ctx = ctx, node = node)
        }
    }

    private fun nameless(
        ctx: ScreenContext,
        id: String,
        what: String,
    ) {
        ctx.sink.add(
            ruleId = "UI-A11Y-001",
            message = "The $what ${shown(text = id)} has no accessible name.",
            elementId = id,
        )
    }

    private fun field(
        ctx: ScreenContext,
        node: UiField,
    ) {
        if (node.label.isBlank()) {
            ctx.sink.add(
                ruleId = "UI-A11Y-005",
                message = "Field ${shown(text = node.id)} has an empty label.",
                elementId = node.id,
            )
        } else if (exposedName(a11y = node.a11y, own = node.label).isNameless()) {
            nameless(ctx = ctx, id = node.id, what = "field")
        }
    }

    private fun collection(
        ctx: ScreenContext,
        node: UiCollection,
    ) {
        if (exposedName(a11y = node.a11y, own = node.title).isNameless()) {
            ctx.sink.add(
                ruleId = "UI-A11Y-015",
                message = "The collection ${shown(text = node.id)} has no accessible name; give it a title or a label.",
                elementId = node.id,
            )
        }
        if (node.rowTarget != null) {
            for (row in node.rows) {
                if (row.cells.firstOrNull().isNameless()) {
                    ctx.sink.add(
                        ruleId = "UI-A11Y-001",
                        message = "Row ${shown(text = row.id)} is a link but its first cell is empty, so it has no accessible name.",
                        elementId = row.id,
                    )
                }
            }
        }
    }

    private fun tabs(
        ctx: ScreenContext,
        node: UiTabs,
    ) {
        if (exposedName(a11y = node.a11y, own = node.label).isNameless()) {
            ctx.sink.add(
                ruleId = "UI-A11Y-015",
                message = "The tabs ${shown(text = node.id)} have no accessible name; give them a label.",
                elementId = node.id,
            )
        }
        for (tab in node.tabs) {
            if (tab.label.isBlank()) nameless(ctx = ctx, id = tab.id, what = "tab")
        }
    }

    /** UI-A11Y-019: Presentational role on an element that carries meaning or can be focused. */
    private fun presentational(
        ctx: ScreenContext,
        node: dev.kuml.ui.UiNode,
    ) {
        if (node.a11y.role != A11yRole.Presentational) return
        val reason =
            when {
                node.a11y.focusable -> "is focusable"
                node is UiImage && node.alt != null -> "has an alt text"
                node is UiIcon && node.label != null -> "has a label"
                !node.a11y.label.isNullOrBlank() -> "has an accessible name"
                !node.a11y.description.isNullOrBlank() -> "has a description"
                else -> return
            }
        ctx.sink.add(
            ruleId = "UI-A11Y-019",
            message = "Element ${shown(text = node.id)} has the role Presentational but $reason.",
            elementId = node.id,
        )
    }
}
