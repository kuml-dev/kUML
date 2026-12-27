package dev.kuml.ui

/**
 * Builder-side handle to a model element; never serialized. The [id] of a handle returned by a block
 * is an opaque build key (`~<kind>-<n>`), also for nodes with an explicit id: handles are build-time
 * objects and the model stores only final ids. The resolver maps a handle to the final id.
 */
public sealed interface UiRef {
    /** Id of the referenced element. */
    public val id: String
}

/** Target for returning focus: an [ElementRef] or [ScreenStart]. */
public sealed interface FocusTarget {
    /** The start of the screen. */
    public data object ScreenStart : FocusTarget
}

/**
 * Handle to an element. Deliberately a plain class (not a value class, not `@Serializable`):
 * a value class cannot be used with `lateinit`, which the builder relies on (spike result).
 */
public class ElementRef(
    override val id: String,
) : UiRef,
    FocusTarget {
    override fun equals(other: Any?): Boolean = other is ElementRef && other.id == id

    override fun hashCode(): Int = id.hashCode()

    override fun toString(): String = "ElementRef($id)"
}

/** Handle to a screen. */
public class ScreenRef(
    override val id: String,
) : UiRef {
    override fun equals(other: Any?): Boolean = other is ScreenRef && other.id == id

    override fun hashCode(): Int = id.hashCode()

    override fun toString(): String = "ScreenRef($id)"
}

/** Maps a builder-side [FocusTarget] to the resolved model form. */
public fun FocusTarget.toFocusReturn(): FocusReturn =
    when (this) {
        is ElementRef -> FocusReturn.Element(id = id)
        FocusTarget.ScreenStart -> FocusReturn.ScreenStart
    }
