package dev.kuml.ui.validate

import dev.kuml.ui.UiAction
import dev.kuml.ui.UiBox
import dev.kuml.ui.UiColumn
import dev.kuml.ui.UiDetail
import dev.kuml.ui.UiField
import dev.kuml.ui.UiNode
import dev.kuml.ui.UiRow
import dev.kuml.ui.UiSize

private const val MIN_COLUMN_CHILDREN = 2

/** UI-VOC rules that need to know the surroundings of a node: its form and its action scope. */
internal object ScopeVocabularyRules {
    fun check(ctx: ScreenContext) {
        val walk = ScopeWalk(screen = ctx.screen)
        for (scoped in walk.nodes) {
            val node = scoped.node
            when (node) {
                is UiField -> if (scoped.form == null) fieldOutsideForm(ctx = ctx, node = node)
                is UiDetail -> if (node.entries.isEmpty()) emptyDetail(ctx = ctx, node = node)
                is UiRow -> {
                    container(ctx = ctx, scoped = scoped, children = node.children)
                    handMadeColumns(ctx = ctx, node = node)
                }
                is UiColumn -> container(ctx = ctx, scoped = scoped, children = node.children)
                is UiBox -> container(ctx = ctx, scoped = scoped, children = node.children)
                else -> Unit
            }
        }
        for (form in walk.forms) {
            if (!form.hasAction) {
                ctx.sink.add(
                    ruleId = "UI-VOC-012",
                    message = "Form ${shown(text = form.form.id)} has no action to submit it.",
                    elementId = form.form.id,
                )
            }
        }
        for (scope in walk.scopes) {
            val second = scope.secondPrimaryId ?: continue
            ctx.sink.add(
                ruleId = "UI-VOC-013",
                message = "${scope.primaryCount} primary actions in ${scope.description}; use one primary action per scope.",
                elementId = second,
            )
        }
    }

    private fun fieldOutsideForm(
        ctx: ScreenContext,
        node: UiField,
    ) {
        ctx.sink.add(
            ruleId = "UI-VOC-011",
            message = "Field ${shown(text = node.id)} is not inside a form.",
            elementId = node.id,
        )
    }

    private fun emptyDetail(
        ctx: ScreenContext,
        node: UiDetail,
    ) {
        ctx.sink.add(
            ruleId = "UI-VOC-012",
            message = "Detail ${shown(text = node.id)} has no entries.",
            elementId = node.id,
        )
    }

    /** UI-VOC-015 (a) and (b): a row, column or box that rebuilds a form or a dialog button row by hand. */
    private fun container(
        ctx: ScreenContext,
        scoped: ScopedNode,
        children: List<UiNode>,
    ) {
        if (children.isEmpty()) return
        val id = scoped.node.id
        if (scoped.form == null && children.all { it is UiField }) {
            ctx.sink.add(
                ruleId = "UI-VOC-015",
                message = "${shown(text = id)} only holds fields outside a form; use a form instead of a hand-made layout.",
                elementId = id,
            )
        }
        if (scoped.directDialogChild && children.all { it is UiAction }) {
            ctx.sink.add(
                ruleId = "UI-VOC-015",
                message = "${shown(text = id)} only holds actions in the body of a dialog; use the dialog footer instead.",
                elementId = id,
            )
        }
    }

    /** UI-VOC-015 (c): a row of several children that all fill the width is a hand-made set of columns. */
    private fun handMadeColumns(
        ctx: ScreenContext,
        node: UiRow,
    ) {
        if (node.children.size >= MIN_COLUMN_CHILDREN && node.children.all { it.width is UiSize.Fill }) {
            ctx.sink.add(
                ruleId = "UI-VOC-015",
                message =
                    "Row ${shown(text = node.id)} fills its width with ${node.children.size} children; " +
                        "this is a hand-made set of columns.",
                elementId = node.id,
            )
        }
    }
}
