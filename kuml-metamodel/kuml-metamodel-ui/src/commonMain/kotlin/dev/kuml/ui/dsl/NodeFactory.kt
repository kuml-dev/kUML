package dev.kuml.ui.dsl

import dev.kuml.ui.ActionEmphasis
import dev.kuml.ui.ActionIntent
import dev.kuml.ui.AspectRatio
import dev.kuml.ui.BoxAlign
import dev.kuml.ui.CollectionSlots
import dev.kuml.ui.CollectionView
import dev.kuml.ui.CrossAlign
import dev.kuml.ui.DefaultsContext
import dev.kuml.ui.Elevation
import dev.kuml.ui.ErrorSummary
import dev.kuml.ui.FieldKind
import dev.kuml.ui.FormLayout
import dev.kuml.ui.MainArrange
import dev.kuml.ui.PlaceholderKind
import dev.kuml.ui.RowDensity
import dev.kuml.ui.ScreenRef
import dev.kuml.ui.SectionLayout
import dev.kuml.ui.Severity
import dev.kuml.ui.Spacing
import dev.kuml.ui.Trend
import dev.kuml.ui.TypeStyle
import dev.kuml.ui.UiAction
import dev.kuml.ui.UiBlock
import dev.kuml.ui.UiBox
import dev.kuml.ui.UiCard
import dev.kuml.ui.UiChip
import dev.kuml.ui.UiCollection
import dev.kuml.ui.UiColumn
import dev.kuml.ui.UiDetail
import dev.kuml.ui.UiDivider
import dev.kuml.ui.UiField
import dev.kuml.ui.UiForm
import dev.kuml.ui.UiIcon
import dev.kuml.ui.UiImage
import dev.kuml.ui.UiNode
import dev.kuml.ui.UiNotice
import dev.kuml.ui.UiPlaceholder
import dev.kuml.ui.UiRow
import dev.kuml.ui.UiSection
import dev.kuml.ui.UiSpacer
import dev.kuml.ui.UiStat
import dev.kuml.ui.UiTab
import dev.kuml.ui.UiTabs
import dev.kuml.ui.UiText

// All defaults resolution of the builder lives here (ADR-0019 1.3 rule 1): the scopes stay thin and
// the scopes that offer the same block (slot, footer, content) share one implementation.

internal fun BuildContext.collectContent(block: ContentScope.() -> Unit): List<UiNode> =
    ContentScope(ctx = this).apply(block).nodes.toList()

/** UI-STR-005: blocks that may not occur inside a form, also not through a row, column or box. */
internal fun BuildContext.requireOutsideForm(blockName: String) {
    if (formDepth > 0) {
        throw UiBuildException(
            ruleId = "UI-STR-005",
            message = "$blockName is not allowed inside a form (also not through a row, column or box).",
        )
    }
}

internal fun BuildContext.makeSection(
    title: String?,
    layout: SectionLayout?,
    align: CrossAlign?,
    arrange: MainArrange?,
    spacing: Spacing?,
    padding: Spacing?,
    common: CommonArgs,
    block: ContentScope.() -> Unit,
): UiNode {
    requireOutsideForm(blockName = "section")
    val c = resolveCommon(block = UiBlock.Section, kind = "section", args = common)
    val children = collectContent(block = block)
    return UiSection(
        id = c.id,
        width = c.width,
        height = c.height,
        state = c.state,
        a11y = UNRESOLVED_A11Y,
        title = title,
        layout = layout ?: defaults.sectionLayout,
        align = align ?: defaults.alignSection,
        arrange = arrange ?: defaults.arrange,
        spacing = spacing(context = DefaultsContext.Section, value = spacing),
        padding = padding(context = DefaultsContext.Section, value = padding),
        children = children,
    )
}

internal fun BuildContext.makeDivider(common: CommonArgs): UiNode {
    val c = resolveCommon(block = UiBlock.Divider, kind = "divider", args = common)
    return UiDivider(id = c.id, width = c.width, height = c.height, state = c.state, a11y = UNRESOLVED_A11Y)
}

internal fun BuildContext.makeCard(
    title: String?,
    elevation: Elevation?,
    align: CrossAlign?,
    arrange: MainArrange?,
    spacing: Spacing?,
    padding: Spacing?,
    common: CommonArgs,
    block: ContentScope.() -> Unit,
): UiNode {
    requireOutsideForm(blockName = "card")
    val c = resolveCommon(block = UiBlock.Card, kind = "card", args = common)
    val children = collectContent(block = block)
    return UiCard(
        id = c.id,
        width = c.width,
        height = c.height,
        state = c.state,
        a11y = UNRESOLVED_A11Y,
        title = title,
        elevation = elevation ?: defaults.cardElevation,
        align = align ?: defaults.alignCard,
        arrange = arrange ?: defaults.arrange,
        spacing = spacing(context = DefaultsContext.Card, value = spacing),
        padding = padding(context = DefaultsContext.Card, value = padding),
        children = children,
    )
}

internal fun BuildContext.makeText(
    content: String,
    style: TypeStyle?,
    common: CommonArgs,
): UiNode {
    val c = resolveCommon(block = UiBlock.Text, kind = "text", args = common)
    return UiText(
        id = c.id,
        width = c.width,
        height = c.height,
        state = c.state,
        a11y = UNRESOLVED_A11Y,
        content = content,
        style = style ?: defaults.textStyle,
    )
}

internal fun BuildContext.makeIcon(
    name: String,
    label: String?,
    common: CommonArgs,
): UiNode {
    val c = resolveCommon(block = UiBlock.Icon, kind = "icon", args = common)
    return UiIcon(
        id = c.id,
        width = c.width,
        height = c.height,
        state = c.state,
        a11y = UNRESOLVED_A11Y,
        name = name,
        label = label,
    )
}

internal fun BuildContext.makeImage(
    alt: String?,
    ratio: AspectRatio?,
    common: CommonArgs,
): UiNode {
    val c = resolveCommon(block = UiBlock.Image, kind = "image", args = common)
    return UiImage(
        id = c.id,
        width = c.width,
        height = c.height,
        state = c.state,
        a11y = UNRESOLVED_A11Y,
        alt = alt,
        ratio = ratio ?: defaults.ratio,
    )
}

internal fun BuildContext.makePlaceholder(
    label: String,
    kind: PlaceholderKind?,
    ratio: AspectRatio?,
    common: CommonArgs,
): UiNode {
    val c = resolveCommon(block = UiBlock.Placeholder, kind = "placeholder", args = common)
    return UiPlaceholder(
        id = c.id,
        width = c.width,
        height = c.height,
        state = c.state,
        a11y = UNRESOLVED_A11Y,
        label = label,
        kind = kind ?: defaults.placeholderKind,
        ratio = ratio ?: defaults.ratio,
    )
}

internal fun BuildContext.makeStat(
    label: String,
    value: String,
    delta: String?,
    trend: Trend?,
    common: CommonArgs,
): UiNode {
    val c = resolveCommon(block = UiBlock.Stat, kind = "stat", args = common)
    return UiStat(
        id = c.id,
        width = c.width,
        height = c.height,
        state = c.state,
        a11y = UNRESOLVED_A11Y,
        label = label,
        value = value,
        delta = delta,
        trend = trend,
    )
}

internal fun BuildContext.makeNotice(
    message: String,
    severity: Severity?,
    title: String?,
    common: CommonArgs,
): UiNode {
    val c = resolveCommon(block = UiBlock.Notice, kind = "notice", args = common)
    return UiNotice(
        id = c.id,
        width = c.width,
        height = c.height,
        state = c.state,
        a11y = UNRESOLVED_A11Y,
        message = message,
        severity = severity ?: defaults.noticeSeverity,
        title = title,
    )
}

internal fun BuildContext.makeDetail(
    title: String?,
    common: CommonArgs,
    block: DetailScope.() -> Unit,
): UiNode {
    val c = resolveCommon(block = UiBlock.Detail, kind = "detail", args = common)
    val entries = DetailScope(ctx = this).apply(block).entries.toList()
    return UiDetail(
        id = c.id,
        width = c.width,
        height = c.height,
        state = c.state,
        a11y = UNRESOLVED_A11Y,
        title = title,
        entries = entries,
    )
}

internal fun BuildContext.makeForm(
    title: String?,
    layout: FormLayout?,
    errorSummary: ErrorSummary?,
    align: CrossAlign?,
    spacing: Spacing?,
    common: CommonArgs,
    block: FormScope.() -> Unit,
): UiNode {
    requireOutsideForm(blockName = "form")
    val c = resolveCommon(block = UiBlock.Form, kind = "form", args = common)
    formDepth++
    val children =
        try {
            FormScope(ctx = this).apply(block).nodes.toList()
        } finally {
            formDepth--
        }
    return UiForm(
        id = c.id,
        width = c.width,
        height = c.height,
        state = c.state,
        a11y = UNRESOLVED_A11Y,
        title = title,
        layout = layout ?: defaults.formLayout,
        errorSummary = errorSummary ?: defaults.formErrorSummary,
        align = align ?: defaults.alignForm,
        spacing = spacing(context = DefaultsContext.Form, value = spacing),
        children = children,
    )
}

internal fun BuildContext.makeField(
    label: String,
    kind: FieldKind?,
    required: Boolean?,
    hint: String?,
    value: String?,
    placeholder: String?,
    autocomplete: String?,
    common: CommonArgs,
): UiNode {
    val c = resolveCommon(block = UiBlock.Field, kind = "field", args = common)
    val resolvedKind = kind ?: defaults.fieldKind
    return UiField(
        id = c.id,
        width = c.width,
        height = c.height,
        state = c.state,
        a11y = UNRESOLVED_A11Y,
        label = label,
        kind = resolvedKind,
        required = required ?: defaults.fieldRequired,
        hint = hint,
        value = value,
        placeholder = placeholder,
        // null: derive from the kind; "" stays "" (deliberately no token); any token is kept as is.
        autocomplete = autocomplete ?: defaults.autocompleteFor(kind = resolvedKind),
    )
}

internal fun BuildContext.makeAction(
    label: String,
    intent: ActionIntent?,
    emphasis: ActionEmphasis?,
    target: ScreenRef?,
    icon: String?,
    common: CommonArgs,
): UiNode {
    val c = resolveCommon(block = UiBlock.Action, kind = "action", args = common)
    return UiAction(
        id = c.id,
        width = c.width,
        height = c.height,
        state = c.state,
        a11y = UNRESOLVED_A11Y,
        label = label,
        intent = intent ?: defaults.actionIntent,
        emphasis = emphasis ?: defaults.actionEmphasis,
        target = target?.id,
        icon = icon,
    )
}

internal fun BuildContext.makeCollection(
    title: String?,
    presentation: CollectionView?,
    density: RowDensity?,
    rowTarget: ScreenRef?,
    common: CommonArgs,
    block: CollectionScope.() -> Unit,
): UiNode {
    requireOutsideForm(blockName = "collection")
    val c = resolveCommon(block = UiBlock.Collection, kind = "collection", args = common)
    val scope = CollectionScope(ctx = this).apply(block)
    return UiCollection(
        id = c.id,
        width = c.width,
        height = c.height,
        state = c.state,
        a11y = UNRESOLVED_A11Y,
        title = title,
        presentation = presentation ?: defaults.collectionPresentation,
        density = density ?: defaults.collectionDensity,
        rowTarget = rowTarget?.id ?: defaults.collectionRowTarget,
        cols = scope.cols.toList(),
        rows = scope.rows.toList(),
        slots = CollectionSlots(empty = scope.empty, loading = scope.loading, error = scope.error),
    )
}

internal fun BuildContext.makeTabs(
    label: String?,
    common: CommonArgs,
    block: TabsScope.() -> Unit,
): UiNode {
    requireOutsideForm(blockName = "tabs")
    val c = resolveCommon(block = UiBlock.Tabs, kind = "tabs", args = common)
    val tabs = TabsScope(ctx = this).apply(block).tabs.toList()
    // Default selection: no tab selected selects the first one. More than one selected stays
    // untouched (validator rule UI-VOC-004).
    val resolved: List<UiTab> =
        if (defaults.tabsDefaultSelectsFirst && tabs.isNotEmpty() && tabs.none { it.selected }) {
            listOf(tabs.first().copy(selected = true)) + tabs.drop(n = 1)
        } else {
            tabs
        }
    return UiTabs(
        id = c.id,
        width = c.width,
        height = c.height,
        state = c.state,
        a11y = UNRESOLVED_A11Y,
        label = label,
        tabs = resolved,
    )
}

internal fun BuildContext.makeChip(
    label: String,
    selectable: Boolean?,
    icon: String?,
    common: CommonArgs,
): UiNode {
    val isSelectable = selectable ?: defaults.chipSelectable
    val block = if (isSelectable) UiBlock.ChipSelectable else UiBlock.ChipPlain
    val c = resolveCommon(block = block, kind = "chip", args = common)
    return UiChip(
        id = c.id,
        width = c.width,
        height = c.height,
        state = c.state,
        a11y = UNRESOLVED_A11Y,
        label = label,
        selectable = isSelectable,
        icon = icon,
    )
}

internal fun BuildContext.makeColumn(
    align: CrossAlign?,
    arrange: MainArrange?,
    spacing: Spacing?,
    padding: Spacing?,
    common: CommonArgs,
    block: ContentScope.() -> Unit,
): UiNode {
    val c = resolveCommon(block = UiBlock.Column, kind = "column", args = common)
    val children = collectContent(block = block)
    return UiColumn(
        id = c.id,
        width = c.width,
        height = c.height,
        state = c.state,
        a11y = UNRESOLVED_A11Y,
        align = align ?: defaults.alignColumn,
        arrange = arrange ?: defaults.arrange,
        spacing = spacing(context = DefaultsContext.Column, value = spacing),
        padding = padding(context = DefaultsContext.Column, value = padding),
        children = children,
    )
}

internal fun BuildContext.makeRow(
    align: CrossAlign?,
    arrange: MainArrange?,
    spacing: Spacing?,
    padding: Spacing?,
    common: CommonArgs,
    block: ContentScope.() -> Unit,
): UiNode {
    val c = resolveCommon(block = UiBlock.Row, kind = "row", args = common)
    val children = collectContent(block = block)
    return UiRow(
        id = c.id,
        width = c.width,
        height = c.height,
        state = c.state,
        a11y = UNRESOLVED_A11Y,
        align = align ?: defaults.alignRow,
        arrange = arrange ?: defaults.arrange,
        spacing = spacing(context = DefaultsContext.Row, value = spacing),
        padding = padding(context = DefaultsContext.Row, value = padding),
        children = children,
    )
}

internal fun BuildContext.makeBox(
    align: BoxAlign?,
    padding: Spacing?,
    common: CommonArgs,
    block: ContentScope.() -> Unit,
): UiNode {
    val c = resolveCommon(block = UiBlock.Box, kind = "box", args = common)
    val children = collectContent(block = block)
    return UiBox(
        id = c.id,
        width = c.width,
        height = c.height,
        state = c.state,
        a11y = UNRESOLVED_A11Y,
        align = align ?: defaults.alignBox,
        padding = padding(context = DefaultsContext.Box, value = padding),
        children = children,
    )
}

internal fun BuildContext.makeSpacer(
    size: Spacing?,
    common: CommonArgs,
): UiNode {
    val c = resolveCommon(block = UiBlock.Spacer, kind = "spacer", args = common)
    return UiSpacer(id = c.id, width = c.width, height = c.height, state = c.state, a11y = UNRESOLVED_A11Y, size = size)
}
