package dev.kuml.ui.validate

import dev.kuml.ui.Patch
import dev.kuml.ui.ScreenVariant
import dev.kuml.ui.UiBlock
import dev.kuml.ui.UiCollection
import dev.kuml.ui.UiState
import dev.kuml.ui.UiTabs

private const val ERROR_VARIANT = "error"

/**
 * UI-STA rules of the variants. Every variant is checked straight from its patches and the screen index
 * (no `applyVariant`), so the work is proportional to the number of patches, a broken variant cannot throw
 * and cannot disturb another one. A patch on an unknown element or tab is UI-ID-003 and skipped here.
 */
internal object VariantStateRules {
    fun check(ctx: ScreenContext) {
        val tabMembers = HashMap<String, Set<String>>()
        val names = HashSet<String>()
        for (variant in ctx.screen.variants) {
            val name = variant.name
            if (!names.add(name)) {
                add(ctx = ctx, variant = name, elementId = null, text = "Variant ${shown(text = name)} is declared more than once.")
            }
            screenState(ctx = ctx, variant = variant)
            val seen = HashSet<String>()
            for (patch in variant.patches) {
                val target = ctx.index.byId[patch.targetId] ?: continue
                if (!seen.add(patch.targetId)) {
                    add(
                        ctx = ctx,
                        variant = name,
                        elementId = patch.targetId,
                        text = "Variant ${shown(text = name)} patches ${shown(text = patch.targetId)} more than once.",
                    )
                    continue
                }
                checkPatch(ctx = ctx, variant = name, patch = patch, target = target, tabMembers = tabMembers)
            }
        }
    }

    private fun add(
        ctx: ScreenContext,
        variant: String,
        elementId: String?,
        text: String,
    ) {
        ctx.sink.add(ruleId = "UI-STA-002", message = text, elementId = elementId, variant = variant)
    }

    private fun screenState(
        ctx: ScreenContext,
        variant: ScreenVariant,
    ) {
        val state = variant.screenState
        if (state != null) {
            StateRules.checkState(ctx = ctx, block = UiBlock.Screen, state = state, elementId = null, variant = variant.name)
        }
        if (variant.name == ERROR_VARIANT && state !is UiState.Error) {
            ctx.sink.add(
                ruleId = "UI-STA-004",
                message = "The variant named \"error\" needs an Error screen state with a message.",
                variant = variant.name,
            )
        }
    }

    private fun checkPatch(
        ctx: ScreenContext,
        variant: String,
        patch: Patch,
        target: IndexedElement,
        tabMembers: MutableMap<String, Set<String>>,
    ) {
        val id = patch.targetId
        if (patch.state == null && patch.open == null && patch.selectedTabId == null) {
            add(ctx = ctx, variant = variant, elementId = id, text = "A patch on ${shown(text = id)} changes nothing.")
        }
        if (!target.patchable) {
            add(ctx = ctx, variant = variant, elementId = id, text = "${shown(text = id)} (${target.kind}) cannot be patched.")
            return
        }
        patchState(ctx = ctx, variant = variant, patch = patch, target = target)
        if (patch.open != null && target.kind != ElementKind.Dialog) {
            ctx.sink.add(
                ruleId = "UI-STA-007",
                message = "open can only be patched on a dialog, not on ${shown(text = id)}.",
                elementId = id,
                variant = variant,
            )
        }
        patch.selectedTabId?.let { selectedTab(ctx = ctx, variant = variant, id = id, tabId = it, target = target, members = tabMembers) }
    }

    private fun patchState(
        ctx: ScreenContext,
        variant: String,
        patch: Patch,
        target: IndexedElement,
    ) {
        val state = patch.state ?: return
        val block = target.block() ?: return
        StateRules.checkState(ctx = ctx, block = block, state = state, elementId = target.id, variant = variant)
        val node = target.node
        if (node is UiCollection) StateRules.missingSlot(ctx = ctx, node = node, state = state, variant = variant)
    }

    private fun selectedTab(
        ctx: ScreenContext,
        variant: String,
        id: String,
        tabId: String,
        target: IndexedElement,
        members: MutableMap<String, Set<String>>,
    ) {
        val tabs = target.node as? UiTabs
        val text =
            when {
                tabs == null -> "selectedTab can only be patched on a tabs element, not on ${shown(text = id)}."
                tabId !in ctx.index.byId -> return
                tabId !in members.getOrPut(id) { tabs.tabs.mapTo(HashSet()) { it.id } } ->
                    "${shown(text = tabId)} is not a tab of ${shown(text = id)}."
                else -> return
            }
        ctx.sink.add(ruleId = "UI-STA-008", message = text, elementId = id, variant = variant)
    }
}
