package dev.kuml.ui.validate

import dev.kuml.ui.A11y
import dev.kuml.ui.UiBox

/** UI-A11Y-009, -012 and -013 (reading order, hidden focus targets, tab order). */
internal object A11yFocusRules {
    fun check(
        ctx: ScreenContext,
        walk: A11yWalk,
    ) {
        for (scoped in walk.nodes) {
            val node = scoped.node
            val a11y = node.a11y
            if (node is UiBox && node.children.size > 1 && node.children.any { it.a11y.readingOrder == null }) {
                ctx.sink.add(
                    ruleId = "UI-A11Y-009",
                    message =
                        "Box ${shown(text = node.id)} has ${node.children.size} children but not every child has a readingOrder.",
                    elementId = node.id,
                )
            }
            if (a11y.focusable) {
                when {
                    a11y.hidden -> hiddenFocus(ctx = ctx, id = node.id, because = "is hidden")
                    scoped.hiddenAncestorId != null ->
                        hiddenFocus(ctx = ctx, id = node.id, because = "sits in the hidden ${shown(text = scoped.hiddenAncestorId)}")
                }
            }
            tabIndex(ctx = ctx, id = node.id, a11y = a11y)
        }
        for (region in ctx.screen.regions) {
            if (region.a11y.focusable && region.a11y.hidden) hiddenFocus(ctx = ctx, id = region.id, because = "is hidden")
            tabIndex(ctx = ctx, id = region.id, a11y = region.a11y)
        }
        for (dialog in ctx.screen.dialogs) {
            if (dialog.a11y.focusable && dialog.a11y.hidden) hiddenFocus(ctx = ctx, id = dialog.id, because = "is hidden")
            tabIndex(ctx = ctx, id = dialog.id, a11y = dialog.a11y)
        }
        tabIndex(ctx = ctx, id = null, a11y = ctx.screen.a11y)
    }

    private fun hiddenFocus(
        ctx: ScreenContext,
        id: String,
        because: String,
    ) {
        ctx.sink.add(
            ruleId = "UI-A11Y-012",
            message = "Element ${shown(text = id)} is focusable but $because, so keyboard focus would land on nothing.",
            elementId = id,
        )
    }

    private fun tabIndex(
        ctx: ScreenContext,
        id: String?,
        a11y: A11y,
    ) {
        val value = a11y.tabIndex ?: return
        if (value > 0) {
            val what = if (id == null) "The screen" else "Element ${shown(text = id)}"
            ctx.sink.add(
                ruleId = "UI-A11Y-013",
                message = "$what has a positive tabIndex ($value); it overrides the natural tab order.",
                elementId = id,
            )
        }
    }
}
