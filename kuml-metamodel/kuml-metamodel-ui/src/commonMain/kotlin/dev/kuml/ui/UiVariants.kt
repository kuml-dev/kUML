package dev.kuml.ui

import kotlinx.serialization.Serializable

/**
 * A named variant of a screen (ADR-0019 wave 1c): the screen in another situation, for example with a
 * field in the error state or a dialog open, described as a set of [patches] over the base screen
 * instead of a copy of it.
 *
 * [screenState] replaces the state of the screen itself (`null`: unchanged). The reserved name `error`
 * needs an `Error` screen state with a non-empty message (UI-STA-004). The order of [patches] is the
 * declaration order. A model of the builder never has two patches for the same target.
 *
 * Variants do not change the base model; [applyVariant] computes the effective model.
 */
@Serializable
public data class ScreenVariant(
    val name: String,
    val screenState: UiState?,
    val patches: List<Patch>,
)

/**
 * One change of a [ScreenVariant]: an overlay on the element [targetId] (an element of the screen the
 * variant belongs to). Only the fields that are set take effect, at least one is set:
 * - [state] replaces the state of the target (checked against [UiStateMatrix]),
 * - [open] opens or closes a dialog target,
 * - [selectedTabId] moves the selection of a `tabs` target to one of its tabs.
 */
@Serializable
public data class Patch(
    val targetId: String,
    val state: UiState?,
    val open: Boolean?,
    val selectedTabId: String?,
)
