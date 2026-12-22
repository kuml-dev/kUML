package dev.kuml.ui.validate

import dev.kuml.ui.ErrorSummary
import dev.kuml.ui.LiveRegion
import dev.kuml.ui.Patch
import dev.kuml.ui.UiCard
import dev.kuml.ui.UiCollection
import dev.kuml.ui.UiField
import dev.kuml.ui.UiForm
import dev.kuml.ui.UiImage
import dev.kuml.ui.UiPlaceholder
import dev.kuml.ui.UiScreen
import dev.kuml.ui.UiSection
import dev.kuml.ui.UiStat
import dev.kuml.ui.UiState

private const val MAX_LISTED = 5

private enum class Announces { Live, Field, Form, Container, CollectionError, Dialog }

/** One element that can make an assertive announcement; whether it does is decided per variant. */
private class Candidate(
    val kind: Announces,
    val id: String,
    val baseState: UiState,
    val gate: Int,
    /** Field: ordinal of the enclosing form (or -1). Form: its own ordinal. */
    val formOrdinal: Int,
    /** Field: whether the enclosing form shows an error summary. Form: whether it does itself. */
    val summaryTop: Boolean,
)

/** The patches of one variant; `null` for the base model. */
private class View(
    private val patches: Map<String, Patch>?,
    val screenState: UiState,
) {
    fun stateOf(
        id: String,
        base: UiState,
    ): UiState = patches?.get(id)?.state ?: base

    fun openOf(
        id: String,
        base: Boolean,
    ): Boolean = patches?.get(id)?.open ?: base

    fun tabOf(
        id: String,
        base: String?,
    ): String? = patches?.get(id)?.selectedTabId ?: base
}

/** Counts the announcements and keeps the first few ids. */
private class Tally {
    var count = 0
    val ids = mutableListOf<String?>()

    fun add(id: String?) {
        count += 1
        if (ids.size < MAX_LISTED) ids += id
    }
}

/**
 * UI-A11Y-017: more than one assertive announcement at the same time, in the base model and in every
 * variant (ADR-0019 2.4). The tree is walked once per screen (candidates and gates); a variant only
 * re-evaluates the gates and the candidates, so the cost is O(variants x (candidates + gates)) and no
 * variant rewrites the tree. A variant with an unknown patch target is skipped (UI-ID-003 reports it).
 *
 * Counted, each at most once and only while on the screen (dialog open, tab selected, slot matching the
 * state of its collection, not hidden): a node with an assertive live region; a field in the error state
 * (when no form with an error summary takes over); a form with an error summary that has a failing field, or
 * a form in the error state; a section, card, stat, image or placeholder in the error state; a collection in
 * the error state with an error slot (the slot counts as a whole, its content does not count again); an
 * open dialog in the error state; the screen in the error state.
 */
internal object A11yLiveRegionRules {
    fun check(
        ctx: ScreenContext,
        walk: A11yWalk,
    ) {
        val screen = ctx.screen
        val candidates = candidates(screen = screen, walk = walk)
        val base = View(patches = null, screenState = screen.state)
        report(ctx = ctx, tally = evaluate(screen = screen, walk = walk, candidates = candidates, view = base), variant = null)
        for (variant in screen.variants) {
            val known =
                variant.patches.all {
                    it.targetId in ctx.index.byId && (it.selectedTabId == null || it.selectedTabId in ctx.index.byId)
                }
            if (!known) continue
            val view = View(patches = variant.patches.associateBy { it.targetId }, screenState = variant.screenState ?: screen.state)
            report(ctx = ctx, tally = evaluate(screen = screen, walk = walk, candidates = candidates, view = view), variant = variant.name)
        }
    }

    private fun candidates(
        screen: UiScreen,
        walk: A11yWalk,
    ): List<Candidate> {
        val out = mutableListOf<Candidate>()
        for (scoped in walk.nodes) {
            if (scoped.inErrorSlot || scoped.hiddenAncestorId != null || scoped.node.a11y.hidden) continue
            val node = scoped.node
            val kind =
                when {
                    node.a11y.liveRegion == LiveRegion.Assertive -> Announces.Live
                    node is UiField -> Announces.Field
                    node is UiForm -> Announces.Form
                    node is UiSection || node is UiCard || node is UiStat || node is UiImage || node is UiPlaceholder ->
                        Announces.Container
                    node is UiCollection && node.slots.error != null -> Announces.CollectionError
                    else -> continue
                }
            out +=
                Candidate(
                    kind = kind,
                    id = node.id,
                    baseState = node.state,
                    gate = scoped.gate,
                    formOrdinal = if (node is UiForm) scoped.ownFormOrdinal else scoped.formOrdinal,
                    summaryTop =
                        if (node is UiForm) {
                            node.errorSummary == ErrorSummary.Top
                        } else {
                            scoped.form?.errorSummary == ErrorSummary.Top
                        },
                )
        }
        for ((position, dialog) in screen.dialogs.withIndex()) {
            if (dialog.a11y.hidden) continue
            out +=
                Candidate(
                    kind = Announces.Dialog,
                    id = dialog.id,
                    baseState = dialog.state,
                    gate = walk.dialogGates[position],
                    formOrdinal = -1,
                    summaryTop = false,
                )
        }
        return out
    }

    private fun gatesActive(
        walk: A11yWalk,
        view: View,
    ): BooleanArray {
        val active = BooleanArray(walk.gates.size)
        for ((i, gate) in walk.gates.withIndex()) {
            val own =
                when (gate.kind) {
                    GateKind.Dialog -> view.openOf(id = gate.ownerId, base = gate.baseOpen)
                    GateKind.Tab -> view.tabOf(id = gate.ownerId, base = walk.baseSelectedTab[gate.ownerId]) == gate.tabId
                    GateKind.ErrorSlot ->
                        view.stateOf(id = gate.ownerId, base = gate.baseState ?: UiState.Default) is UiState.Error
                    GateKind.LoadingSlot -> view.stateOf(id = gate.ownerId, base = gate.baseState ?: UiState.Default) == UiState.Loading
                    GateKind.EmptySlot -> view.stateOf(id = gate.ownerId, base = gate.baseState ?: UiState.Default) == UiState.Empty
                }
            // A parent always comes before its children in the gate list.
            active[i] = own && (gate.parent < 0 || active[gate.parent])
        }
        return active
    }

    private fun evaluate(
        screen: UiScreen,
        walk: A11yWalk,
        candidates: List<Candidate>,
        view: View,
    ): Tally {
        val gates = gatesActive(walk = walk, view = view)

        fun on(c: Candidate): Boolean = c.gate < 0 || gates[c.gate]

        fun stateOf(c: Candidate): UiState = view.stateOf(id = c.id, base = c.baseState)

        val failingFieldInForm = BooleanArray(walk.formCount)
        for (c in candidates) {
            if (c.kind == Announces.Field && c.formOrdinal >= 0 && on(c) && stateOf(c) is UiState.Error) {
                failingFieldInForm[c.formOrdinal] = true
            }
        }
        val tally = Tally()
        for (c in candidates) {
            if (!on(c)) continue
            val error = stateOf(c) is UiState.Error
            val announces =
                when (c.kind) {
                    Announces.Live -> true
                    Announces.Field -> error && (c.formOrdinal < 0 || !c.summaryTop)
                    Announces.Form -> error || (c.summaryTop && c.formOrdinal >= 0 && failingFieldInForm[c.formOrdinal])
                    Announces.Container, Announces.CollectionError, Announces.Dialog -> error
                }
            if (announces) tally.add(c.id)
        }
        if (view.screenState is UiState.Error) tally.add(null)
        return tally
    }

    private fun report(
        ctx: ScreenContext,
        tally: Tally,
        variant: String?,
    ) {
        if (tally.count < 2) return
        val listed = tally.ids.joinToString(separator = ", ") { if (it == null) "the screen" else shown(text = it) }
        val more = if (tally.count > MAX_LISTED) ", ..." else ""
        ctx.sink.add(
            ruleId = "UI-A11Y-017",
            message =
                "${tally.count} assertive announcements are active at the same time ($listed$more); " +
                    "screen readers read only one reliably.",
            elementId = tally.ids[1],
            variant = variant,
        )
    }
}
