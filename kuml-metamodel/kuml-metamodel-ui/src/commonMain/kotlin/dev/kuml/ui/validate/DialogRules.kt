package dev.kuml.ui.validate

import dev.kuml.ui.A11yRole
import dev.kuml.ui.ActionIntent
import dev.kuml.ui.DialogActions
import dev.kuml.ui.FocusReturn
import dev.kuml.ui.UiAction
import dev.kuml.ui.UiState
import dev.kuml.ui.UiText

/** UI-DLG rules on the base model (UI-DLG-007, the only rule over resolved variant states, is in [VariantDialogRules]). */
internal object DialogRules {
    fun check(ctx: ScreenContext) {
        for (scope in ctx.index.dialogScopes) {
            accessibleName(ctx = ctx, scope = scope)
            returnFocus(ctx = ctx, scope = scope)
            initialFocus(ctx = ctx, scope = scope)
            focusTrap(ctx = ctx, scope = scope)
            escape(ctx = ctx, scope = scope)
            destructiveFocus(ctx = ctx, scope = scope)
            role(ctx = ctx, scope = scope)
            footer(ctx = ctx, scope = scope)
            openInBase(ctx = ctx, scope = scope)
            alertDescription(ctx = ctx, scope = scope)
        }
    }

    /** UI-DLG-001. */
    private fun accessibleName(
        ctx: ScreenContext,
        scope: DialogScope,
    ) {
        val dialog = scope.dialog
        if (dialog.title.isBlank() && dialog.a11y.label.isNullOrBlank()) {
            ctx.sink.add(
                ruleId = "UI-DLG-001",
                message = "Dialog has no accessible name (empty title and no a11y label).",
                elementId = dialog.id,
            )
        }
    }

    /** UI-DLG-002: the first applicable cause only. */
    private fun returnFocus(
        ctx: ScreenContext,
        scope: DialogScope,
    ) {
        val dialog = scope.dialog
        val focus = dialog.returnFocusTo as? FocusReturn.Element ?: return
        val target = ctx.index.byId[focus.id]
        val problem =
            when {
                target == null -> "refers to an unknown element"
                focus.id == dialog.id || focus.id in scope.ids -> "refers to an element inside the dialog itself"
                !target.focusable -> "refers to an element that is not focusable"
                else -> null
            }
        if (problem != null) {
            ctx.sink.add(
                ruleId = "UI-DLG-002",
                message = "returnFocusTo ${shown(text = focus.id)} $problem.",
                elementId = dialog.id,
            )
        }
    }

    /** UI-DLG-003: the first applicable cause only. */
    private fun initialFocus(
        ctx: ScreenContext,
        scope: DialogScope,
    ) {
        val dialog = scope.dialog
        val id = dialog.initialFocus ?: return
        val target = ctx.index.byId[id]
        val problem =
            when {
                target == null -> "refers to an unknown element"
                id !in scope.ids -> "refers to an element outside the dialog"
                !target.focusable -> "refers to an element that is not focusable"
                target.state == UiState.Disabled -> "refers to a disabled element"
                else -> null
            }
        if (problem != null) {
            ctx.sink.add(ruleId = "UI-DLG-003", message = "initialFocus ${shown(text = id)} $problem.", elementId = dialog.id)
        }
    }

    /** UI-DLG-004. */
    private fun focusTrap(
        ctx: ScreenContext,
        scope: DialogScope,
    ) {
        if (scope.focusTargets.isEmpty()) {
            ctx.sink.add(
                ruleId = "UI-DLG-004",
                message = "Dialog has no focusable element that is not hidden; focus would be trapped.",
                elementId = scope.dialog.id,
            )
        }
    }

    /** UI-DLG-005. */
    private fun escape(
        ctx: ScreenContext,
        scope: DialogScope,
    ) {
        if (!scope.dialog.closeOnEscape) {
            ctx.sink.add(ruleId = "UI-DLG-005", message = "Dialog does not close on Escape.", elementId = scope.dialog.id)
        }
    }

    /** UI-DLG-006: effective initial focus (initialFocus, else the first focusable element) is destructive. */
    private fun destructiveFocus(
        ctx: ScreenContext,
        scope: DialogScope,
    ) {
        val dialog = scope.dialog
        val initial = dialog.initialFocus
        val effective = if (initial != null) ctx.index.byId[initial] else scope.focusTargets.firstOrNull()
        val action = effective?.node as? UiAction ?: return
        if (action.intent == ActionIntent.Destructive) {
            ctx.sink.add(
                ruleId = "UI-DLG-006",
                message = "Initial focus lands on the destructive action ${shown(text = action.id)}.",
                elementId = dialog.id,
            )
        }
    }

    /** UI-DLG-008 and UI-DLG-009. */
    private fun role(
        ctx: ScreenContext,
        scope: DialogScope,
    ) {
        val dialog = scope.dialog
        val role = dialog.a11y.role
        if (role != A11yRole.Dialog && role != A11yRole.AlertDialog) {
            ctx.sink.add(ruleId = "UI-DLG-008", message = "Dialog role is $role; use Dialog or AlertDialog.", elementId = dialog.id)
        }
        val destructive = scope.elements.any { (it.node as? UiAction)?.intent == ActionIntent.Destructive }
        if (role == A11yRole.Dialog && destructive) {
            ctx.sink.add(
                ruleId = "UI-DLG-009",
                message = "Dialog contains a destructive action; the role AlertDialog fits better.",
                elementId = dialog.id,
            )
        }
    }

    /** UI-DLG-010 and UI-DLG-011 over the footer actions. */
    private fun footer(
        ctx: ScreenContext,
        scope: DialogScope,
    ) {
        val dialog = scope.dialog
        val actions = dialog.footer.filterIsInstance<UiAction>()
        val canCancel = actions.any { it.intent == ActionIntent.Secondary && it.target == null }
        if (actions.size >= 2 && !canCancel) {
            ctx.sink.add(
                ruleId = "UI-DLG-010",
                message = "Dialog has ${actions.size} footer actions but no Secondary action without a target to cancel.",
                elementId = dialog.id,
            )
        }
        val lastIsPrimary = actions.lastOrNull()?.intent == ActionIntent.Primary
        if (dialog.actions == DialogActions.End && actions.any { it.intent == ActionIntent.Primary } && !lastIsPrimary) {
            ctx.sink.add(
                ruleId = "UI-DLG-011",
                message = "With actions at the end the Primary action should be the last footer action.",
                elementId = dialog.id,
            )
        }
    }

    /** UI-DLG-012: only the base model; a variant may open a dialog that returns to an element. */
    private fun openInBase(
        ctx: ScreenContext,
        scope: DialogScope,
    ) {
        val dialog = scope.dialog
        if (dialog.open && dialog.returnFocusTo !is FocusReturn.ScreenStart) {
            ctx.sink.add(
                ruleId = "UI-DLG-012",
                message = "Dialog is open in the base model, so returnFocusTo must be the screen start (there is no trigger on load).",
                elementId = dialog.id,
            )
        }
    }

    /** UI-DLG-013. */
    private fun alertDescription(
        ctx: ScreenContext,
        scope: DialogScope,
    ) {
        val dialog = scope.dialog
        val hasText = scope.elements.take(scope.childCount).any { it.node is UiText }
        if (dialog.a11y.role == A11yRole.AlertDialog && dialog.a11y.description.isNullOrBlank() && !hasText) {
            ctx.sink.add(ruleId = "UI-DLG-013", message = "Alert dialog has no description and no text content.", elementId = dialog.id)
        }
    }
}
