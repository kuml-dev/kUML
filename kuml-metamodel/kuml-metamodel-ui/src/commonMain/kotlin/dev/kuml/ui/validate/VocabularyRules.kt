package dev.kuml.ui.validate

import dev.kuml.ui.FieldKind
import dev.kuml.ui.SectionLayout
import dev.kuml.ui.UiAction
import dev.kuml.ui.UiChip
import dev.kuml.ui.UiCollection
import dev.kuml.ui.UiField
import dev.kuml.ui.UiIcon
import dev.kuml.ui.UiNode
import dev.kuml.ui.UiSection
import dev.kuml.ui.UiSize
import dev.kuml.ui.UiTabs

/**
 * UI-VOC rules that look at one element in isolation (the scope-dependent ones live in
 * [ScopeVocabularyRules]). One pass over the elements of the screen; no rule here recurses.
 */
internal object VocabularyRules {
    fun check(ctx: ScreenContext) {
        for (region in ctx.screen.regions) {
            fixedSizes(ctx = ctx, id = region.id, width = region.width, height = region.height)
        }
        for (element in ctx.index.elements) {
            val node = element.node ?: continue
            fixedSizes(ctx = ctx, id = node.id, width = node.width, height = node.height)
            nodeRules(ctx = ctx, node = node)
        }
    }

    private fun nodeRules(
        ctx: ScreenContext,
        node: UiNode,
    ) {
        when (node) {
            is UiCollection -> collection(ctx = ctx, node = node)
            is UiTabs -> tabs(ctx = ctx, node = node)
            is UiSection -> section(ctx = ctx, node = node)
            is UiAction -> action(ctx = ctx, node = node)
            is UiField -> field(ctx = ctx, node = node)
            is UiIcon -> icon(ctx = ctx, owner = node.id, what = "icon name", name = node.name)
            is UiChip -> node.icon?.let { icon(ctx = ctx, owner = node.id, what = "chip icon", name = it) }
            else -> Unit
        }
    }

    private fun collection(
        ctx: ScreenContext,
        node: UiCollection,
    ) {
        if (node.cols.isEmpty()) {
            ctx.sink.add(ruleId = "UI-VOC-001", message = "Collection ${shown(text = node.id)} has no columns.", elementId = node.id)
        } else {
            for (row in node.rows) {
                if (row.cells.size != node.cols.size) {
                    ctx.sink.add(
                        ruleId = "UI-VOC-003",
                        message = "Row ${shown(
                            text = row.id,
                        )} has ${row.cells.size} cells but the collection has ${node.cols.size} columns.",
                        elementId = row.id,
                    )
                }
            }
        }
        node.rowTarget?.let { target(ctx = ctx, owner = node.id, what = "row target", target = it) }
        for (col in node.cols) {
            fixedSizes(ctx = ctx, id = col.id, width = col.width, height = null)
        }
    }

    private fun tabs(
        ctx: ScreenContext,
        node: UiTabs,
    ) {
        val selected = node.tabs.count { it.selected }
        if (node.tabs.isEmpty()) {
            ctx.sink.add(ruleId = "UI-VOC-004", message = "Tabs ${shown(text = node.id)} has no tab.", elementId = node.id)
        } else if (selected != 1) {
            ctx.sink.add(
                ruleId = "UI-VOC-004",
                message = "Tabs ${shown(text = node.id)} has $selected selected tabs; exactly one must be selected.",
                elementId = node.id,
            )
        }
        for (tab in node.tabs) {
            tab.icon?.let { icon(ctx = ctx, owner = tab.id, what = "tab icon", name = it) }
        }
    }

    private fun section(
        ctx: ScreenContext,
        node: UiSection,
    ) {
        val layout = node.layout
        if (layout is SectionLayout.Grid && layout.columns < 1) {
            ctx.sink.add(
                ruleId = "UI-VOC-006",
                message = "Section ${shown(text = node.id)} has a grid with ${layout.columns} columns; at least 1 is needed.",
                elementId = node.id,
            )
        }
    }

    private fun action(
        ctx: ScreenContext,
        node: UiAction,
    ) {
        node.target?.let { target(ctx = ctx, owner = node.id, what = "action target", target = it) }
        node.icon?.let { icon(ctx = ctx, owner = node.id, what = "action icon", name = it) }
    }

    /** UI-VOC-005 (known element that is no screen) and UI-VOC-008 (own screen). Unknown targets are UI-ID-003. */
    private fun target(
        ctx: ScreenContext,
        owner: String,
        what: String,
        target: String,
    ) {
        val facts = ctx.facts
        if (target in facts.screenIds) {
            if (target == ctx.screen.id) {
                ctx.sink.add(
                    ruleId = "UI-VOC-008",
                    message = "The $what of ${shown(text = owner)} points to its own screen.",
                    elementId = owner,
                )
            }
        } else if (target in facts.allElementIds) {
            ctx.sink.add(
                ruleId = "UI-VOC-005",
                message = "The $what ${shown(text = target)} of ${shown(text = owner)} is an element, not a screen.",
                elementId = owner,
            )
        }
    }

    private fun field(
        ctx: ScreenContext,
        node: UiField,
    ) {
        when (val kind = node.kind) {
            is FieldKind.Choice -> choice(ctx = ctx, node = node, kind = kind)
            is FieldKind.Toggle ->
                if (node.value != null) fieldFinding(ctx = ctx, node = node, text = "a toggle carries its value in on, not in value")
            else -> Unit
        }
    }

    private fun choice(
        ctx: ScreenContext,
        node: UiField,
        kind: FieldKind.Choice,
    ) {
        if (node.value != null) fieldFinding(ctx = ctx, node = node, text = "a choice carries its value in selected, not in value")
        if (kind.options.isEmpty()) fieldFinding(ctx = ctx, node = node, text = "the choice has no options")
        val seen = HashSet<String>()
        val duplicates = kind.options.filterNot { seen.add(it) }
        if (duplicates.isNotEmpty()) {
            fieldFinding(
                ctx = ctx,
                node = node,
                text = "${duplicates.size} duplicate options, first ${shown(text = duplicates.first())}",
            )
        }
        val unknown = kind.selected.filter { it !in seen }
        if (unknown.isNotEmpty()) {
            fieldFinding(
                ctx = ctx,
                node = node,
                text = "${unknown.size} selected values are no option, first ${shown(text = unknown.first())}",
            )
        }
    }

    private fun fieldFinding(
        ctx: ScreenContext,
        node: UiField,
        text: String,
    ) {
        ctx.sink.add(ruleId = "UI-VOC-010", message = "Field ${shown(text = node.id)}: $text.", elementId = node.id)
    }

    /**
     * UI-VOC-009 as a form check: the model has no icon registry (the vocabulary is open), so only a name
     * that cannot be a name is reported. Names with a leading "/" are the synthetic ones of the renderer.
     */
    private fun icon(
        ctx: ScreenContext,
        owner: String,
        what: String,
        name: String,
    ) {
        if (isIconName(name = name)) return
        ctx.sink.add(
            ruleId = "UI-VOC-009",
            message = "The $what ${shown(
                text = name,
            )} of ${shown(text = owner)} is not a valid icon name (lowercase letters, digits, '.', '_', '-').",
            elementId = owner,
        )
    }

    private fun isIconName(name: String): Boolean {
        val start = if (name.startsWith(prefix = "/")) 1 else 0
        if (start >= name.length) return false
        for (position in start until name.length) {
            val c = name[position]
            val lead = c in 'a'..'z' || c in '0'..'9'
            if (!lead && (position == start || (c != '_' && c != '-' && c != '.'))) return false
        }
        return true
    }

    /** UI-VOC-014: a fixed size in dp instead of a token; one finding per element and axis. */
    private fun fixedSizes(
        ctx: ScreenContext,
        id: String,
        width: UiSize,
        height: UiSize?,
    ) {
        if (width is UiSize.FixedDp) fixedFinding(ctx = ctx, id = id, axis = "width", dp = width.dp)
        if (height is UiSize.FixedDp) fixedFinding(ctx = ctx, id = id, axis = "height", dp = height.dp)
    }

    private fun fixedFinding(
        ctx: ScreenContext,
        id: String,
        axis: String,
        dp: Int,
    ) {
        ctx.sink.add(
            ruleId = "UI-VOC-014",
            message = "The $axis of ${shown(text = id)} is fixed at $dp dp; a dimension token follows the theme.",
            elementId = id,
        )
    }
}
