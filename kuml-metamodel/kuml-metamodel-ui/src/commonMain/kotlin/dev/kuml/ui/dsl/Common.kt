package dev.kuml.ui.dsl

import dev.kuml.ui.UiBlock
import dev.kuml.ui.UiSize
import dev.kuml.ui.UiState
import dev.kuml.ui.UiStateMatrix
import dev.kuml.ui.kind

/** Resolved common parameters of a node. */
internal class ResolvedCommon(
    val id: String,
    val width: UiSize,
    val height: UiSize,
    val state: UiState,
)

private fun isLeadChar(c: Char): Boolean = c in 'a'..'z' || c in '0'..'9'

/** Character rule of an explicit id: `[a-z0-9][a-z0-9_-]*` (ADR-0019 2.6). */
internal fun isValidExplicitId(id: String): Boolean =
    id.isNotEmpty() && isLeadChar(id[0]) && id.all { isLeadChar(it) || it == '_' || it == '-' }

/** Throws UI-ID-005 if an explicit [id] violates the character rule. */
internal fun requireValidId(id: String?) {
    if (id != null && !isValidExplicitId(id)) {
        throw UiBuildException(
            ruleId = "UI-ID-005",
            message = "Explicit id ${quoted(id)} is invalid; use lowercase letters, digits, '_' and '-', starting with a letter or digit.",
        )
    }
}

/** Throws UI-STA-001 if [state] is not allowed on [block] by the state matrix. */
internal fun requireAllowedState(
    block: UiBlock,
    state: UiState,
) {
    if (!UiStateMatrix.isAllowed(block = block, state = state)) {
        throw UiBuildException(
            ruleId = "UI-STA-001",
            message = "State ${state.kind()} is not allowed on $block (${UiStateMatrix.explain(block = block, state = state)}).",
        )
    }
}

/** The common parameters as the author gave them (`null`: not given). */
internal class CommonArgs(
    val id: String? = null,
    val width: UiSize? = null,
    val height: UiSize? = null,
    val state: UiState? = null,
    val a11y: A11yOverride? = null,
)

/**
 * Resolves the common parameters of one node: id rule, build key (always the node id; an explicit id goes to a side table), defaults, state matrix,
 * and records the author a11y override. The key is taken on entry, so numbering is parent-first and
 * independent of explicit ids.
 */
internal fun BuildContext.resolveCommon(
    block: UiBlock,
    kind: String,
    args: CommonArgs,
): ResolvedCommon {
    requireValidId(id = args.id)
    val key = nextKey(kind = kind)
    if (args.id != null) explicitIds[key] = args.id
    val finalState = args.state ?: defaults.state
    requireAllowedState(block = block, state = finalState)
    if (args.a11y != null) {
        overrides[key] = args.a11y
    }
    return ResolvedCommon(
        id = key,
        width = args.width ?: defaults.width,
        height = args.height ?: defaults.height,
        state = finalState,
    )
}

/** Id of a part without node common parameters (column, entry): rule check plus provisional key. */
internal fun BuildContext.resolveId(
    id: String?,
    kind: String,
): String {
    requireValidId(id = id)
    val key = nextKey(kind = kind)
    if (id != null) explicitIds[key] = id
    return key
}
