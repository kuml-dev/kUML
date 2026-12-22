package dev.kuml.ui.dsl

import dev.kuml.ui.Patch
import dev.kuml.ui.ScreenVariant
import dev.kuml.ui.UiScreen
import dev.kuml.ui.UiState
import dev.kuml.ui.UiStateMatrix
import dev.kuml.ui.UiTabs
import dev.kuml.ui.kind

/** Resolves a raw element reference of the current screen to a final id (may warn, may throw UI-ID-003). */
internal fun interface VariantRefs {
    fun resolve(
        raw: String,
        where: String,
    ): String
}

/**
 * Pass 2 for the variants of one screen: resolves the patch targets to final ids and checks every patch
 * against the final screen (ADR-0019 4.2, UI-STA-001/002/003/007/008, UI-DLG-007). The checks are hard
 * errors of the builder; the validator for loaded models follows in a later wave.
 */
internal class VariantResolver(
    private val screen: UiScreen,
    private val refs: VariantRefs,
) {
    private val index = patchTargetIndex(screen = screen)

    fun resolve(variant: ScreenVariant): ScreenVariant {
        val where = "patch target of variant ${quoted(variant.name)}"
        val patches = variant.patches.map { resolvePatch(variant = variant, patch = it, where = where) }
        val seen = mutableSetOf<String>()
        for (patch in patches) {
            if (!seen.add(patch.targetId)) {
                throw UiBuildException(
                    ruleId = "UI-STA-002",
                    message = "Variant ${quoted(variant.name)} patches ${quoted(patch.targetId)} twice.",
                )
            }
        }
        requireAtMostOneOpenDialog(variant = variant, patches = patches)
        return variant.copy(patches = patches)
    }

    private fun resolvePatch(
        variant: ScreenVariant,
        patch: Patch,
        where: String,
    ): Patch {
        val id = refs.resolve(raw = patch.targetId, where = where)
        val target = checkNotNull(index[id]) { "Resolved id is not an element of the screen" }
        if (!target.patchable) {
            throw UiBuildException(
                ruleId = "UI-STA-002",
                message = "${quoted(id)} (${target.kind}) in variant ${quoted(variant.name)} cannot be patched.",
            )
        }
        val state = patch.state
        if (state != null) checkState(block = target, state = state, id = id)
        if (patch.open != null && target.kind != PatchKind.Dialog) {
            throw UiBuildException(ruleId = "UI-STA-007", message = "open can only be patched on a dialog, not on ${quoted(id)}.")
        }
        val tab = patch.selectedTabId?.let { checkTab(target = target, raw = it, id = id) }
        return patch.copy(targetId = id, selectedTabId = tab)
    }

    private fun checkState(
        block: PatchTarget,
        state: UiState,
        id: String,
    ) {
        val matrixBlock = checkNotNull(block.block)
        if (!UiStateMatrix.isAllowed(block = matrixBlock, state = state)) {
            throw UiBuildException(
                ruleId = "UI-STA-001",
                message =
                    "State ${state.kind()} is not allowed on $matrixBlock ${quoted(id)} " +
                        "(${UiStateMatrix.explain(block = matrixBlock, state = state)}).",
            )
        }
        requireErrorMessage(state = state, where = "patch target ${quoted(id)}")
    }

    private fun checkTab(
        target: PatchTarget,
        raw: String,
        id: String,
    ): String {
        val tabs = target.node as? UiTabs
        if (tabs == null) {
            throw UiBuildException(
                ruleId = "UI-STA-008",
                message = "selectedTab can only be patched on a tabs element, not on ${quoted(id)}.",
            )
        }
        val tabId = refs.resolve(raw = raw, where = "selectedTab of patch on ${quoted(id)}")
        if (tabs.tabs.none { it.id == tabId }) {
            throw UiBuildException(ruleId = "UI-STA-008", message = "${quoted(tabId)} is not a tab of ${quoted(id)}.")
        }
        return tabId
    }

    private fun requireAtMostOneOpenDialog(
        variant: ScreenVariant,
        patches: List<Patch>,
    ) {
        val open = screen.dialogs.associate { it.id to it.open }.toMutableMap()
        for (patch in patches) {
            val value = patch.open
            if (value != null && patch.targetId in open) open[patch.targetId] = value
        }
        if (open.values.count { it } > 1) {
            throw UiBuildException(
                ruleId = "UI-DLG-007",
                message = "Variant ${quoted(variant.name)} opens more than one dialog; at most one dialog can be open.",
            )
        }
    }
}
