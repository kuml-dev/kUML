package dev.kuml.io.svg.ui

import dev.kuml.ui.layout.UiLayoutWarning

/** Result of the UI renderer: one SVG per screen, one per dialog, plus every warning (layout and renderer). */
public data class UiSvgResult(
    val screens: List<UiSvgScreen>,
    val warnings: List<UiLayoutWarning>,
)

/** SVG of a screen; [dialogs] are the dialogs of the screen as standalone SVGs (open or not). */
public data class UiSvgScreen(
    val screenId: String,
    val svg: String,
    val dialogs: List<UiSvgDialog>,
)

/** Standalone SVG of a dialog. */
public data class UiSvgDialog(
    val dialogId: String,
    val svg: String,
)

/** Codes of the warnings the renderer itself raises (the layout codes are `UI-LAY-*`). */
public object UiSvgCodes {
    /** A layout node refers to a model element the renderer cannot find. */
    public const val UNKNOWN_SOURCE: String = "UI-SVG-001"

    /** The layout tree is nested deeper than the renderer allows; the subtree was cut off. */
    public const val TOO_DEEP: String = "UI-SVG-002"
}
