package dev.kuml.ui.validate

import dev.kuml.ui.FocusReturn
import dev.kuml.ui.UiAction
import dev.kuml.ui.UiCollection

private const val MIN_COLLISION_SUFFIX = 2

/** UI-ID rules (identity and references of one screen). */
internal object IdentityRules {
    fun check(ctx: ScreenContext) {
        duplicates(ctx = ctx)
        suffixes(ctx = ctx)
        characters(ctx = ctx)
        screenTargets(ctx = ctx)
        elementReferences(ctx = ctx)
    }

    /** UI-ID-001: an id that occurs more than once in the screen, or an element id equal to the screen id. */
    private fun duplicates(ctx: ScreenContext) {
        val screenId = ctx.screen.id
        for ((id, count) in ctx.index.idCounts) {
            val equalsScreen = id == screenId
            if (count > 1) {
                val extra = if (equalsScreen) " and equals the screen id" else ""
                ctx.sink.add(
                    ruleId = "UI-ID-001",
                    message = "Id ${shown(text = id)} is used $count times in this screen$extra.",
                    elementId = id,
                )
            } else if (equalsScreen) {
                ctx.sink.add(ruleId = "UI-ID-001", message = "Element id ${shown(text = id)} equals the screen id.", elementId = id)
            }
        }
    }

    /** UI-ID-002: `parent.slug-2` next to `parent.slug` (a derived id that was numbered because of a collision). */
    private fun suffixes(ctx: ScreenContext) {
        val ids = ctx.index.byId.keys
        for (id in ids) {
            val base = collisionBase(id = id) ?: continue
            if (base in ids) {
                ctx.sink.add(
                    ruleId = "UI-ID-002",
                    message = "Id ${shown(
                        text = id,
                    )} was numbered because of a name collision with ${shown(text = base)}; give one of them an explicit id.",
                    elementId = id,
                )
            }
        }
    }

    private fun collisionBase(id: String): String? {
        val dot = id.lastIndexOf('.')
        if (dot < 0) return null
        val dash = id.lastIndexOf('-')
        if (dash <= dot + 1) return null
        val suffix = id.substring(dash + 1)
        val numeric = suffix.isNotEmpty() && suffix.all { it in '0'..'9' } && suffix[0] != '0'
        return if (numeric && (suffix.length > 1 || suffix[0].digitToInt() >= MIN_COLLISION_SUFFIX)) id.substring(0, dash) else null
    }

    /** UI-ID-005: every dot-separated segment must match `[a-z0-9][a-z0-9_-]*`. */
    private fun characters(ctx: ScreenContext) {
        val ids = LinkedHashSet<String>()
        ids += ctx.screen.id
        ids += ctx.index.byId.keys
        for (id in ids) {
            if (!isValidId(id = id)) {
                ctx.sink.add(
                    ruleId = "UI-ID-005",
                    message = "Id ${shown(
                        text = id,
                    )} is invalid; use lowercase letters, digits, '_' and '-', starting with a letter or digit.",
                    elementId = id,
                )
            }
        }
    }

    private fun isLead(c: Char): Boolean = c in 'a'..'z' || c in '0'..'9'

    private fun isValidId(id: String): Boolean {
        var atStart = true
        for (c in id) {
            if (c == '.') {
                if (atStart) return false
                atStart = true
            } else if (atStart) {
                if (!isLead(c = c)) return false
                atStart = false
            } else if (!isLead(c = c) && c != '_' && c != '-') {
                return false
            }
        }
        return !atStart
    }

    /** UI-ID-003 for `target` and `rowTarget`: neither a screen nor an element of any screen. */
    private fun screenTargets(ctx: ScreenContext) {
        for (element in ctx.index.elements) {
            when (val node = element.node) {
                is UiAction -> node.target?.let { screenTarget(ctx = ctx, owner = node.id, what = "action target", target = it) }
                is UiCollection -> node.rowTarget?.let { screenTarget(ctx = ctx, owner = node.id, what = "row target", target = it) }
                else -> Unit
            }
        }
    }

    private fun screenTarget(
        ctx: ScreenContext,
        owner: String,
        what: String,
        target: String,
    ) {
        if (target in ctx.facts.screenIds || target in ctx.facts.allElementIds) return
        ctx.sink.add(
            ruleId = "UI-ID-003",
            message = "Unknown screen in $what ${shown(text = target)}${ctx.targetSuggester.hint(raw = target)}",
            elementId = owner,
        )
    }

    /** UI-ID-003 and UI-ID-004 for `returnFocusTo`, `initialFocus` and patch references. */
    private fun elementReferences(ctx: ScreenContext) {
        for (dialog in ctx.screen.dialogs) {
            val focus = dialog.returnFocusTo
            if (focus is FocusReturn.Element) {
                elementReference(ctx = ctx, owner = dialog.id, what = "returnFocusTo", target = focus.id, variant = null)
            }
            dialog.initialFocus?.let { elementReference(ctx = ctx, owner = dialog.id, what = "initialFocus", target = it, variant = null) }
        }
        for (variant in ctx.screen.variants) {
            for (patch in variant.patches) {
                elementReference(ctx = ctx, owner = patch.targetId, what = "patch target", target = patch.targetId, variant = variant.name)
                patch.selectedTabId?.let {
                    elementReference(ctx = ctx, owner = patch.targetId, what = "selected tab", target = it, variant = variant.name)
                }
            }
        }
    }

    private fun elementReference(
        ctx: ScreenContext,
        owner: String,
        what: String,
        target: String,
        variant: String?,
    ) {
        if (target !in ctx.index.byId) {
            ctx.sink.add(
                ruleId = "UI-ID-003",
                message = "Unknown element in $what ${shown(text = target)}${ctx.elementSuggester.hint(raw = target)}",
                elementId = owner,
                variant = variant,
            )
        } else if ('.' in target) {
            ctx.sink.add(
                ruleId = "UI-ID-004",
                message = "The $what ${shown(
                    text = target,
                )} refers to a derived id; give the element an explicit id so the reference stays stable.",
                elementId = owner,
                variant = variant,
            )
        }
    }
}
