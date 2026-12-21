package dev.kuml.ui

/** Builder-side handle to a model element; never serialized. */
sealed interface UiRef {
    /** Id of the referenced element. */
    val id: String
}

/** Target for returning focus: an [ElementRef] or [ScreenStart]. */
sealed interface FocusTarget {
    /** The start of the screen. */
    data object ScreenStart : FocusTarget
}

/**
 * Handle to an element. Deliberately a plain class (not a value class, not `@Serializable`):
 * a value class cannot be used with `lateinit`, which the builder relies on (spike result).
 */
class ElementRef(
    override val id: String,
) : UiRef,
    FocusTarget {
    override fun equals(other: Any?): Boolean = other is ElementRef && other.id == id

    override fun hashCode(): Int = id.hashCode()

    override fun toString(): String = "ElementRef($id)"
}

/** Handle to a screen. */
class ScreenRef(
    override val id: String,
) : UiRef {
    override fun equals(other: Any?): Boolean = other is ScreenRef && other.id == id

    override fun hashCode(): Int = id.hashCode()

    override fun toString(): String = "ScreenRef($id)"
}

/** Maps a builder-side [FocusTarget] to the resolved model form. */
fun FocusTarget.toFocusReturn(): FocusReturn =
    when (this) {
        is ElementRef -> FocusReturn.Element(id = id)
        FocusTarget.ScreenStart -> FocusReturn.ScreenStart
    }
