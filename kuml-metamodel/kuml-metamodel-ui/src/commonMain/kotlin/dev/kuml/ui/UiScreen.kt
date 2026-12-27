package dev.kuml.ui

import kotlinx.serialization.Serializable

/**
 * Screen. By convention [regions] is in canonical order and holds exactly one `Content` region;
 * that is a validator rule (UI-STR-008/009), not enforced here so loaded models stay checkable.
 */
@Serializable
public data class UiScreen(
    val id: String,
    val title: String,
    val showTitle: Boolean,
    val device: Device,
    val state: UiState,
    val regions: List<UiRegion>,
    val dialogs: List<UiDialog>,
    val a11y: A11y,
    /** Named variants of this screen in declaration order (wave 1c); empty for a screen without variants. */
    val variants: List<ScreenVariant> = emptyList(),
)

/** Region (landmark) of a screen. Not a [UiNode]: regions only occur directly in a screen. */
@Serializable
public data class UiRegion(
    val id: String,
    val kind: RegionKind,
    val label: String?,
    val align: CrossAlign,
    val arrange: MainArrange,
    val spacing: Spacing,
    val padding: Spacing,
    val width: UiSize,
    val height: UiSize,
    val state: UiState,
    val a11y: A11y,
    val children: List<UiNode>,
)

/**
 * Dialog. Not a [UiNode]. Deliberately without width and height: the dialog width comes from
 * the theme.
 */
@Serializable
public data class UiDialog(
    val id: String,
    val title: String,
    val returnFocusTo: FocusReturn,
    val initialFocus: String?,
    val actions: DialogActions,
    val closeOnEscape: Boolean,
    val open: Boolean,
    val spacing: Spacing,
    val padding: Spacing,
    val state: UiState,
    val a11y: A11y,
    val children: List<UiNode>,
    val footer: List<UiNode>,
)
