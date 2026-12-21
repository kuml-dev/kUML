package dev.kuml.ui.dsl

import dev.kuml.ui.A11y
import dev.kuml.ui.A11yRole
import dev.kuml.ui.DefaultsContext
import dev.kuml.ui.Spacing
import dev.kuml.ui.UiDefaultsTable
import dev.kuml.ui.UiModel

/**
 * Result of the builder before the resolver (wave 1a-3). Every node carries its unique provisional
 * build key (`~<kind>-<n>`) as id. [a11yOverrides] and [explicitIds] are side tables keyed by that
 * build key, so two equal explicit ids never share an override.
 */
internal class UiDraft(
    val model: UiModel,
    val a11yOverrides: Map<String, A11yOverride>,
    val explicitIds: Map<String, String>,
)

/** Builder-internal accessibility placeholder; the resolver replaces every occurrence. */
internal val PENDING_A11Y: A11y =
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

    /** Author a11y overrides by build key. */
    val overrides: MutableMap<String, A11yOverride> = mutableMapOf()

    /** Explicit author ids by build key. */
    val explicitIds: MutableMap<String, String> = mutableMapOf()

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
