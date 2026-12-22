package dev.kuml.ui

import dev.kuml.core.model.KumlMetaValue

fun testA11y(role: A11yRole = A11yRole.Generic): A11y =
    A11y(
        role = role,
        label = null,
        description = null,
        focusable = false,
        tabIndex = null,
        readingOrder = null,
        hidden = false,
        decorative = false,
        liveRegion = null,
        headingLevel = null,
    )

fun fullA11y(): A11y =
    A11y(
        role = A11yRole.Dialog,
        label = "label",
        description = "description",
        focusable = true,
        tabIndex = 3,
        readingOrder = 7,
        hidden = true,
        decorative = true,
        liveRegion = LiveRegion.Assertive,
        headingLevel = 2,
    )

private val hug = UiSize.Hug

private fun field(
    id: String,
    kind: FieldKind,
    autocomplete: String?,
    state: UiState = UiState.Default,
): UiField =
    UiField(
        id = id,
        width = hug,
        height = hug,
        state = state,
        a11y = testA11y(role = A11yRole.TextBox),
        label = "Label $id",
        kind = kind,
        required = true,
        hint = null,
        value = null,
        placeholder = "ph",
        autocomplete = autocomplete,
    )

/** One instance of every [UiNode] class, keyed by its simple class name. */
fun allNodeSamples(): List<UiNode> {
    val leaf =
        UiText(id = "leaf", width = hug, height = hug, state = UiState.Default, a11y = testA11y(), content = "x", style = TypeStyle.Caption)
    return listOf(
        UiSection(
            id = "section",
            width = UiSize.Fill(weight = 2),
            height = hug,
            state = UiState.Loading,
            a11y = fullA11y(),
            title = "T",
            layout = SectionLayout.Grid(columns = 2),
            align = CrossAlign.Center,
            arrange = MainArrange.SpaceBetween,
            spacing = Spacing.L,
            padding = Spacing.Xs,
            children = listOf(leaf),
        ),
        UiDivider(id = "divider", width = hug, height = hug, state = UiState.Default, a11y = testA11y(role = A11yRole.Separator)),
        UiCard(
            id = "card",
            width = UiSize.FixedToken(token = Dimension.L),
            height = UiSize.FixedDp(dp = 120),
            state = UiState.Error(message = "boom"),
            a11y = testA11y(),
            title = null,
            elevation = Elevation.Raised,
            align = CrossAlign.End,
            arrange = MainArrange.Center,
            spacing = Spacing.S,
            padding = Spacing.M,
            children = emptyList(),
        ),
        leaf,
        UiIcon(id = "icon", width = hug, height = hug, state = UiState.Default, a11y = testA11y(), name = "star", label = null),
        UiImage(
            id = "image",
            width = hug,
            height = hug,
            state = UiState.Default,
            a11y = testA11y(),
            alt = null,
            ratio = AspectRatio.Square,
        ),
        UiPlaceholder(
            id = "placeholder",
            width = hug,
            height = hug,
            state = UiState.Default,
            a11y = testA11y(),
            label = "Chart",
            kind = PlaceholderKind.Chart,
            ratio = AspectRatio.R4x3,
        ),
        UiStat(
            id = "stat",
            width = hug,
            height = hug,
            state = UiState.Empty,
            a11y = testA11y(),
            label = "L",
            value = "1",
            delta = "+2",
            trend = Trend.Up,
        ),
        UiNotice(
            id = "notice",
            width = hug,
            height = hug,
            state = UiState.Default,
            a11y = testA11y(),
            message = "m",
            severity = Severity.Warning,
            title = null,
        ),
        UiDetail(
            id = "detail",
            width = hug,
            height = hug,
            state = UiState.Default,
            a11y = testA11y(),
            title = "D",
            entries = listOf(DetailEntry(id = "e1", label = "k", value = "v")),
        ),
        UiForm(
            id = "form",
            width = hug,
            height = hug,
            state = UiState.Disabled,
            a11y = testA11y(),
            title = null,
            layout = FormLayout.TwoColumn,
            errorSummary = ErrorSummary.None,
            align = CrossAlign.Stretch,
            spacing = Spacing.M,
            children = listOf(field(id = "f1", kind = FieldKind.Text, autocomplete = "email")),
        ),
        field(id = "field", kind = FieldKind.Secret, autocomplete = ""),
        UiAction(
            id = "action",
            width = hug,
            height = hug,
            state = UiState.Default,
            a11y = testA11y(),
            label = "Go",
            intent = ActionIntent.Destructive,
            emphasis = ActionEmphasis.Link,
            target = "screen2",
            icon = null,
        ),
        UiCollection(
            id = "collection",
            width = hug,
            height = hug,
            state = UiState.Default,
            a11y = testA11y(),
            title = "C",
            presentation = CollectionView.Cards,
            density = RowDensity.Compact,
            rowTarget = "detail",
            cols = listOf(CollectionCol(id = "c1", header = "H", width = UiSize.Fill(weight = 1), align = HAlign.End)),
            rows = listOf(CollectionRow(id = "r1", cells = listOf("a"), state = UiState.Selected)),
            slots = CollectionSlots(empty = listOf(leaf), loading = emptyList(), error = null),
        ),
        UiTabs(
            id = "tabs",
            width = hug,
            height = hug,
            state = UiState.Default,
            a11y = testA11y(),
            label = null,
            tabs =
                listOf(
                    UiTab(id = "t1", label = "One", selected = true, icon = "i", state = UiState.Focused, children = listOf(leaf)),
                    UiTab(id = "t2", label = "Two", selected = false, icon = null, state = UiState.Disabled, children = emptyList()),
                ),
        ),
        UiChip(
            id = "chip",
            width = hug,
            height = hug,
            state = UiState.Selected,
            a11y = testA11y(),
            label = "c",
            selectable = true,
            icon = null,
        ),
        UiColumn(
            id = "column",
            width = hug,
            height = hug,
            state = UiState.Default,
            a11y = testA11y(),
            align = CrossAlign.Stretch,
            arrange = MainArrange.Start,
            spacing = Spacing.None,
            padding = Spacing.Xl,
            children = listOf(leaf),
        ),
        UiRow(
            id = "row",
            width = hug,
            height = hug,
            state = UiState.Default,
            a11y = testA11y(),
            align = CrossAlign.Start,
            arrange = MainArrange.End,
            spacing = Spacing.Xs,
            padding = Spacing.None,
            children = emptyList(),
        ),
        UiBox(
            id = "box",
            width = hug,
            height = hug,
            state = UiState.Default,
            a11y = testA11y(),
            align = BoxAlign.BottomEnd,
            padding = Spacing.S,
            children = listOf(leaf),
        ),
        UiSpacer(id = "spacer", width = hug, height = hug, state = UiState.Default, a11y = testA11y(), size = null),
    )
}

fun region(
    kind: RegionKind,
    children: List<UiNode>,
): UiRegion =
    UiRegion(
        id = "region-${kind.name}",
        kind = kind,
        label = if (kind == RegionKind.Navigation) "Nav" else null,
        align = CrossAlign.Stretch,
        arrange = MainArrange.Start,
        spacing = Spacing.M,
        padding = Spacing.M,
        width = hug,
        height = hug,
        state = UiState.Default,
        a11y = testA11y(),
        children = children,
    )

fun testDialog(): UiDialog =
    UiDialog(
        id = "dialog",
        title = "Sure?",
        returnFocusTo = FocusReturn.Element(id = "action"),
        initialFocus = null,
        actions = DialogActions.Stretch,
        closeOnEscape = false,
        open = true,
        spacing = Spacing.M,
        padding = Spacing.L,
        state = UiState.Error(message = ""),
        a11y = fullA11y(),
        children = emptyList(),
        footer = allNodeSamples().take(2),
    )

fun testScreen(id: String = "main"): UiScreen =
    UiScreen(
        id = id,
        title = "Main",
        showTitle = false,
        device = Device.Phone,
        state = UiState.Empty,
        regions =
            listOf(
                region(kind = RegionKind.Header, children = emptyList()),
                region(kind = RegionKind.Content, children = allNodeSamples()),
            ),
        dialogs = listOf(testDialog(), testDialog().copy(id = "dialog2", returnFocusTo = FocusReturn.ScreenStart)),
        a11y = testA11y(),
        variants = testVariants(),
    )

fun testVariants(): List<ScreenVariant> =
    listOf(
        ScreenVariant(
            name = "Fehler",
            screenState = UiState.Error(message = "Nicht erreichbar"),
            patches =
                listOf(
                    Patch(targetId = "dialog2", state = UiState.Loading, open = true, selectedTabId = null),
                    Patch(targetId = "section", state = null, open = null, selectedTabId = "tab-b"),
                ),
        ),
        ScreenVariant(name = "leer", screenState = null, patches = emptyList()),
    )

fun fullModel(): UiModel =
    UiModel(
        name = "Demo",
        lang = "de",
        screens = listOf(testScreen(), testScreen(id = "second")),
    )

fun modelWithMetadata(): UiModel =
    fullModel().copy(
        metadata =
            mapOf(
                "a" to KumlMetaValue.Text(value = "t"),
                "b" to KumlMetaValue.Integer(value = 3L),
                "c" to KumlMetaValue.Flag(value = true),
            ),
    )
