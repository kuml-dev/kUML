package dev.kuml.ui.validate

import dev.kuml.ui.ActionIntent
import dev.kuml.ui.UiAction
import dev.kuml.ui.UiForm
import dev.kuml.ui.UiNode
import dev.kuml.ui.UiScreen
import dev.kuml.ui.dsl.childNodesOf

/** One place where at most one primary action should live: a region, a form or a dialog. */
internal class ActionScope(
    val description: String,
) {
    var primaryCount = 0
    var secondPrimaryId: String? = null
}

/** A form with the link to the enclosing form; [hasAction] is propagated upwards after the walk. */
internal class FormInfo(
    val form: UiForm,
    val parent: FormInfo?,
) {
    var hasAction = false
}

/**
 * A node with the context it sits in. [form] is the nearest enclosing form, [directDialogChild] is true
 * for a node that is a direct child of a dialog (not of its footer, not nested deeper).
 */
internal class ScopedNode(
    val node: UiNode,
    val form: FormInfo?,
    val directDialogChild: Boolean,
)

/**
 * Iterative walk over every node of a screen (regions, dialog children, dialog footers) with an explicit
 * stack; linear in the number of nodes and free of recursion, so a deep loaded tree cannot overflow the
 * stack. Counts the primary actions per scope while walking. Children of a `tabs` node count as children
 * of the `tabs` node (the tab is skipped).
 */
internal class ScopeWalk(
    screen: UiScreen,
) {
    val nodes: List<ScopedNode>
    val forms: List<FormInfo>
    val scopes: List<ActionScope>

    init {
        val outNodes = mutableListOf<ScopedNode>()
        val outForms = mutableListOf<FormInfo>()
        val outScopes = mutableListOf<ActionScope>()
        val walker = Walker(nodes = outNodes, forms = outForms, scopes = outScopes)
        for (region in screen.regions) {
            val scope = ActionScope(description = "region ${shown(text = region.id)}").also { outScopes += it }
            walker.walk(roots = region.children, scope = scope, directDialogChild = false)
        }
        for (dialog in screen.dialogs) {
            val scope = ActionScope(description = "dialog ${shown(text = dialog.id)}").also { outScopes += it }
            walker.walk(roots = dialog.children, scope = scope, directDialogChild = true)
            walker.walk(roots = dialog.footer, scope = scope, directDialogChild = false)
        }
        // Children are discovered after their form, so one reverse pass lifts "has an action" to every ancestor.
        for (form in outForms.asReversed()) {
            if (form.hasAction) form.parent?.hasAction = true
        }
        nodes = outNodes
        forms = outForms
        scopes = outScopes
    }

    private class Item(
        val node: UiNode,
        val form: FormInfo?,
        val scope: ActionScope,
        val directDialogChild: Boolean,
    )

    private class Walker(
        private val nodes: MutableList<ScopedNode>,
        private val forms: MutableList<FormInfo>,
        private val scopes: MutableList<ActionScope>,
    ) {
        fun walk(
            roots: List<UiNode>,
            scope: ActionScope,
            directDialogChild: Boolean,
        ) {
            val stack = ArrayDeque<Item>()
            roots.asReversed().forEach { stack.addLast(Item(node = it, form = null, scope = scope, directDialogChild = directDialogChild)) }
            while (stack.isNotEmpty()) {
                val item = stack.removeLast()
                nodes += ScopedNode(node = item.node, form = item.form, directDialogChild = item.directDialogChild)
                countAction(item = item)
                var childForm = item.form
                var childScope = item.scope
                val node = item.node
                if (node is UiForm) {
                    childForm = FormInfo(form = node, parent = item.form).also { forms += it }
                    childScope = ActionScope(description = "form ${shown(text = node.id)}").also { scopes += it }
                }
                childNodesOf(node = node).asReversed().forEach {
                    stack.addLast(Item(node = it, form = childForm, scope = childScope, directDialogChild = false))
                }
            }
        }

        private fun countAction(item: Item) {
            val node = item.node
            if (node !is UiAction) return
            item.form?.hasAction = true
            if (node.intent != ActionIntent.Primary) return
            item.scope.primaryCount += 1
            if (item.scope.primaryCount == 2) item.scope.secondPrimaryId = node.id
        }
    }
}
