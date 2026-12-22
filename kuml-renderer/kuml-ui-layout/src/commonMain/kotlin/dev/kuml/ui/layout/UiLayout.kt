package dev.kuml.ui.layout

import dev.kuml.ui.UiModel
import dev.kuml.ui.layout.internal.layoutScreen

/**
 * Deterministic layout of a UI model: a pure function without state, computed in `Int` (logical dp)
 * so that JVM, JS and Wasm give the identical result. The layout types are not serialized.
 */
public object UiLayout {
    /**
     * Lays out every screen (and every dialog, open or not) of [model].
     *
     * @param textScalePercent text enlargement in percent (50..400) for overflow checks
     */
    public fun layout(
        model: UiModel,
        textScalePercent: Int = 100,
    ): UiLayoutResult {
        val metrics = UiTextMetrics(textScalePercent)
        val warnings = ArrayList<UiLayoutWarning>()
        val screens = model.screens.map { layoutScreen(model = model, screen = it, metrics = metrics, warnings = warnings) }
        return UiLayoutResult(screens = screens, warnings = warnings)
    }
}
