package dev.kuml.ui.validate

import dev.kuml.ui.UiCard
import dev.kuml.ui.UiCollection
import dev.kuml.ui.UiDetail
import dev.kuml.ui.UiForm
import dev.kuml.ui.UiNode
import dev.kuml.ui.UiSection

private const val TOP_LEVEL_BASE = 2
private const val DIALOG_BASE = 3
private const val MAX_LEVEL = 3

/** UI-A11Y-014 and -018 (heading structure). */
internal object A11yHeadingRules {
    fun check(
        ctx: ScreenContext,
        walk: A11yWalk,
    ) {
        for (scoped in walk.nodes) {
            val node = scoped.node
            if (titleOf(node = node) == null) continue
            // The builder stores the capped level (3); recompute the real depth from the structure.
            val level = (if (scoped.inDialog != null) DIALOG_BASE else TOP_LEVEL_BASE) + scoped.titledAncestors
            if (level > MAX_LEVEL) {
                ctx.sink.add(
                    ruleId = "UI-A11Y-014",
                    message = "Titled element ${shown(text = node.id)} would be H$level but is rendered as H$MAX_LEVEL.",
                    elementId = node.id,
                )
            }
        }
        if (ctx.screen.title.isBlank() || ctx.screen.a11y.hidden) {
            ctx.sink.add(ruleId = "UI-A11Y-018", message = "The screen has no H1 (its title is empty or hidden).")
        }
    }

    private fun titleOf(node: UiNode): String? =
        when (node) {
            is UiSection -> node.title
            is UiCard -> node.title
            is UiForm -> node.title
            is UiDetail -> node.title
            is UiCollection -> node.title
            else -> null
        }
}
