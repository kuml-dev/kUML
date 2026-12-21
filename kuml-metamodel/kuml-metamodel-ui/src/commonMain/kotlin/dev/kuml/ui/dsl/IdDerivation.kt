package dev.kuml.ui.dsl

import dev.kuml.ui.RegionKind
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

/** A non-fatal finding of the resolver (internal channel; the diagnostics type follows in a later wave). */
internal data class ResolverWarning(
    val ruleId: String,
    val screenId: String?,
    val elementId: String,
    val message: String,
)

/** Result of pass 1: the final id of every build key, the keys of each screen and the warnings. */
internal class IdTable(
    val finalIds: Map<String, String>,
    /** Build keys of the elements of each screen (screen key to keys); the screen key itself is not included. */
    val screenKeys: Map<String, List<String>>,
    val warnings: List<ResolverWarning>,
)

private val RESERVED_SEGMENTS = setOf("content", "header", "footer", "navigation")

/** Block kind name used as the id fallback segment; exhaustive, so a new node class breaks compilation. */
internal fun kindOf(node: UiNode): String =
    when (node) {
        is UiSection -> "section"
        is UiDivider -> "divider"
        is UiCard -> "card"
        is UiText -> "text"
        is UiIcon -> "icon"
        is UiImage -> "image"
        is UiPlaceholder -> "placeholder"
        is UiStat -> "stat"
        is UiNotice -> "notice"
        is UiDetail -> "detail"
        is UiForm -> "form"
        is UiField -> "field"
        is UiAction -> "action"
        is UiCollection -> "collection"
        is UiTabs -> "tabs"
        is UiChip -> "chip"
        is UiColumn -> "column"
        is UiRow -> "row"
        is UiBox -> "box"
        is UiSpacer -> "spacer"
    }

/** Label the id segment is derived from (null: kind fallback). */
internal fun idLabelOf(node: UiNode): String? =
    when (node) {
        is UiSection -> node.title
        is UiCard -> node.title
        is UiForm -> node.title
        is UiDetail -> node.title
        is UiCollection -> node.title
        is UiField -> node.label
        is UiAction -> node.label
        is UiChip -> node.label
        is UiStat -> node.label
        is UiPlaceholder -> node.label
        is UiTabs -> node.label
        is UiIcon -> node.label
        is UiImage -> node.alt
        is UiNotice -> node.title
        is UiText, is UiDivider, is UiSpacer, is UiColumn, is UiRow, is UiBox -> null
    }

/** Direct child nodes of a container, tab content and collection slots included. */
internal fun childNodesOf(node: UiNode): List<UiNode> =
    when (node) {
        is UiSection -> node.children
        is UiCard -> node.children
        is UiForm -> node.children
        is UiColumn -> node.children
        is UiRow -> node.children
        is UiBox -> node.children
        is UiTabs -> node.tabs.flatMap { it.children }
        is UiCollection -> listOfNotNull(node.slots.empty, node.slots.loading, node.slots.error).flatten()
        is UiDivider, is UiText, is UiIcon, is UiImage, is UiPlaceholder, is UiStat, is UiNotice,
        is UiDetail, is UiField, is UiAction, is UiChip, is UiSpacer,
        -> emptyList()
    }

private fun collectKeys(
    node: UiNode,
    out: MutableList<String>,
) {
    out += node.id
    when (node) {
        is UiDetail -> node.entries.forEach { out += it.id }
        is UiTabs ->
            node.tabs.forEach { tab ->
                out += tab.id
                tab.children.forEach { collectKeys(node = it, out = out) }
            }
        is UiCollection -> {
            node.cols.forEach { out += it.id }
            node.rows.forEach { out += it.id }
            childNodesOf(node = node).forEach { collectKeys(node = it, out = out) }
        }
        else -> childNodesOf(node = node).forEach { collectKeys(node = it, out = out) }
    }
}

/** All build keys of the elements of [screen] (not the screen key itself), in declaration order. */
internal fun collectScreenKeys(screen: UiScreen): List<String> {
    val out = mutableListOf<String>()
    for (region in screen.regions) {
        out += region.id
        region.children.forEach { collectKeys(node = it, out = out) }
    }
    for (dialog in screen.dialogs) {
        out += dialog.id
        dialog.children.forEach { collectKeys(node = it, out = out) }
        dialog.footer.forEach { collectKeys(node = it, out = out) }
    }
    return out
}

/** Pass 1 of the resolver: derives the final id of every build key (ADR-0019 2.6). */
internal class IdDeriver(
    private val draft: UiDraft,
) {
    private val finalIds = mutableMapOf<String, String>()
    private val warnings = mutableListOf<ResolverWarning>()
    private val takenScreens = mutableSetOf<String>()
    private var taken = mutableSetOf<String>()
    private var screenId = ""

    fun run(): IdTable {
        val screens = draft.model.screens
        for (s in screens) draft.explicitIds[s.id]?.let { takenScreens += it }
        val screenKeys = mutableMapOf<String, List<String>>()
        for (s in screens) {
            val keys = collectScreenKeys(screen = s)
            screenKeys[s.id] = keys
            deriveScreen(screen = s, keys = keys)
        }
        return IdTable(finalIds = finalIds, screenKeys = screenKeys, warnings = warnings)
    }

    private fun uniquify(
        base: String,
        pool: Set<String>,
    ): String {
        if (base !in pool) return base
        var n = 2
        while ("$base-$n" in pool) n++
        return "$base-$n"
    }

    private fun deriveScreen(
        screen: UiScreen,
        keys: List<String>,
    ) {
        val explicit = draft.explicitIds[screen.id]
        val slug = Slug.of(text = screen.title)
        val id =
            explicit ?: run {
                val base = slug.ifEmpty { "screen" }
                val unique = uniquify(base = base, pool = takenScreens)
                if (unique != base && slug.isNotEmpty()) {
                    warnings +=
                        ResolverWarning(
                            ruleId = "UI-ID-002",
                            screenId = unique,
                            elementId = unique,
                            message = "Two screens derive the id ${quoted(
                                base,
                            )}; the later one became ${quoted(unique)}. Set an explicit id.",
                        )
                }
                takenScreens += unique
                unique
            }
        finalIds[screen.id] = id
        screenId = id
        for (k in keys) {
            if (k != screen.id && draft.explicitIds[k] == id) {
                throw UiBuildException(
                    ruleId = "UI-ID-005",
                    message = "An element id must not equal the id of its screen: ${quoted(id)}.",
                )
            }
        }
        taken = keys.mapNotNullTo(mutableSetOf()) { draft.explicitIds[it] }
        deriveRegions(screen = screen)
        for (dialog in screen.dialogs) deriveDialog(dialog = dialog)
    }

    private fun deriveRegions(screen: UiScreen) {
        val regionIds = mutableListOf<Pair<UiRegion, String>>()
        for (region in screen.regions) {
            val explicit = draft.explicitIds[region.id]
            val id =
                explicit ?: run {
                    val seg =
                        when (region.kind) {
                            RegionKind.Content -> "content"
                            RegionKind.Header -> "header"
                            RegionKind.Footer -> "footer"
                            RegionKind.Navigation -> "navigation"
                        }
                    val unique = uniquify(base = "$screenId.$seg", pool = taken)
                    taken += unique
                    unique
                }
            finalIds[region.id] = id
            regionIds += region to id
        }
        for ((region, id) in regionIds) {
            val path = if (region.kind == RegionKind.Content) screenId else id
            region.children.forEach { deriveNode(node = it, parent = path, guard = region.kind == RegionKind.Content) }
        }
    }

    private fun deriveDialog(dialog: UiDialog) {
        val id = assign(key = dialog.id, parent = screenId, label = dialog.title, kind = "dialog", guard = true)
        dialog.children.forEach { deriveNode(node = it, parent = id, guard = true) }
        dialog.footer.forEach { deriveNode(node = it, parent = "$id.footer", guard = false) }
    }

    /** Assigns the id of [key]: the explicit id unchanged, else `<parent>.<segment>` made unique. */
    private fun assign(
        key: String,
        parent: String,
        label: String?,
        kind: String,
        guard: Boolean,
    ): String {
        val explicit = draft.explicitIds[key]
        if (explicit != null) {
            finalIds[key] = explicit
            return explicit
        }
        val slug = if (label == null) "" else Slug.of(text = label)
        var seg = slug.ifEmpty { kind }
        if (guard && seg in RESERVED_SEGMENTS) seg = "$kind-$seg"
        val base = "$parent.$seg"
        val unique = uniquify(base = base, pool = taken)
        if (unique != base && slug.isNotEmpty()) {
            warnings +=
                ResolverWarning(
                    ruleId = "UI-ID-002",
                    screenId = screenId,
                    elementId = unique,
                    message = "Two elements derive the id ${quoted(base)}; the later one became ${quoted(unique)}. Set an explicit id.",
                )
        }
        taken += unique
        finalIds[key] = unique
        return unique
    }

    private fun deriveNode(
        node: UiNode,
        parent: String,
        guard: Boolean,
    ) {
        val id = assign(key = node.id, parent = parent, label = idLabelOf(node = node), kind = kindOf(node = node), guard = guard)
        when (node) {
            is UiDetail ->
                node.entries.forEach {
                    assign(key = it.id, parent = id, label = it.label, kind = "entry", guard = false)
                }
            is UiTabs ->
                node.tabs.forEach { tab ->
                    val tabId = assign(key = tab.id, parent = id, label = tab.label, kind = "tab", guard = false)
                    tab.children.forEach { deriveNode(node = it, parent = tabId, guard = false) }
                }
            is UiCollection -> deriveCollection(node = node, id = id)
            else -> childNodesOf(node = node).forEach { deriveNode(node = it, parent = id, guard = false) }
        }
    }

    private fun deriveCollection(
        node: UiCollection,
        id: String,
    ) {
        node.cols.forEach { assign(key = it.id, parent = "$id.col", label = it.header, kind = "col", guard = false) }
        node.rows.forEachIndexed { index, row ->
            if (draft.explicitIds[row.id] != null) {
                finalIds[row.id] = checkNotNull(draft.explicitIds[row.id])
            } else {
                val unique = uniquify(base = "$id.row.${index + 1}", pool = taken)
                taken += unique
                finalIds[row.id] = unique
            }
        }
        node.slots.empty?.forEach { deriveNode(node = it, parent = "$id.empty", guard = false) }
        node.slots.loading?.forEach { deriveNode(node = it, parent = "$id.loading", guard = false) }
        node.slots.error?.forEach { deriveNode(node = it, parent = "$id.error", guard = false) }
    }
}
