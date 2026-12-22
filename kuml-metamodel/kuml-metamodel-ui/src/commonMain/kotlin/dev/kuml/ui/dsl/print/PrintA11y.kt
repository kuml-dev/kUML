package dev.kuml.ui.dsl.print

import dev.kuml.ui.A11y
import dev.kuml.ui.dsl.A11yOverride

/**
 * The `a11y = a11y(...)` argument that turns the standard accessibility into [actual], or `null`
 * when the standard already is [actual].
 *
 * [rebuild] gives the accessibility the resolver would compute for an override (the standard plus
 * that override, exactly as the resolver does it); the override is checked against it and reduced to
 * the fields that matter, because the standard of a form depends on its override label.
 *
 * @throws UiPrintException if [actual] cannot be made by any override: a field that is `null`
 *   where the standard is not, or a differing `decorative` or `headingLevel` (both are derived)
 */
internal fun a11yArg(
    id: String,
    actual: A11y,
    rebuild: (A11yOverride?) -> A11y,
): String? {
    val standard = rebuild(null)
    if (actual == standard) return null
    if (actual.decorative != standard.decorative || actual.headingLevel != standard.headingLevel) {
        throw unprintable(
            id = id,
            reason = "its decorative flag or heading level differs from the derived value, and an override cannot set them",
        )
    }
    val candidate = candidateOverride(id = id, actual = actual, standard = standard)
    if (rebuild(candidate) != actual) {
        throw unprintable(id = id, reason = "no a11y override reproduces its accessibility properties")
    }
    return a11yLiteral(override = minimal(actual = actual, candidate = candidate, rebuild = rebuild))
}

private fun candidateOverride(
    id: String,
    actual: A11y,
    standard: A11y,
): A11yOverride {
    fun <T : Any> field(
        name: String,
        value: T?,
        base: T?,
    ): T? {
        if (value == base) return null
        if (value ==
            null
        ) {
            throw unprintable(id = id, reason = "its a11y $name is null where the standard is set, and an override cannot clear it")
        }
        return value
    }
    return A11yOverride(
        role = field(name = "role", value = actual.role, base = standard.role),
        label = field(name = "label", value = actual.label, base = standard.label),
        description = field(name = "description", value = actual.description, base = standard.description),
        focusable = field(name = "focusable", value = actual.focusable, base = standard.focusable),
        tabIndex = field(name = "tabIndex", value = actual.tabIndex, base = standard.tabIndex),
        readingOrder = field(name = "readingOrder", value = actual.readingOrder, base = standard.readingOrder),
        hidden = field(name = "hidden", value = actual.hidden, base = standard.hidden),
        liveRegion = field(name = "liveRegion", value = actual.liveRegion, base = standard.liveRegion),
    )
}

/** Drops every field of [candidate] that the rebuild does not need (for example `role = Form` next to a form label). */
private fun minimal(
    actual: A11y,
    candidate: A11yOverride,
    rebuild: (A11yOverride?) -> A11y,
): A11yOverride {
    var current = candidate
    val reductions: List<(A11yOverride) -> A11yOverride> =
        listOf(
            { it.copy(role = null) },
            { it.copy(label = null) },
            { it.copy(description = null) },
            { it.copy(focusable = null) },
            { it.copy(tabIndex = null) },
            { it.copy(readingOrder = null) },
            { it.copy(hidden = null) },
            { it.copy(liveRegion = null) },
        )
    for (reduce in reductions) {
        val smaller = reduce(current)
        if (smaller != current && rebuild(smaller) == actual) current = smaller
    }
    return current
}
