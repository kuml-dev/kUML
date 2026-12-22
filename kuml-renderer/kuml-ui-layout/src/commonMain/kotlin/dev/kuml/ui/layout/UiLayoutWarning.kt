package dev.kuml.ui.layout

/** Severity of a layout warning. */
public enum class UiLayoutSeverity { Info, Warning }

/** Warning of the layout. [elementId] is the id of the layout node concerned. */
public data class UiLayoutWarning(
    val code: String,
    val severity: UiLayoutSeverity,
    val elementId: String,
    val message: String,
)

/** Codes of the layout warnings. */
public object UiLayoutCodes {
    /** A text line is wider than its box. */
    public const val TEXT_OVERFLOW: String = "UI-LAY-001"

    /** Children are wider than their container. */
    public const val HORIZONTAL_OVERFLOW: String = "UI-LAY-002"

    /** Content is taller than a fixed height. */
    public const val VERTICAL_OVERFLOW: String = "UI-LAY-003"

    /** An intent was adapted to the device (info). */
    public const val DEVICE_ADAPTED: String = "UI-LAY-004"

    /** Nesting too deep; the subtree was cut off. */
    public const val TOO_DEEP: String = "UI-LAY-005"

    /** A fixed dp value was clamped. */
    public const val DP_CLAMPED: String = "UI-LAY-006"
}
