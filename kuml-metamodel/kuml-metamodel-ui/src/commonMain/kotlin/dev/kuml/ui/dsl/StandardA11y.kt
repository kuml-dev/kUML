package dev.kuml.ui.dsl

import dev.kuml.ui.A11y
import dev.kuml.ui.A11yRole
import dev.kuml.ui.CollectionView
import dev.kuml.ui.FieldKind
import dev.kuml.ui.LiveRegion
import dev.kuml.ui.RegionKind
import dev.kuml.ui.SelectionMode
import dev.kuml.ui.Severity
import dev.kuml.ui.TypeStyle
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
import dev.kuml.ui.UiState
import dev.kuml.ui.UiTabs
import dev.kuml.ui.UiText

private const val MAX_HEADING_LEVEL = 3
private const val TOP_LEVEL_HEADING_BASE = 2
private const val DIALOG_HEADING_BASE = 3

/**
 * Traversal context of the accessibility derivation.
 *
 * [titledAncestors] counts titled sections, cards and forms (within the dialog when [inDialog]).
 * [nameSource] is the title of the nearest titled ancestor and [collectionsBelow] / [tabsBelow] the
 * number of collections / tabs blocks in that ancestor's subtree (name inheritance, ADR-0019 2.4).
 */
internal data class A11yCtx(
    val inDialog: Boolean = false,
    val titledAncestors: Int = 0,
    val nameSource: String? = null,
    val collectionsBelow: Int = 0,
    val tabsBelow: Int = 0,
) {
    fun headingLevel(): Int = minOf((if (inDialog) DIALOG_HEADING_BASE else TOP_LEVEL_HEADING_BASE) + titledAncestors, MAX_HEADING_LEVEL)

    /** Context for the children of a titled section, card or form. */
    fun below(
        title: String,
        subtree: List<UiNode>,
    ): A11yCtx =
        copy(
            titledAncestors = titledAncestors + 1,
            nameSource = title,
            collectionsBelow = subtree.sumOf { countOf(node = it, collections = true) },
            tabsBelow = subtree.sumOf { countOf(node = it, collections = false) },
        )
}

/**
 * Context for the children of [node]: only a titled section, card or form starts a new naming and
 * heading scope; every other node (tabs and collection slots included) passes [ctx] on unchanged.
 * Shared by the resolver and the printer, so both walk the tree with the same context.
 */
internal fun childA11yCtx(
    node: UiNode,
    ctx: A11yCtx,
): A11yCtx =
    when (node) {
        is UiSection -> node.title?.let { ctx.below(title = it, subtree = node.children) } ?: ctx
        is UiCard -> node.title?.let { ctx.below(title = it, subtree = node.children) } ?: ctx
        is UiForm -> node.title?.let { ctx.below(title = it, subtree = node.children) } ?: ctx
        else -> ctx
    }

private fun countOf(
    node: UiNode,
    collections: Boolean,
): Int {
    val own = if ((node is UiCollection && collections) || (node is UiTabs && !collections)) 1 else 0
    return own + childNodesOf(node = node).sumOf { countOf(node = it, collections = collections) }
}

private fun base(
    role: A11yRole,
    label: String? = null,
    description: String? = null,
    focusable: Boolean = false,
    hidden: Boolean = false,
    decorative: Boolean = false,
    liveRegion: LiveRegion? = null,
    headingLevel: Int? = null,
): A11y =
    A11y(
        role = role,
        label = label,
        description = description,
        focusable = focusable,
        tabIndex = null,
        readingOrder = null,
        hidden = hidden,
        decorative = decorative,
        liveRegion = liveRegion,
        headingLevel = headingLevel,
    )

/** Replaces only the fields the author set; `decorative` and `headingLevel` are never overridable. */
internal fun mergeA11y(
    standard: A11y,
    override: A11yOverride?,
): A11y =
    if (override == null) {
        standard
    } else {
        standard.copy(
            role = override.role ?: standard.role,
            label = override.label ?: standard.label,
            description = override.description ?: standard.description,
            focusable = override.focusable ?: standard.focusable,
            tabIndex = override.tabIndex ?: standard.tabIndex,
            readingOrder = override.readingOrder ?: standard.readingOrder,
            hidden = override.hidden ?: standard.hidden,
            liveRegion = override.liveRegion ?: standard.liveRegion,
        )
    }

internal fun screenA11y(screen: UiScreen): A11y = base(role = A11yRole.Generic, label = screen.title, headingLevel = 1)

internal fun regionA11y(region: UiRegion): A11y =
    base(
        role =
            when (region.kind) {
                RegionKind.Header -> A11yRole.Banner
                RegionKind.Content -> A11yRole.Main
                RegionKind.Footer -> A11yRole.ContentInfo
                RegionKind.Navigation -> A11yRole.Navigation
            },
        label = region.label,
    )

internal fun dialogA11y(dialog: UiDialog): A11y =
    base(
        role = A11yRole.Dialog,
        label = dialog.title,
        description =
            dialog.children
                .filterIsInstance<UiText>()
                .firstOrNull()
                ?.content,
        headingLevel = TOP_LEVEL_HEADING_BASE,
    )

private fun fieldRole(kind: FieldKind): A11yRole =
    when (kind) {
        FieldKind.Text, FieldKind.Email, FieldKind.Date, FieldKind.Multiline, FieldKind.Secret -> A11yRole.TextBox
        FieldKind.Search -> A11yRole.SearchBox
        FieldKind.Number -> A11yRole.SpinButton
        is FieldKind.Choice -> if (kind.selection == SelectionMode.Multi) A11yRole.ListBox else A11yRole.ComboBox
        is FieldKind.Toggle -> A11yRole.Switch
    }

private fun titledHeading(
    title: String?,
    ctx: A11yCtx,
): Int? = if (title == null) null else ctx.headingLevel()

private fun inheritedName(
    own: String?,
    ctx: A11yCtx,
    count: Int,
): String? = own ?: if (count == 1) ctx.nameSource else null

/**
 * Standard accessibility of [node] (ADR-0019 2.4/2.5), before author overrides. [override] is only
 * consulted for the form name. Exhaustive over all node classes.
 */
internal fun standardA11y(
    node: UiNode,
    ctx: A11yCtx,
    override: A11yOverride?,
): A11y {
    val std =
        when (node) {
            is UiSection ->
                base(
                    role = if (node.title != null) A11yRole.Region else A11yRole.Group,
                    label = node.title,
                    headingLevel = titledHeading(title = node.title, ctx = ctx),
                )
            is UiDivider -> base(role = A11yRole.Separator)
            is UiCard ->
                base(role = A11yRole.Group, label = node.title, headingLevel = titledHeading(title = node.title, ctx = ctx))
            is UiText -> base(role = if (node.style == TypeStyle.Body) A11yRole.Paragraph else A11yRole.Text)
            is UiIcon ->
                if (node.label != null) {
                    base(role = A11yRole.Img, label = node.label)
                } else {
                    base(role = A11yRole.Presentational, decorative = true)
                }
            is UiImage ->
                if (node.alt != null) {
                    base(role = A11yRole.Img, label = node.alt)
                } else {
                    base(role = A11yRole.Presentational, decorative = true)
                }
            is UiPlaceholder -> base(role = A11yRole.Img, label = node.label)
            is UiStat ->
                base(
                    role = A11yRole.Group,
                    label = node.label,
                    description = listOfNotNull(node.value, node.delta).joinToString(separator = " "),
                )
            is UiNotice ->
                when (node.severity) {
                    Severity.Error -> base(role = A11yRole.Alert, label = node.title, liveRegion = LiveRegion.Assertive)
                    Severity.Warning, Severity.Success ->
                        base(role = A11yRole.Status, label = node.title, liveRegion = LiveRegion.Polite)
                    Severity.Info -> base(role = A11yRole.Note, label = node.title)
                }
            is UiDetail ->
                base(
                    role = A11yRole.DescriptionList,
                    label = node.title,
                    headingLevel = titledHeading(title = node.title, ctx = ctx),
                )
            is UiForm ->
                base(
                    role = if ((override?.label ?: node.title) != null) A11yRole.Form else A11yRole.Group,
                    label = node.title,
                    headingLevel = titledHeading(title = node.title, ctx = ctx),
                )
            is UiField ->
                base(role = fieldRole(kind = node.kind), label = node.label, description = node.hint, focusable = true)
            is UiAction ->
                base(
                    role = if (node.target != null) A11yRole.Link else A11yRole.Button,
                    label = node.label,
                    focusable = true,
                )
            is UiCollection ->
                base(
                    role = if (node.presentation == CollectionView.Table) A11yRole.Table else A11yRole.List,
                    label = inheritedName(own = node.title, ctx = ctx, count = ctx.collectionsBelow),
                    headingLevel = titledHeading(title = node.title, ctx = ctx),
                )
            is UiTabs ->
                base(
                    role = A11yRole.TabList,
                    label = inheritedName(own = node.label, ctx = ctx, count = ctx.tabsBelow),
                )
            is UiChip ->
                if (node.selectable) {
                    base(role = A11yRole.Button, label = node.label, focusable = true)
                } else {
                    base(role = A11yRole.Text, label = node.label)
                }
            is UiColumn, is UiRow, is UiBox -> base(role = A11yRole.Generic)
            is UiSpacer -> base(role = A11yRole.Presentational, hidden = true)
        }
    return if (node.state is UiState.Loading && node !is UiCollection && std.liveRegion == null) {
        std.copy(liveRegion = LiveRegion.Polite)
    } else {
        std
    }
}
