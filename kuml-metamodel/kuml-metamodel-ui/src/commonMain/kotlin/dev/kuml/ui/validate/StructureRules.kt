package dev.kuml.ui.validate

import dev.kuml.ui.RegionKind
import dev.kuml.ui.UiAction
import dev.kuml.ui.UiCard
import dev.kuml.ui.UiCollection
import dev.kuml.ui.UiForm
import dev.kuml.ui.UiIcon
import dev.kuml.ui.UiImage
import dev.kuml.ui.UiNode
import dev.kuml.ui.UiNotice
import dev.kuml.ui.UiPlaceholder
import dev.kuml.ui.UiSection
import dev.kuml.ui.UiTabs
import dev.kuml.ui.UiText
import dev.kuml.ui.dsl.childNodesOf
import dev.kuml.ui.dsl.regionRank

/** UI-STR rules (structure of the model and of a screen). */
internal object StructureRules {
    /** UI-STR-006: the language of the model. */
    fun checkModel(
        lang: String,
        sink: DiagnosticSink,
    ) {
        if (lang.isBlank()) {
            sink.add(ruleId = "UI-STR-006", message = "Model language is missing.")
        } else if (!Bcp47.isValid(tag = lang)) {
            sink.add(ruleId = "UI-STR-006", message = "Model language ${shown(text = lang)} is not a valid BCP 47 language tag.")
        }
    }

    fun check(ctx: ScreenContext) {
        title(ctx = ctx)
        duplicateScreen(ctx = ctx)
        navigations(ctx = ctx)
        scope(ctx = ctx)
        regionCounts(ctx = ctx)
        regionOrder(ctx = ctx)
    }

    /** UI-STR-001: empty title. */
    private fun title(ctx: ScreenContext) {
        if (ctx.screen.title.isBlank()) {
            ctx.sink.add(ruleId = "UI-STR-001", message = "Screen title is empty.")
        }
    }

    /** UI-STR-001 (duplicate screen id) and UI-STR-004 (duplicate title); reported from the second screen on. */
    private fun duplicateScreen(ctx: ScreenContext) {
        val id = ctx.screen.id
        val firstId = ctx.facts.firstIdPosition[id]
        if (firstId != null && firstId < ctx.position) {
            ctx.sink.add(
                ruleId = "UI-STR-001",
                message = "Screen id ${shown(text = id)} is already used by screen #${firstId + 1}.",
                elementId = id,
            )
        }
        val title = ctx.screen.title.trim()
        val firstTitle = ctx.facts.firstTitlePosition[title]
        if (title.isNotEmpty() && firstTitle != null && firstTitle < ctx.position) {
            val other =
                ctx.facts.model.screens[firstTitle]
                    .id
            ctx.sink.add(
                ruleId = "UI-STR-004",
                message = "Screen title ${shown(text = title)} is also the title of screen ${shown(text = other)}.",
            )
        }
    }

    /** UI-STR-003: several navigation regions need distinct, non-empty labels. */
    private fun navigations(ctx: ScreenContext) {
        val navigations = ctx.screen.regions.filter { it.kind == RegionKind.Navigation }
        if (navigations.size < 2) return
        val seen = HashSet<String>()
        for (region in navigations) {
            val label = region.label.orEmpty().trim()
            if (label.isEmpty()) {
                ctx.sink.add(
                    ruleId = "UI-STR-003",
                    message = "Navigation region has no label, but the screen has ${navigations.size} navigation regions.",
                    elementId = region.id,
                )
            } else if (!seen.add(label)) {
                ctx.sink.add(
                    ruleId = "UI-STR-003",
                    message = "Navigation region label ${shown(text = label)} is used by more than one navigation region.",
                    elementId = region.id,
                )
            }
        }
    }

    /** UI-STR-005: scope rules the type system cannot express (form nesting, footer, collection slots). */
    private fun scope(ctx: ScreenContext) {
        val screen = ctx.screen
        for (region in screen.regions) formScope(roots = region.children, ctx = ctx)
        for (dialog in screen.dialogs) {
            formScope(roots = dialog.children, ctx = ctx)
            formScope(roots = dialog.footer, ctx = ctx)
            for (node in dialog.footer) {
                if (node !is UiAction && node !is UiText) {
                    ctx.sink.add(
                        ruleId = "UI-STR-005",
                        message = "`${blockName(node = node)}` is not allowed in a dialog footer (only action and text).",
                        elementId = node.id,
                    )
                }
            }
        }
    }

    private fun formScope(
        roots: List<UiNode>,
        ctx: ScreenContext,
    ) {
        val stack = ArrayDeque<Pair<UiNode, Boolean>>()
        roots.asReversed().forEach { stack.addLast(it to false) }
        while (stack.isNotEmpty()) {
            val (node, inForm) = stack.removeLast()
            if (inForm && isForbiddenInForm(node = node)) {
                ctx.sink.add(
                    ruleId = "UI-STR-005",
                    message = "`${blockName(node = node)}` is not allowed inside a form (also not through a row, column or box).",
                    elementId = node.id,
                )
            }
            if (node is UiCollection) slots(node = node, ctx = ctx)
            val childInForm = inForm || node is UiForm
            childNodesOf(node = node).asReversed().forEach { stack.addLast(it to childInForm) }
        }
    }

    private fun slots(
        node: UiCollection,
        ctx: ScreenContext,
    ) {
        for (slot in listOfNotNull(node.slots.empty, node.slots.loading, node.slots.error).flatten()) {
            if (!isAllowedInSlot(node = slot)) {
                ctx.sink.add(
                    ruleId = "UI-STR-005",
                    message = "`${blockName(node = slot)}` is not allowed in a collection slot.",
                    elementId = slot.id,
                )
            }
        }
    }

    private fun isForbiddenInForm(node: UiNode): Boolean =
        node is UiForm || node is UiCollection || node is UiTabs || node is UiSection || node is UiCard

    private fun isAllowedInSlot(node: UiNode): Boolean =
        node is UiText || node is UiIcon || node is UiImage || node is UiPlaceholder || node is UiNotice || node is UiAction

    /** UI-STR-008: at most one Header, Content and Footer region, and a Content region. */
    private fun regionCounts(ctx: ScreenContext) {
        val regions = ctx.screen.regions
        for (kind in listOf(RegionKind.Header, RegionKind.Content, RegionKind.Footer)) {
            val ofKind = regions.filter { it.kind == kind }
            if (ofKind.size > 1) {
                ctx.sink.add(
                    ruleId = "UI-STR-008",
                    message = "Screen has ${ofKind.size} $kind regions; at most one is allowed.",
                    elementId = ofKind[1].id,
                )
            }
        }
        if (regions.none { it.kind == RegionKind.Content }) {
            ctx.sink.add(ruleId = "UI-STR-008", message = "Screen has no Content region.")
        }
    }

    /** UI-STR-009: canonical order Header, Navigation(s), Content, Footer; reported at the first break. */
    private fun regionOrder(ctx: ScreenContext) {
        val regions = ctx.screen.regions
        for (i in 1 until regions.size) {
            if (regionRank(kind = regions[i].kind) < regionRank(kind = regions[i - 1].kind)) {
                ctx.sink.add(
                    ruleId = "UI-STR-009",
                    message =
                        "Region ${shown(text = regions[i].id)} (${regions[i].kind}) is out of order; " +
                            "expected Header, Navigation, Content, Footer.",
                    elementId = regions[i].id,
                )
                return
            }
        }
    }
}

/** Author-facing name of the building block of [node], for messages. */
internal fun blockName(node: UiNode): String =
    when (node) {
        is UiSection -> "section"
        is UiCard -> "card"
        is UiForm -> "form"
        is UiCollection -> "collection"
        is UiTabs -> "tabs"
        else ->
            node::class
                .simpleName
                .orEmpty()
                .removePrefix("Ui")
                .replaceFirstChar { it.lowercase() }
    }
