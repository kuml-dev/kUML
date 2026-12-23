package dev.kuml.ui.layout

import dev.kuml.ui.Device
import dev.kuml.ui.HAlign
import dev.kuml.ui.RegionKind

/** Result of the layout of a whole model. All numbers are logical dp (`Int`). */
public data class UiLayoutResult(
    val screens: List<UiScreenLayout>,
    val warnings: List<UiLayoutWarning>,
)

/**
 * Layout of one screen. [frame] has its origin at (0, 0); every dialog in [dialogs] is an own frame
 * with its own origin (0, 0), laid out even when the dialog is closed.
 */
public data class UiScreenLayout(
    val screenId: String,
    val device: Device,
    val frame: UiLayoutNode,
    val dialogs: List<UiLayoutNode>,
    val readingOrder: List<String>,
    val interactive: List<UiInteractiveBox>,
    val regions: List<UiRegionBox>,
)

/** Node of the layout tree; [rect] is absolute inside its frame. */
public data class UiLayoutNode(
    val id: String,
    val sourceId: String,
    val kind: UiLayoutKind,
    val rect: UiRect,
    val text: UiTextLayout?,
    val visuallyHidden: Boolean,
    val children: List<UiLayoutNode>,
)

/** Rectangle (not named `UiBox`: that is the overlay node of the metamodel). */
public data class UiRect(
    val x: Int,
    val y: Int,
    val width: Int,
    val height: Int,
)

/** Wrapped text of a node. */
public data class UiTextLayout(
    val style: UiTextStyle,
    val lines: List<String>,
    val lineHeight: Int,
    val align: HAlign = HAlign.Start,
)

/** Bounding box of an interactive element, for the target-size checks of wave 4. [frameId] is the screen or dialog id. */
public data class UiInteractiveBox(
    val id: String,
    val sourceId: String,
    val kind: UiLayoutKind,
    val frameId: String,
    val rect: UiRect,
)

/** Bounding box of a region, for UI-A11Y-016. */
public data class UiRegionBox(
    val id: String,
    val kind: RegionKind,
    val rect: UiRect,
)
