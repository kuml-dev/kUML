package dev.kuml.ui.validate

import dev.kuml.ui.UiBlock
import dev.kuml.ui.UiCollection
import dev.kuml.ui.UiState
import dev.kuml.ui.UiStateKind
import dev.kuml.ui.UiStateMatrix
import dev.kuml.ui.kind

/** UI-STA rules of the base model (variants are checked in [VariantStateRules]). */
internal object StateRules {
    fun check(ctx: ScreenContext) {
        checkState(ctx = ctx, block = UiBlock.Screen, state = ctx.screen.state, elementId = null, variant = null)
        for (element in ctx.index.elements) {
            val state = element.state ?: continue
            val block = element.block() ?: continue
            checkState(ctx = ctx, block = block, state = state, elementId = element.id, variant = null)
            if (state == UiState.Focused && UiStateKind.Focused in UiStateMatrix.allowed(block = block)) {
                ctx.sink.add(
                    ruleId = "UI-STA-006",
                    message = "${shown(text = element.id)} is focused in the base model; focus is transient, show it in a variant.",
                    elementId = element.id,
                )
            }
            val node = element.node
            if (node is UiCollection) missingSlot(ctx = ctx, node = node, state = state, variant = null)
        }
    }

    /** UI-STA-001 and UI-STA-003 for one state on one block. */
    fun checkState(
        ctx: ScreenContext,
        block: UiBlock,
        state: UiState,
        elementId: String?,
        variant: String?,
    ) {
        val name = if (elementId == null) "the screen" else "$block ${shown(text = elementId)}"
        if (!UiStateMatrix.isAllowed(block = block, state = state)) {
            ctx.sink.add(
                ruleId = "UI-STA-001",
                message = "State ${state.kind()} is not allowed on $name (${UiStateMatrix.explain(block = block, state = state)}).",
                elementId = elementId,
                variant = variant,
            )
        }
        if (state is UiState.Error && state.message.isBlank()) {
            ctx.sink.add(
                ruleId = "UI-STA-003",
                message = "The error state of $name has an empty message.",
                elementId = elementId,
                variant = variant,
            )
        }
    }

    /** UI-STA-005: a collection in Empty, Loading or Error without the slot that shows that situation. */
    fun missingSlot(
        ctx: ScreenContext,
        node: UiCollection,
        state: UiState,
        variant: String?,
    ) {
        val present =
            when (state.kind()) {
                UiStateKind.Empty -> node.slots.empty != null
                UiStateKind.Loading -> node.slots.loading != null
                UiStateKind.Error -> node.slots.error != null
                else -> return
            }
        if (present) return
        ctx.sink.add(
            ruleId = "UI-STA-005",
            message = "Collection ${shown(text = node.id)} is in state ${state.kind()} without a ${state.kind().name.lowercase()} slot.",
            elementId = node.id,
            variant = variant,
        )
    }
}
