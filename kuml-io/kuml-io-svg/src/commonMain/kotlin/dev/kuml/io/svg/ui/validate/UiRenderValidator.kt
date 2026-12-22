package dev.kuml.io.svg.ui.validate

import dev.kuml.io.svg.ui.UiTheme
import dev.kuml.ui.UiModel
import dev.kuml.ui.layout.UiLayout
import dev.kuml.ui.layout.UiLayoutResult
import dev.kuml.ui.validate.UiDiagnostic
import dev.kuml.ui.validate.UiDiagnosticOrder
import dev.kuml.ui.validate.UiValidator

/**
 * The validator rules that need more than the model: the layout (UI-A11Y-016 visual order of the regions,
 * UI-A11Y-022 target size) and the theme (UI-VOC-007 scales, UI-A11Y-011 error by color only, UI-A11Y-023 contrast).
 * Together with [UiValidator] this is the whole rule table of ADR-0019. Pure and without state; it never throws,
 * also not for a layout that does not match the model.
 */
public object UiRenderValidator {
    /**
     * Only the layout and theme rules. Order: the model level first (theme findings, sorted), then every screen of
     * [layout] in layout order (sorted within one screen). A layout of a screen the model does not know is skipped.
     */
    public fun validate(
        model: UiModel,
        layout: UiLayoutResult,
        theme: UiTheme = UiTheme.Wireframe,
    ): List<UiDiagnostic> =
        merge(model = model, parts = collect(model = model, layout = layout, theme = theme), modelFindings = emptyList())

    /**
     * The model rules of [UiValidator] plus the layout and theme rules, in the order of [UiValidator]: the model
     * level first, then every screen in model order; within one bucket by variant (base model first), rule id,
     * element id and message.
     */
    public fun validateAll(
        model: UiModel,
        layout: UiLayoutResult = UiLayout.layout(model = model),
        theme: UiTheme = UiTheme.Wireframe,
    ): List<UiDiagnostic> =
        merge(
            model = model,
            parts = collect(model = model, layout = layout, theme = theme),
            modelFindings = UiValidator.validate(model = model),
        )

    private class Parts(
        val modelLevel: List<UiDiagnostic>,
        val perScreen: Map<String, List<UiDiagnostic>>,
    )

    private fun collect(
        model: UiModel,
        layout: UiLayoutResult,
        theme: UiTheme,
    ): Parts {
        val modelLevel = UiThemeValidator.validate(theme = theme).toMutableList()
        val known = model.screens.mapTo(HashSet()) { it.id }
        val perScreen = LinkedHashMap<String, MutableList<UiDiagnostic>>()
        for (screenLayout in layout.screens) {
            if (screenLayout.screenId !in known) continue
            UiLayoutRules.check(layout = screenLayout, out = perScreen.getOrPut(screenLayout.screenId) { mutableListOf() })
        }
        val themeModel = mutableListOf<UiDiagnostic>()
        UiThemeModelRules.check(model = model, theme = theme, out = themeModel)
        for (d in themeModel) perScreen.getOrPut(d.screenId.orEmpty()) { mutableListOf() } += d
        return Parts(modelLevel = modelLevel, perScreen = perScreen)
    }

    private fun merge(
        model: UiModel,
        parts: Parts,
        modelFindings: List<UiDiagnostic>,
    ): List<UiDiagnostic> {
        val result = ArrayList<UiDiagnostic>()
        result += (modelFindings.filter { it.screenId == null } + parts.modelLevel).sortedWith(UiDiagnosticOrder.comparator)
        val ofScreen = HashMap<String, MutableList<UiDiagnostic>>()
        for (d in modelFindings) {
            val id = d.screenId ?: continue
            ofScreen.getOrPut(id) { mutableListOf() } += d
        }
        for ((id, found) in parts.perScreen) ofScreen.getOrPut(id) { mutableListOf() } += found
        for (id in model.screens.map { it.id }.distinct()) {
            result += (ofScreen[id] ?: emptyList<UiDiagnostic>()).sortedWith(UiDiagnosticOrder.comparator)
        }
        return result
    }
}
