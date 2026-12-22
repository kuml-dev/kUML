package dev.kuml.ui.validate

/** The UI-A11Y rules that need only the resolved model (wave 1d-1); the layout and theme rules live in `kuml-io-svg`. */
internal object A11yRules {
    /** The rules of one screen. */
    fun check(ctx: ScreenContext) {
        val walk = ctx.a11yWalk
        A11yNameRules.check(ctx = ctx, walk = walk)
        A11yFocusRules.check(ctx = ctx, walk = walk)
        A11yHeadingRules.check(ctx = ctx, walk = walk)
        A11yFieldRules.check(ctx = ctx, walk = walk)
        A11yLiveRegionRules.check(ctx = ctx, walk = walk)
    }

    /** The rules of the whole model (UI-A11Y-010). */
    fun checkModel(
        facts: ModelFacts,
        sink: DiagnosticSink,
    ) = A11yModelRules.check(facts = facts, sink = sink)
}
