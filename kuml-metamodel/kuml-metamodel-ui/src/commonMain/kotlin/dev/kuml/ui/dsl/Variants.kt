package dev.kuml.ui.dsl

import dev.kuml.ui.Patch
import dev.kuml.ui.ScreenVariant
import dev.kuml.ui.UiBlock
import dev.kuml.ui.UiState

/** The only reserved variant name (ADR-0019 K5): it needs an `Error` screen state. */
internal const val ERROR_VARIANT_NAME = "error"

private fun stateRequiresMessage(state: UiState): Boolean = state is UiState.Error && state.message.isEmpty()

/** Throws UI-STA-003 for an `Error` state without a message. */
internal fun requireErrorMessage(
    state: UiState?,
    where: String,
) {
    if (state != null && stateRequiresMessage(state = state)) {
        throw UiBuildException(ruleId = "UI-STA-003", message = "Error state needs a non-empty message ($where).")
    }
}

/** Builder-time checks of a variant header: name, reserved `error`, screen state, duplicates. */
internal fun requireVariantHeader(
    name: String,
    screenState: UiState?,
    existing: List<ScreenVariant>,
) {
    if (existing.any { it.name == name }) {
        throw UiBuildException(ruleId = "UI-STA-002", message = "Variant name ${quoted(name)} is used twice on this screen.")
    }
    requireErrorMessage(state = screenState, where = "screenState of variant ${quoted(name)}")
    if (name == ERROR_VARIANT_NAME && screenState !is UiState.Error) {
        throw UiBuildException(
            ruleId = "UI-STA-004",
            message = "The variant name \"error\" is reserved and needs screenState = UiState.Error(\"...\").",
        )
    }
    if (screenState != null) requireAllowedState(block = UiBlock.Screen, state = screenState)
}

/** Builder-time checks of one patch: it changes something, and the raw target is not patched twice. */
internal fun requirePatchShape(
    variant: String,
    patch: Patch,
    existing: List<Patch>,
) {
    if (patch.state == null && patch.open == null && patch.selectedTabId == null) {
        throw UiBuildException(
            ruleId = "UI-STA-002",
            message = "Patch of variant ${quoted(variant)} changes nothing; set state, open or selectedTab.",
        )
    }
    requireErrorMessage(state = patch.state, where = "patch of variant ${quoted(variant)}")
    if (existing.any { it.targetId == patch.targetId }) {
        throw UiBuildException(
            ruleId = "UI-STA-002",
            message = "Variant ${quoted(variant)} patches the same target (${quoted(patch.targetId)}) twice.",
        )
    }
}
