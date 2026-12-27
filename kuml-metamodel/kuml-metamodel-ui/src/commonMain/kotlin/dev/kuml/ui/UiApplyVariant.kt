package dev.kuml.ui

import dev.kuml.ui.dsl.IdSuggestion
import dev.kuml.ui.dsl.patchTargetIndex

/**
 * The effective model of one variant: [screenId] with the patches of [variantName] applied, as a
 * model the layout and the renderers take without knowing about variants (ADR-0019 wave 1c).
 *
 * What is applied: the screen state (`screenState`), and per patch the `state` of a region, dialog,
 * node, tab or sample row, `open` of a dialog and the selection of a `tabs` element (exactly the named
 * tab is selected afterwards). The variants of the result are empty (the result is effective, applying
 * again is a no-op), every other screen and all other fields stay unchanged.
 *
 * The data is applied as it is; nothing is checked against [UiStateMatrix] here (a loaded model is
 * validated separately). The derived accessibility is not computed again, with one exception: a node
 * that gets the state `Loading` and has no live region becomes a polite live region, as the builder
 * does it. An open dialog is data only: it does not make the rest of the screen inert in the layout.
 *
 * @throws IllegalArgumentException for an unknown screen, variant or patch target (with a suggestion)
 */
public fun UiModel.applyVariant(
    screenId: String,
    variantName: String,
): UiModel {
    val screen =
        screens.firstOrNull { it.id == screenId }
            ?: throw IllegalArgumentException(unknown(what = "screen", name = screenId, candidates = screens.map { it.id }))
    val variant =
        screen.variants.firstOrNull { it.name == variantName }
            ?: throw IllegalArgumentException(
                unknown(what = "variant of screen '$screenId'", name = variantName, candidates = screen.variants.map { it.name }),
            )
    val index = patchTargetIndex(screen = screen)
    for (patch in variant.patches) {
        if (patch.targetId !in index) {
            throw IllegalArgumentException(unknown(what = "patch target", name = patch.targetId, candidates = index.keys.toList()))
        }
        val tab = patch.selectedTabId
        if (tab != null && tab !in index) {
            throw IllegalArgumentException(unknown(what = "selected tab", name = tab, candidates = index.keys.toList()))
        }
    }
    val effective = VariantApplier(patches = variant.patches.associateBy { it.targetId }).screen(screen = screen, variant = variant)
    return copy(screens = screens.map { if (it.id == screenId) effective else it })
}

/** Same as [UiModel.applyVariant] for a [screen] of [model]. */
public fun applyVariant(
    model: UiModel,
    screen: UiScreen,
    variantName: String,
): UiModel = model.applyVariant(screenId = screen.id, variantName = variantName)

private fun unknown(
    what: String,
    name: String,
    candidates: List<String>,
): String {
    val shown = if (name.length > MAX_SHOWN_LENGTH) name.take(MAX_SHOWN_LENGTH) + "..." else name
    val suggestion = IdSuggestion.closest(raw = name, candidates = candidates)
    val hint = if (suggestion == null) "" else "; did you mean `$suggestion`?"
    return "Unknown $what \"$shown\"$hint"
}

private const val MAX_SHOWN_LENGTH = 40
