package dev.kuml.ui

import kotlinx.serialization.Serializable

/**
 * Resolved accessibility properties of a node. The model stores resolved values only; the
 * author-facing override type belongs to the DSL (wave 1a-2).
 *
 * [decorative] and [headingLevel] are derived, not author-settable.
 */
@Serializable
public data class A11y(
    val role: A11yRole,
    val label: String?,
    val description: String?,
    val focusable: Boolean,
    val tabIndex: Int?,
    val readingOrder: Int?,
    val hidden: Boolean,
    val decorative: Boolean,
    val liveRegion: LiveRegion?,
    val headingLevel: Int?,
)
