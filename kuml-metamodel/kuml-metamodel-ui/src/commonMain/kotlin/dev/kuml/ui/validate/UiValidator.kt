package dev.kuml.ui.validate

import dev.kuml.ui.UiModel

/**
 * Validator of a [UiModel] (ADR-0019 waves 1d-0a to 1d-1: UI-DLG, UI-ID, UI-STR, UI-VOC, UI-STA and the UI-A11Y rules that need only the model; the layout and theme rules run in `UiRenderValidator` of `kuml-io-svg`). Pure and without
 * state; it never throws, also not for a hand-made or loaded model with empty lists, duplicate ids or
 * dangling references. Findings are ordered deterministically: the model level first, then the screens
 * in list order; within one of them by variant (base model first), rule id, element id and message.
 *
 * No rule here needs the builder: a model loaded from JSON is checked exactly like a built one.
 */
public object UiValidator {
    public fun validate(model: UiModel): List<UiDiagnostic> {
        val result = mutableListOf<UiDiagnostic>()
        val facts = ModelFacts(model = model, indexes = model.screens.map { ScreenIndex(screen = it) })
        val modelSink = DiagnosticSink(screenId = null)
        StructureRules.checkModel(lang = model.lang, sink = modelSink)
        A11yRules.checkModel(facts = facts, sink = modelSink)
        result += modelSink.items.sortedWith(UiDiagnosticOrder.comparator)
        for (position in model.screens.indices) {
            val sink = DiagnosticSink(screenId = model.screens[position].id)
            val ctx = ScreenContext(facts = facts, position = position, sink = sink)
            StructureRules.check(ctx = ctx)
            IdentityRules.check(ctx = ctx)
            DialogRules.check(ctx = ctx)
            VariantDialogRules.check(ctx = ctx)
            VocabularyRules.check(ctx = ctx)
            ScopeVocabularyRules.check(ctx = ctx)
            StateRules.check(ctx = ctx)
            VariantStateRules.check(ctx = ctx)
            A11yRules.check(ctx = ctx)
            result += sink.items.sortedWith(UiDiagnosticOrder.comparator)
        }
        return result
    }
}

/** Validates this model; see [UiValidator]. */
public fun UiModel.validate(): List<UiDiagnostic> = UiValidator.validate(model = this)
