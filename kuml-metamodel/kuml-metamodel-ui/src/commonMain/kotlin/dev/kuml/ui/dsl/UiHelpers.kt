package dev.kuml.ui.dsl

import dev.kuml.ui.A11yRole
import dev.kuml.ui.Dimension
import dev.kuml.ui.ElementRef
import dev.kuml.ui.LiveRegion
import dev.kuml.ui.ScreenRef
import dev.kuml.ui.SectionLayout
import dev.kuml.ui.UiSize

/** Size follows the content. */
public val hug: UiSize = UiSize.Hug

/** Fills the remaining space with the given [weight] (at least 1, checked by the model). */
public fun fill(weight: Int = 1): UiSize = UiSize.Fill(weight = weight)

/** Fixed size from the [Dimension] token scale. */
public fun fixed(token: Dimension): UiSize = UiSize.FixedToken(token = token)

/** Fixed size in dp (at least 1, checked by the model). */
public fun fixed(dp: Int): UiSize = UiSize.FixedDp(dp = dp)

/** Grid layout of a section with [columns] columns (the range is a validator rule, UI-VOC-006). */
public fun grid(columns: Int): SectionLayout = SectionLayout.Grid(columns = columns)

/**
 * Reference to an element by id (forward and child references). Accepts an explicit or derived id of
 * the same screen or a build handle; checked by the resolver at `ui(...)` time (UI-ID-003).
 */
public fun elementRef(id: String): ElementRef = ElementRef(id = id)

/** Reference to a screen by id; checked by the resolver at `ui(...)` time (UI-ID-003, UI-VOC-005). */
public fun screenRef(id: String): ScreenRef = ScreenRef(id = id)

/**
 * Author-set accessibility overrides: only the fields that are set replace the standard
 * accessibility properties (applied by the resolver). There is deliberately no `decorative` and no
 * `headingLevel`: both are derived.
 */
public data class A11yOverride(
    val role: A11yRole? = null,
    val label: String? = null,
    val description: String? = null,
    val focusable: Boolean? = null,
    val tabIndex: Int? = null,
    val readingOrder: Int? = null,
    val hidden: Boolean? = null,
    val liveRegion: LiveRegion? = null,
)

/** Creates an [A11yOverride]; only the given fields override the standard. */
public fun a11y(
    role: A11yRole? = null,
    label: String? = null,
    description: String? = null,
    focusable: Boolean? = null,
    tabIndex: Int? = null,
    readingOrder: Int? = null,
    hidden: Boolean? = null,
    liveRegion: LiveRegion? = null,
): A11yOverride =
    A11yOverride(
        role = role,
        label = label,
        description = description,
        focusable = focusable,
        tabIndex = tabIndex,
        readingOrder = readingOrder,
        hidden = hidden,
        liveRegion = liveRegion,
    )
