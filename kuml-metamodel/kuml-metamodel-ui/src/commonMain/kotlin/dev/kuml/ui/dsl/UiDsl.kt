package dev.kuml.ui.dsl

import dev.kuml.ui.UiDefaults
import dev.kuml.ui.UiModel

/** Marks the scopes of the UI design DSL so that outer scopes are not reachable implicitly. */
@DslMarker
public annotation class UiDsl

/**
 * Builds a UI model. [lang] (BCP-47) is mandatory. [schemaVersion] selects the defaults table; its
 * entry default is permanently 1.
 *
 * The result is resolved: ids are final (explicit or derived by the slug rule, ADR-0019 2.6), element
 * and screen references are checked, and the standard accessibility and heading levels are filled
 * in, with author `a11y` overrides applied on top.
 *
 * @throws IllegalArgumentException for an unknown [schemaVersion]
 * @throws UiBuildException for the hard errors (UI-ID-005, UI-STR-002, UI-STR-005, UI-STA-001 from the builder;
 *   UI-ID-003 unknown reference, UI-VOC-005 screen reference to an element and UI-ID-005 for an explicit
 *   element id equal to the final screen id from the resolver)
 */
public fun ui(
    name: String,
    lang: String,
    schemaVersion: Int = UiModel.DEFAULT_SCHEMA_VERSION,
    block: UiModelScope.() -> Unit,
): UiModel = resolveDraft(draft = buildUiDraft(name = name, lang = lang, schemaVersion = schemaVersion, block = block)).model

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
    return UiDraft(model = model, a11yOverrides = ctx.overrides.toMap(), explicitIds = ctx.explicitIds.toMap())
}
