package dev.kuml.ui.dsl

import dev.kuml.ui.CollectionSlots
import dev.kuml.ui.FocusReturn
import dev.kuml.ui.UiAction
import dev.kuml.ui.UiBox
import dev.kuml.ui.UiCard
import dev.kuml.ui.UiChip
import dev.kuml.ui.UiCollection
import dev.kuml.ui.UiColumn
import dev.kuml.ui.UiDetail
import dev.kuml.ui.UiDialog
import dev.kuml.ui.UiDivider
import dev.kuml.ui.UiField
import dev.kuml.ui.UiForm
import dev.kuml.ui.UiIcon
import dev.kuml.ui.UiImage
import dev.kuml.ui.UiModel
import dev.kuml.ui.UiNode
import dev.kuml.ui.UiNotice
import dev.kuml.ui.UiPlaceholder
import dev.kuml.ui.UiRegion
import dev.kuml.ui.UiRow
import dev.kuml.ui.UiScreen
import dev.kuml.ui.UiSection
import dev.kuml.ui.UiSpacer
import dev.kuml.ui.UiStat
import dev.kuml.ui.UiTabs
import dev.kuml.ui.UiText

/** Result of the resolver: the final model and the warnings (internal channel until the diagnostics wave). */
internal class UiResolution(
    val model: UiModel,
    val warnings: List<ResolverWarning>,
)

/**
 * Resolves a [UiDraft] (wave 1a-3): derives the final ids (pass 1), then rebuilds the model with
 * final ids, resolved references and the standard accessibility (pass 2).
 *
 * @throws UiBuildException UI-ID-003 for an unknown reference, UI-VOC-005 for a screen reference
 *   that points at an element, UI-STA-* and UI-DLG-007 for a variant that cannot be applied
 */
internal fun resolveDraft(draft: UiDraft): UiResolution {
    val table = IdDeriver(draft = draft).run()
    val rebuilder = Rebuilder(draft = draft, table = table)
    val model = rebuilder.run()
    return UiResolution(model = model, warnings = table.warnings + rebuilder.warnings)
}

private class Rebuilder(
    private val draft: UiDraft,
    private val table: IdTable,
) {
    private val finalIds = table.finalIds
    private val screenKeySet = draft.model.screens.mapTo(mutableSetOf()) { it.id }
    private val allElementKeys =
        table.screenKeys.values
            .flatten()
            .toSet()
    private val allElementIds = allElementKeys.mapNotNullTo(mutableSetOf()) { finalIds[it] }
    private val screensByFinalId = draft.model.screens.groupBy { finalIds.getValue(it.id) }
    private var currentKeys: Set<String> = emptySet()
    private var currentByFinal: Map<String, List<String>> = emptyMap()
    private var currentCandidates: List<String> = emptyList()
    val warnings = mutableListOf<ResolverWarning>()

    fun run(): UiModel = draft.model.copy(screens = draft.model.screens.map { screen(screen = it) })

    private fun fid(key: String): String = finalIds.getValue(key)

    private fun a11y(
        node: UiNode,
        ctx: A11yCtx,
    ) = draft.a11yOverrides[node.id].let { mergeA11y(standard = standardA11y(node = node, ctx = ctx, override = it), override = it) }

    private fun screen(screen: UiScreen): UiScreen {
        val keys = table.screenKeys.getValue(screen.id)
        currentKeys = keys.toSet()
        currentByFinal = keys.groupBy { fid(it) }
        currentCandidates = keys.map { fid(it) }
        val override = draft.a11yOverrides[screen.id]
        val rebuilt =
            screen.copy(
                id = fid(screen.id),
                a11y = mergeA11y(standard = screenA11y(screen = screen), override = override),
                regions = screen.regions.map { region(region = it) },
                dialogs = screen.dialogs.map { dialog(dialog = it) },
                variants = emptyList(),
            )
        if (screen.variants.isEmpty()) return rebuilt
        val resolver = VariantResolver(screen = rebuilt, refs = variantRefs())
        return rebuilt.copy(variants = screen.variants.map { resolver.resolve(variant = it) })
    }

    /** Reference resolution of the current screen for patch targets and tabs (UI-ID-003, UI-ID-004). */
    private fun variantRefs() =
        VariantRefs { raw, where ->
            val id = elementRef(raw = raw, where = where)
            if (raw !in currentKeys) {
                val key = currentByFinal.getValue(id).single()
                if (draft.explicitIds[key] == null) {
                    warnings +=
                        ResolverWarning(
                            ruleId = "UI-ID-004",
                            screenId = null,
                            elementId = id,
                            message =
                                "Reference ${quoted(raw)} ($where) uses a derived id, which changes when titles " +
                                    "change; keep the handle or set an explicit id.",
                        )
                }
            }
            id
        }

    private fun region(region: UiRegion): UiRegion {
        val ctx = A11yCtx()
        return region.copy(
            id = fid(region.id),
            a11y = mergeA11y(standard = regionA11y(region = region), override = draft.a11yOverrides[region.id]),
            children = region.children.map { node(node = it, ctx = ctx) },
        )
    }

    private fun dialog(dialog: UiDialog): UiDialog {
        val ctx = A11yCtx(inDialog = true)
        val dialogId = fid(dialog.id)
        val returnFocus =
            when (val target = dialog.returnFocusTo) {
                is FocusReturn.Element ->
                    FocusReturn.Element(id = elementRef(raw = target.id, where = "returnFocusTo of dialog $dialogId"))
                FocusReturn.ScreenStart -> target
            }
        val initial = dialog.initialFocus?.let { elementRef(raw = it, where = "initialFocus of dialog $dialogId") }
        return dialog.copy(
            id = dialogId,
            returnFocusTo = returnFocus,
            initialFocus = initial,
            a11y = mergeA11y(standard = dialogA11y(dialog = dialog), override = draft.a11yOverrides[dialog.id]),
            children = dialog.children.map { node(node = it, ctx = ctx) },
            footer = dialog.footer.map { node(node = it, ctx = ctx) },
        )
    }

    private fun nodes(
        list: List<UiNode>,
        ctx: A11yCtx,
    ): List<UiNode> = list.map { node(node = it, ctx = ctx) }

    @Suppress("CyclomaticComplexMethod")
    private fun node(
        node: UiNode,
        ctx: A11yCtx,
    ): UiNode {
        val id = fid(node.id)
        val a = a11y(node = node, ctx = ctx)
        return when (node) {
            is UiSection ->
                node.copy(
                    id = id,
                    a11y = a,
                    children = nodes(list = node.children, ctx = childA11yCtx(node = node, ctx = ctx)),
                )
            is UiCard ->
                node.copy(
                    id = id,
                    a11y = a,
                    children = nodes(list = node.children, ctx = childA11yCtx(node = node, ctx = ctx)),
                )
            is UiForm ->
                node.copy(
                    id = id,
                    a11y = a,
                    children = nodes(list = node.children, ctx = childA11yCtx(node = node, ctx = ctx)),
                )
            is UiColumn -> node.copy(id = id, a11y = a, children = nodes(list = node.children, ctx = ctx))
            is UiRow -> node.copy(id = id, a11y = a, children = nodes(list = node.children, ctx = ctx))
            is UiBox -> node.copy(id = id, a11y = a, children = nodes(list = node.children, ctx = ctx))
            is UiDivider -> node.copy(id = id, a11y = a)
            is UiText -> node.copy(id = id, a11y = a)
            is UiIcon -> node.copy(id = id, a11y = a)
            is UiImage -> node.copy(id = id, a11y = a)
            is UiPlaceholder -> node.copy(id = id, a11y = a)
            is UiStat -> node.copy(id = id, a11y = a)
            is UiNotice -> node.copy(id = id, a11y = a)
            is UiField -> node.copy(id = id, a11y = a)
            is UiChip -> node.copy(id = id, a11y = a)
            is UiSpacer -> node.copy(id = id, a11y = a)
            is UiDetail -> node.copy(id = id, a11y = a, entries = node.entries.map { it.copy(id = fid(it.id)) })
            is UiAction ->
                node.copy(
                    id = id,
                    a11y = a,
                    target = node.target?.let { screenRef(raw = it, where = "target of action $id") },
                )
            is UiCollection ->
                node.copy(
                    id = id,
                    a11y = a,
                    rowTarget = node.rowTarget?.let { screenRef(raw = it, where = "rowTarget of collection $id") },
                    cols = node.cols.map { it.copy(id = fid(it.id)) },
                    rows = node.rows.map { it.copy(id = fid(it.id)) },
                    slots =
                        CollectionSlots(
                            empty = node.slots.empty?.let { nodes(list = it, ctx = ctx) },
                            loading = node.slots.loading?.let { nodes(list = it, ctx = ctx) },
                            error = node.slots.error?.let { nodes(list = it, ctx = ctx) },
                        ),
                )
            is UiTabs ->
                node.copy(
                    id = id,
                    a11y = a,
                    tabs = node.tabs.map { tab -> tab.copy(id = fid(tab.id), children = nodes(list = tab.children, ctx = ctx)) },
                )
        }
    }

    private fun elementRef(
        raw: String,
        where: String,
    ): String {
        if (raw in currentKeys) return fid(raw)
        val keys = currentByFinal[raw]
        if (keys != null) {
            if (keys.size == 1) return raw
            throw UiBuildException(
                ruleId = null,
                message = "Ambiguous reference ${quoted(raw)} ($where): the explicit id is used more than once on this screen.",
            )
        }
        throw unknown(raw = raw, where = where, candidates = currentCandidates)
    }

    private fun screenRef(
        raw: String,
        where: String,
    ): String {
        if (raw in screenKeySet) return fid(raw)
        val hits = screensByFinalId[raw]
        if (hits != null) {
            if (hits.size == 1) return raw
            throw UiBuildException(
                ruleId = null,
                message = "Ambiguous screen reference ${quoted(raw)} ($where): the explicit id is used by several screens.",
            )
        }
        if (raw in allElementIds || raw in allElementKeys) {
            throw UiBuildException(
                ruleId = "UI-VOC-005",
                message = "Target ${quoted(raw)} ($where) is an element, not a screen.",
            )
        }
        throw unknown(raw = raw, where = where, candidates = draft.model.screens.map { fid(it.id) })
    }

    private fun unknown(
        raw: String,
        where: String,
        candidates: List<String>,
    ): UiBuildException {
        val suggestion = IdSuggestion.closest(raw = raw, candidates = candidates)
        val hint = if (suggestion == null) "" else "; did you mean `$suggestion`?"
        return UiBuildException(ruleId = "UI-ID-003", message = "Unknown reference ${quoted(raw)} ($where)$hint")
    }
}
