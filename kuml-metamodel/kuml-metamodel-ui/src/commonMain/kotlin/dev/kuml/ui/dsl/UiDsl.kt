package dev.kuml.ui.dsl

import dev.kuml.ui.UiDefaults
import dev.kuml.ui.UiModel

/** Marks the scopes of the UI design DSL so that outer scopes are not reachable implicitly. */
@DslMarker
annotation class UiDsl

/**
 * Builds a UI model. [lang] (BCP-47) is mandatory. [schemaVersion] selects the defaults table; its
 * entry default is permanently 1.
 *
 * Until wave 1a-3 the result is unresolved: nodes without an explicit `id` carry a provisional id
 * (`~<kind>-<n>`) and the accessibility properties are placeholders.
 *
 * @throws IllegalArgumentException for an unknown [schemaVersion]
 * @throws UiBuildException for the hard builder errors (UI-ID-005, UI-STR-002, UI-STR-005, UI-STA-001)
 */
fun ui(
    name: String,
    lang: String,
    schemaVersion: Int = UiModel.DEFAULT_SCHEMA_VERSION,
    block: UiModelScope.() -> Unit,
): UiModel = buildUiDraft(name = name, lang = lang, schemaVersion = schemaVersion, block = block).model

internal fun buildUiDraft(
    name: String,
    lang: String,
    schemaVersion: Int,
    block: UiModelScope.() -> Unit,
): UiDraft {
    val ctx = BuildContext(defaults = UiDefaults.forVersion(schemaVersion = schemaVersion))
    val scope = UiModelScope(ctx = ctx).apply(block)
    val model =
        UiModel(
            name = name,
            lang = lang,
            schemaVersion = schemaVersion,
            screens = scope.screens.toList(),
            metadata = emptyMap(),
        )
    return UiDraft(model = model, a11yOverrides = ctx.overrides.toMap())
}
