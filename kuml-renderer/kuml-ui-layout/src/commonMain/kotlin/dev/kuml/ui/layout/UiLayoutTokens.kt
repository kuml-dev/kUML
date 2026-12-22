package dev.kuml.ui.layout

import dev.kuml.ui.Device
import dev.kuml.ui.Dimension
import dev.kuml.ui.Spacing

/**
 * The only place for layout numbers (logical dp, `Int`). Placeholder values until the theme wave
 * (1b-2) takes over; the anchors of the login example (title 68, field 64, button 40) follow from them.
 */
public object UiLayoutTokens {
    /** Upper bound for every size; larger values are clamped (UI-LAY-006). */
    public const val MAX_DP: Int = 100_000

    /** Maximum nesting depth of model nodes; deeper subtrees are cut off (UI-LAY-005). */
    public const val MAX_DEPTH: Int = 128

    /** Height of a single-line control (input, button). */
    public const val CONTROL_HEIGHT: Int = 40

    /** Horizontal padding of an input. */
    public const val INPUT_PAD_X: Int = 12

    /** Horizontal padding of a button. */
    public const val BUTTON_PAD_X: Int = 16

    /** Intrinsic width of an input (when it is not stretched). */
    public const val INPUT_WIDTH: Int = 240

    /** Height of a multiline input. */
    public const val MULTILINE_HEIGHT: Int = 88

    /** Toggle track width. */
    public const val TOGGLE_TRACK_WIDTH: Int = 40

    /** Toggle track height. */
    public const val TOGGLE_TRACK_HEIGHT: Int = 24

    /** Chip height. */
    public const val CHIP_HEIGHT: Int = 32

    /** Chip horizontal padding. */
    public const val CHIP_PAD_X: Int = 12

    /** Icon size. */
    public const val ICON_SIZE: Int = 24

    /** Gap between an icon and a label. */
    public const val ICON_GAP: Int = 8

    /** Minimum height of the interactive box of a link. */
    public const val LINK_HIT_HEIGHT: Int = 24

    /** Minimum height of a tab. */
    public const val TAB_HEIGHT: Int = 40

    /** Table cell padding (horizontal, vertical). */
    public const val CELL_PAD_X: Int = 12

    /** Table cell padding (vertical). */
    public const val CELL_PAD_Y: Int = 8

    /** Minimum row height of a collection with regular density. */
    public const val ROW_REGULAR: Int = 48

    /** Minimum row height of a collection with compact density. */
    public const val ROW_COMPACT: Int = 36

    /** Width of the navigation column on desktop. */
    public const val NAVIGATION_WIDTH: Int = 240

    /** Width of a detail label on desktop. */
    public const val DETAIL_LABEL_WIDTH: Int = 120

    /** Fixed height of a divider line. */
    public const val DIVIDER_THICKNESS: Int = 1

    /** Spacing token value. */
    public fun spacing(s: Spacing): Int =
        when (s) {
            Spacing.None -> 0
            Spacing.Xs -> 4
            Spacing.S -> 8
            Spacing.M -> 16
            Spacing.L -> 24
            Spacing.Xl -> 32
        }

    /** Dimension token value (fixed widths and heights). */
    public fun dimension(d: Dimension): Int =
        when (d) {
            Dimension.Xs -> 48
            Dimension.S -> 120
            Dimension.M -> 240
            Dimension.L -> 480
            Dimension.Xl -> 640
        }

    /** Device profile: screen width, minimum height, dialog width, columns of a card collection. */
    public data class DeviceProfile(
        val width: Int,
        val minHeight: Int,
        val dialogWidth: Int,
        val cardColumns: Int,
    )

    /** Profile of [device]. */
    public fun profile(device: Device): DeviceProfile =
        when (device) {
            Device.Desktop -> DeviceProfile(width = 1280, minHeight = 800, dialogWidth = 480, cardColumns = 3)
            Device.Phone -> DeviceProfile(width = 390, minHeight = 844, dialogWidth = 358, cardColumns = 1)
        }
}
