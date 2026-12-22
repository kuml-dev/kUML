package dev.kuml.ui.validate

import dev.kuml.ui.UiModel

/**
 * Validator of a [UiModel] (ADR-0019 waves 1d-0a and 1d-0b: UI-DLG, UI-ID, UI-STR, UI-VOC and UI-STA rules). Pure and without
 * state; it never throws, also not for a hand-made or loaded model with empty lists, duplicate ids or
 * dangling references. Findings are ordered deterministically: the model level first, then the screens
 * in list order; within one of them by variant (base model first), rule id, element id and message.
 *
 * No rule here needs the builder: a model loaded from JSON is checked exactly like a built one.
 */
object UiValidator {
    private val order =
        compareBy<UiDiagnostic>(
            { it.variant != null },
            { it.variant.orEmpty() },
            { it.ruleId },
            { it.elementId.orEmpty() },
            { it.message },
        )

    fun validate(model: UiModel): List<UiDiagnostic> {
        val result = mutableListOf<UiDiagnostic>()
        val modelSink = DiagnosticSink(screenId = null)
        StructureRules.checkModel(lang = model.lang, sink = modelSink)
        result += modelSink.items.sortedWith(order)
        val facts = ModelFacts(model = model, indexes = model.screens.map { ScreenIndex(screen = it) })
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
            result += sink.items.sortedWith(order)
        }
        return result
    }
}

/** Validates this model; see [UiValidator]. */
fun UiModel.validate(): List<UiDiagnostic> = UiValidator.validate(model = this)
