package dev.kuml.ui

import kotlinx.serialization.Serializable

/** Entry of a detail block. */
@Serializable
data class DetailEntry(
    val id: String,
    val label: String,
    val value: String,
)

/** Column of a collection. */
@Serializable
data class CollectionCol(
    val id: String,
    val header: String,
    val width: UiSize,
    val align: HAlign,
)

/** Sample row of a collection. */
@Serializable
data class CollectionRow(
    val id: String,
    val cells: List<String>,
    val state: UiState,
)

/** Slot content of a collection for the empty, loading and error situation; `null` means no slot. */
@Serializable
data class CollectionSlots(
    val empty: List<UiNode>?,
    val loading: List<UiNode>?,
    val error: List<UiNode>?,
)

/** Tab of a tabs block. [selected] is the selection; the `Selected` state is not allowed on a tab. */
@Serializable
data class UiTab(
    val id: String,
    val label: String,
    val selected: Boolean,
    val icon: String?,
    val state: UiState,
    val children: List<UiNode>,
)
