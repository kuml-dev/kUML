package dev.kuml.ui.validate

import dev.kuml.ui.ActionIntent
import dev.kuml.ui.CollectionCol
import dev.kuml.ui.CollectionRow
import dev.kuml.ui.CollectionSlots
import dev.kuml.ui.FieldKind
import dev.kuml.ui.HAlign
import dev.kuml.ui.Patch
import dev.kuml.ui.ScreenVariant
import dev.kuml.ui.UiBox
import dev.kuml.ui.UiChip
import dev.kuml.ui.UiCollection
import dev.kuml.ui.UiColumn
import dev.kuml.ui.UiDetail
import dev.kuml.ui.UiField
import dev.kuml.ui.UiForm
import dev.kuml.ui.UiIcon
import dev.kuml.ui.UiModel
import dev.kuml.ui.UiNode
import dev.kuml.ui.UiRow
import dev.kuml.ui.UiSection
import dev.kuml.ui.UiSize
import dev.kuml.ui.UiState
import dev.kuml.ui.UiTab
import dev.kuml.ui.UiTabs
import dev.kuml.ui.dsl.nodeOf

internal fun hCol(
    id: String,
    width: UiSize = UiSize.Hug,
) = CollectionCol(id = id, header = id, width = width, align = HAlign.Start)

internal fun hSampleRow(
    id: String,
    cells: List<String>,
    state: UiState = UiState.Default,
) = CollectionRow(id = id, cells = cells, state = state)

internal fun hCollection(
    id: String,
    cols: List<CollectionCol> = listOf(hCol(id = "$id-c")),
    rows: List<CollectionRow> = emptyList(),
    slots: CollectionSlots = CollectionSlots(empty = emptyList(), loading = emptyList(), error = emptyList()),
    state: UiState = UiState.Default,
    rowTarget: String? = null,
): UiCollection =
    nodeOf<UiCollection> { collection { } }.copy(id = id, cols = cols, rows = rows, slots = slots, state = state, rowTarget = rowTarget)

internal fun hTab(
    id: String,
    selected: Boolean = false,
    icon: String? = null,
    children: List<UiNode> = emptyList(),
) = UiTab(id = id, label = id, selected = selected, icon = icon, state = UiState.Default, children = children)

internal fun hTabs(
    id: String,
    vararg tabs: UiTab,
): UiTabs = nodeOf<UiTabs> { tabs { } }.copy(id = id, tabs = tabs.toList())

internal fun hField(
    id: String,
    kind: FieldKind = FieldKind.Text,
    value: String? = null,
    state: UiState = UiState.Default,
): UiField = nodeOf<UiField> { field(label = "L") }.copy(id = id, kind = kind, value = value, state = state)

internal fun hForm(
    id: String,
    vararg children: UiNode,
): UiForm = nodeOf<UiForm> { form { } }.copy(id = id, children = children.toList())

internal fun hRow(
    id: String,
    vararg children: UiNode,
): UiRow = nodeOf<UiRow> { row { } }.copy(id = id, children = children.toList())

internal fun hColumn(
    id: String,
    vararg children: UiNode,
): UiColumn = nodeOf<UiColumn> { column { } }.copy(id = id, children = children.toList())

internal fun hBox(
    id: String,
    vararg children: UiNode,
): UiBox = nodeOf<UiBox> { box { } }.copy(id = id, children = children.toList())

internal fun hSection(
    id: String,
    layout: dev.kuml.ui.SectionLayout,
): UiSection = nodeOf<UiSection> { section { } }.copy(id = id, layout = layout)

internal fun hDetail(id: String): UiDetail = nodeOf<UiDetail> { detail { } }.copy(id = id)

internal fun hIcon(
    id: String,
    name: String,
): UiIcon = nodeOf<UiIcon> { icon(name = "x") }.copy(id = id, name = name)

internal fun hChip(
    id: String,
    icon: String?,
): UiChip = nodeOf<UiChip> { chip(label = "c") }.copy(id = id, icon = icon)

internal fun primary(id: String) = handAction(id = id, intent = ActionIntent.Primary)

internal fun content(vararg nodes: UiNode): UiModel = validModel().mapContent { it + nodes.toList() }

internal fun patch(
    target: String,
    state: UiState? = null,
    open: Boolean? = null,
    tab: String? = null,
) = Patch(targetId = target, state = state, open = open, selectedTabId = tab)

internal fun variant(
    name: String,
    vararg patches: Patch,
    screenState: UiState? = null,
) = ScreenVariant(name = name, screenState = screenState, patches = patches.toList())

internal fun UiModel.withVariants(vararg variants: ScreenVariant): UiModel = mapScreen { it.copy(variants = variants.toList()) }

/** The rule ids of one family at one variant (`null` is the base model). */
internal fun UiModel.findings(
    prefix: String,
    variant: String? = null,
): List<UiDiagnostic> = diagnose(model = this).filter { it.ruleId.startsWith(prefix) && it.variant == variant }
