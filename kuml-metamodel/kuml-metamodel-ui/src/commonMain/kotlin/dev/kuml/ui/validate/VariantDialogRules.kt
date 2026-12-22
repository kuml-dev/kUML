package dev.kuml.ui.validate

private const val MAX_LISTED = 5

/**
 * UI-DLG-007 over the resolved states of a screen: the base model and every variant. The open flag of a
 * dialog in a variant is computed from the patches directly (the same result as `applyVariant`, without
 * its recursive tree rewrite), and a variant with an unknown patch target is skipped: that finding
 * belongs to UI-ID-003.
 *
 * A dialog inside a dialog cannot be expressed in the model (a dialog is not a node), so only the
 * second open dialog is detectable.
 */
internal object VariantDialogRules {
    fun check(ctx: ScreenContext) {
        val dialogs = ctx.screen.dialogs
        report(ctx = ctx, open = dialogs.filter { it.open }.map { it.id }, variant = null)
        for (variant in ctx.screen.variants) {
            val known =
                variant.patches.all {
                    it.targetId in ctx.index.byId &&
                        (it.selectedTabId == null || it.selectedTabId in ctx.index.byId)
                }
            if (!known) continue
            val patches = variant.patches.associateBy { it.targetId }
            val open = dialogs.filter { patches[it.id]?.open ?: it.open }.map { it.id }
            report(ctx = ctx, open = open, variant = variant.name)
        }
    }

    private fun report(
        ctx: ScreenContext,
        open: List<String>,
        variant: String?,
    ) {
        if (open.size < 2) return
        val listed = open.take(MAX_LISTED).joinToString(separator = ", ") { shown(text = it) }
        val more = if (open.size > MAX_LISTED) ", ..." else ""
        ctx.sink.add(
            ruleId = "UI-DLG-007",
            message = "${open.size} dialogs are open at the same time ($listed$more); at most one may be open.",
            elementId = open[1],
            variant = variant,
        )
    }
}
