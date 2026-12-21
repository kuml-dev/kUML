package dev.kuml.ui.dsl

import dev.kuml.ui.A11y
import dev.kuml.ui.A11yRole
import dev.kuml.ui.DefaultsContext
import dev.kuml.ui.Spacing
import dev.kuml.ui.UiDefaultsTable
import dev.kuml.ui.UiModel

/** Key of an author a11y override: the screen id and the id of the node (the screen itself: its own id). */
internal data class DraftKey(
    val screenId: String,
    val nodeId: String,
)

/**
 * Result of the builder before the resolver (wave 1a-3): the model with provisional ids and
 * placeholder accessibility, plus the accessibility fields the author set.
 */
internal class UiDraft(
    val model: UiModel,
    val a11yOverrides: Map<DraftKey, A11yOverride>,
)

/** Placeholder accessibility until wave 1a-3 resolves the standard values. */
internal val UNRESOLVED_A11Y: A11y =
    A11y(
        role = A11yRole.Generic,
        label = null,
        description = null,
        focusable = false,
        tabIndex = null,
        readingOrder = null,
        hidden = false,
        decorative = false,
        liveRegion = null,
        headingLevel = null,
    )

/** State of one `ui(...)` call. Deliberately no global state: every call has its own context. */
internal class BuildContext(
    val defaults: UiDefaultsTable,
) {
    private var counter = 0

    /** Number of enclosing forms; above zero, form-excluded blocks are rejected (UI-STR-005). */
    var formDepth = 0

    /** Id of the screen being built. */
    var currentScreenId: String = ""

    val overrides: MutableMap<DraftKey, A11yOverride> = mutableMapOf()

    /** Provisional id `~<kind>-<n>`; the counter is consumed even if the author sets an explicit id. */
    fun nextKey(kind: String): String = "~$kind-${counter++}"

    fun spacing(
        context: DefaultsContext,
        value: Spacing?,
    ): Spacing = value ?: checkNotNull(defaults.spacingPadding.getValue(context).spacing) { "No spacing default for $context" }

    fun padding(
        context: DefaultsContext,
        value: Spacing?,
    ): Spacing = value ?: checkNotNull(defaults.spacingPadding.getValue(context).padding) { "No padding default for $context" }
}
