package dev.kuml.ui.dsl

import dev.kuml.ui.A11yRole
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
import dev.kuml.ui.SectionLayout
import dev.kuml.ui.Severity
import dev.kuml.ui.Spacing
import dev.kuml.ui.TypeStyle
import dev.kuml.ui.UiAction
import dev.kuml.ui.UiBlock
import dev.kuml.ui.UiBox
import dev.kuml.ui.UiCard
import dev.kuml.ui.UiChip
import dev.kuml.ui.UiCollection
import dev.kuml.ui.UiColumn
import dev.kuml.ui.UiDefaults
import dev.kuml.ui.UiDetail
import dev.kuml.ui.UiDivider
import dev.kuml.ui.UiField
import dev.kuml.ui.UiForm
import dev.kuml.ui.UiIcon
import dev.kuml.ui.UiImage
import dev.kuml.ui.UiNotice
import dev.kuml.ui.UiPlaceholder
import dev.kuml.ui.UiRow
import dev.kuml.ui.UiSection
import dev.kuml.ui.UiSpacer
import dev.kuml.ui.UiStat
import dev.kuml.ui.UiTab
import dev.kuml.ui.UiTabs
import dev.kuml.ui.UiText
import io.kotest.matchers.shouldBe
import kotlin.test.Test

/**
 * "UiDefaults test per signature" (ADR-0019 1.3 rule 1): every defaulted parameter of every
 * signature resolves to the entry of the defaults table; passing `null` explicitly equals leaving
 * it out; different values pass through unchanged.
 */
class DefaultsCoverageTest {
    private val v1 = UiDefaults.forVersion(schemaVersion = 1)
    private val unresolved = UNRESOLVED_A11Y

    private fun sp(context: DefaultsContext) = v1.spacingPadding.getValue(context)

    /** Expected node for the common fields. */
    private inline fun <reified T> one(noinline block: ContentScope.() -> Unit): T = contentOf(block = block).single() as T

    private val checks: Map<UiBlock, () -> Unit> =
        mapOf(
            UiBlock.Section to {
                val a = one<UiSection> { section { } }
                a shouldBe
                    UiSection(
                        id = a.id,
                        width = v1.width,
                        height = v1.height,
                        state = v1.state,
                        a11y = unresolved,
                        title = null,
                        layout = v1.sectionLayout,
                        align = v1.alignSection,
                        arrange = v1.arrange,
                        spacing = sp(DefaultsContext.Section).spacing!!,
                        padding = sp(DefaultsContext.Section).padding!!,
                        children = emptyList(),
                    )
                one<UiSection> {
                    section(
                        title = null,
                        layout = null,
                        align = null,
                        arrange = null,
                        spacing = null,
                        padding = null,
                        id = null,
                        width = null,
                        height = null,
                        state = null,
                        a11y = null,
                    ) { }
                } shouldBe a
                val custom =
                    one<UiSection> {
                        section(
                            layout = grid(columns = 2),
                            align = CrossAlign.End,
                            arrange = MainArrange.Center,
                            spacing = Spacing.Xl,
                            padding = Spacing.L,
                        ) { }
                    }
                custom.layout shouldBe SectionLayout.Grid(columns = 2)
                custom.align shouldBe CrossAlign.End
                custom.arrange shouldBe MainArrange.Center
            },
            UiBlock.Divider to {
                val a = one<UiDivider> { divider() }
                a shouldBe UiDivider(id = a.id, width = v1.width, height = v1.height, state = v1.state, a11y = unresolved)
                one<UiDivider> { divider(id = null, width = null, height = null, a11y = null) } shouldBe a
            },
            UiBlock.Card to {
                val a = one<UiCard> { card { } }
                a shouldBe
                    UiCard(
                        id = a.id,
                        width = v1.width,
                        height = v1.height,
                        state = v1.state,
                        a11y = unresolved,
                        title = null,
                        elevation = v1.cardElevation,
                        align = v1.alignCard,
                        arrange = v1.arrange,
                        spacing = sp(DefaultsContext.Card).spacing!!,
                        padding = sp(DefaultsContext.Card).padding!!,
                        children = emptyList(),
                    )
                one<UiCard> {
                    card(title = null, elevation = null, align = null, arrange = null, spacing = null, padding = null, id = null) { }
                } shouldBe a
                one<UiCard> { card(elevation = Elevation.Raised) { } }.elevation shouldBe Elevation.Raised
            },
            UiBlock.Text to {
                val a = one<UiText> { text(content = "x") }
                a.style shouldBe v1.textStyle
                a.state shouldBe v1.state
                one<UiText> { text(content = "x", style = null, id = null) } shouldBe a
                one<UiText> { text(content = "x", style = TypeStyle.Caption) }.style shouldBe TypeStyle.Caption
            },
            UiBlock.Icon to {
                val a = one<UiIcon> { icon(name = "n") }
                a.label shouldBe null
                a.width shouldBe v1.width
                one<UiIcon> { icon(name = "n", label = null, id = null) } shouldBe a
            },
            UiBlock.Image to {
                val a = one<UiImage> { image(alt = "a") }
                a.ratio shouldBe v1.ratio
                one<UiImage> { image(alt = "a", ratio = null, id = null) } shouldBe a
                one<UiImage> { image(alt = "a", ratio = AspectRatio.Square) }.ratio shouldBe AspectRatio.Square
            },
            UiBlock.Placeholder to {
                val a = one<UiPlaceholder> { placeholder(label = "p") }
                a.kind shouldBe v1.placeholderKind
                a.ratio shouldBe v1.ratio
                one<UiPlaceholder> { placeholder(label = "p", kind = null, ratio = null, id = null) } shouldBe a
                one<UiPlaceholder> { placeholder(label = "p", kind = PlaceholderKind.Map) }.kind shouldBe PlaceholderKind.Map
            },
            UiBlock.Stat to {
                val a = one<UiStat> { stat(label = "l", value = "v") }
                a.delta shouldBe null
                a.trend shouldBe null
                one<UiStat> { stat(label = "l", value = "v", delta = null, trend = null, id = null) } shouldBe a
            },
            UiBlock.Notice to {
                val a = one<UiNotice> { notice(message = "m") }
                a.severity shouldBe v1.noticeSeverity
                a.title shouldBe null
                one<UiNotice> { notice(message = "m", severity = null, title = null, id = null) } shouldBe a
                one<UiNotice> { notice(message = "m", severity = Severity.Error) }.severity shouldBe Severity.Error
            },
            UiBlock.Detail to {
                val a = one<UiDetail> { detail { } }
                a shouldBe
                    UiDetail(
                        id = a.id,
                        width = v1.width,
                        height = v1.height,
                        state = v1.state,
                        a11y = unresolved,
                        title = null,
                        entries = emptyList(),
                    )
                one<UiDetail> { detail(title = null, id = null) { } } shouldBe a
            },
            UiBlock.Form to {
                val a = one<UiForm> { form { } }
                a shouldBe
                    UiForm(
                        id = a.id,
                        width = v1.width,
                        height = v1.height,
                        state = v1.state,
                        a11y = unresolved,
                        title = null,
                        layout = v1.formLayout,
                        errorSummary = v1.formErrorSummary,
                        align = v1.alignForm,
                        spacing = sp(DefaultsContext.Form).spacing!!,
                        children = emptyList(),
                    )
                one<UiForm> { form(title = null, layout = null, errorSummary = null, align = null, spacing = null, id = null) { } } shouldBe
                    a
                val custom = one<UiForm> { form(layout = FormLayout.TwoColumn, errorSummary = ErrorSummary.None) { } }
                custom.layout shouldBe FormLayout.TwoColumn
                custom.errorSummary shouldBe ErrorSummary.None
            },
            UiBlock.Field to {
                val a = one<UiField> { field(label = "f") }
                a shouldBe
                    UiField(
                        id = a.id,
                        width = v1.width,
                        height = v1.height,
                        state = v1.state,
                        a11y = unresolved,
                        label = "f",
                        kind = v1.fieldKind,
                        required = v1.fieldRequired,
                        hint = null,
                        value = null,
                        placeholder = null,
                        autocomplete = null,
                    )
                one<UiField> {
                    field(
                        label = "f",
                        kind = null,
                        required = null,
                        hint = null,
                        value = null,
                        placeholder = null,
                        autocomplete = null,
                        id = null,
                    )
                } shouldBe a
                one<UiField> { field(label = "f", kind = FieldKind.Email) }.autocomplete shouldBe v1.autocompleteFor(kind = FieldKind.Email)
                one<UiField> { field(label = "f", kind = FieldKind.Secret) }.autocomplete shouldBe
                    v1.autocompleteFor(kind = FieldKind.Secret)
            },
            UiBlock.Action to {
                val a = one<UiAction> { action(label = "a") }
                a shouldBe
                    UiAction(
                        id = a.id,
                        width = v1.width,
                        height = v1.height,
                        state = v1.state,
                        a11y = unresolved,
                        label = "a",
                        intent = v1.actionIntent,
                        emphasis = v1.actionEmphasis,
                        target = null,
                        icon = null,
                    )
                one<UiAction> { action(label = "a", intent = null, emphasis = null, target = null, icon = null, id = null) } shouldBe a
                val custom = one<UiAction> { action(label = "a", intent = ActionIntent.Primary, emphasis = ActionEmphasis.Link) }
                custom.intent shouldBe ActionIntent.Primary
                custom.emphasis shouldBe ActionEmphasis.Link
            },
            UiBlock.Collection to {
                val a = one<UiCollection> { collection { } }
                a shouldBe
                    UiCollection(
                        id = a.id,
                        width = v1.width,
                        height = v1.height,
                        state = v1.state,
                        a11y = unresolved,
                        title = null,
                        presentation = v1.collectionPresentation,
                        density = v1.collectionDensity,
                        rowTarget = v1.collectionRowTarget,
                        cols = emptyList(),
                        rows = emptyList(),
                        slots = CollectionSlots(empty = null, loading = null, error = null),
                    )
                one<UiCollection> {
                    collection(title = null, presentation = null, density = null, rowTarget = null, id = null) { }
                } shouldBe a
                one<UiCollection> { collection(presentation = CollectionView.List, density = RowDensity.Compact) { } }.let {
                    it.presentation shouldBe CollectionView.List
                    it.density shouldBe RowDensity.Compact
                }
            },
            UiBlock.SampleRow to {
                val a = one<UiCollection> { collection { sampleRow("c") } }.rows.single()
                a.state shouldBe v1.state
                a.id.startsWith("~") shouldBe true
                one<UiCollection> { collection { sampleRow("c", state = null, id = null) } }.rows.single() shouldBe a
            },
            UiBlock.Col to {
                val a = one<UiCollection> { collection { col(header = "h") } }.cols.single()
                a.width shouldBe v1.colWidth
                a.align shouldBe v1.colAlign
                one<UiCollection> { collection { col(header = "h", width = null, align = null, id = null) } }.cols.single() shouldBe a
            },
            UiBlock.Tabs to {
                val a = one<UiTabs> { tabs { } }
                a shouldBe
                    UiTabs(
                        id = a.id,
                        width = v1.width,
                        height = v1.height,
                        state = v1.state,
                        a11y = unresolved,
                        label = null,
                        tabs = emptyList(),
                    )
                one<UiTabs> { tabs(label = null, id = null) { } } shouldBe a
            },
            UiBlock.Tab to {
                val a =
                    one<UiTabs> {
                        tabs {
                            tab(label = "t") { }
                            tab(label = "u") { }
                        }
                    }
                a.tabs[0] shouldBe
                    UiTab(
                        id = a.tabs[0].id,
                        label = "t",
                        selected = v1.tabsDefaultSelectsFirst,
                        icon = null,
                        state = v1.state,
                        children = emptyList(),
                    )
                a.tabs[1].selected shouldBe v1.tabSelected
                val b =
                    one<UiTabs> {
                        tabs { tab(label = "t", selected = null, icon = null, state = null, id = "x") { } }
                    }
                b.tabs.single() shouldBe a.tabs[0].copy(id = "x")
            },
            UiBlock.ChipPlain to {
                val a = one<UiChip> { chip(label = "c") }
                a.selectable shouldBe v1.chipSelectable
                a.icon shouldBe null
                one<UiChip> { chip(label = "c", selectable = null, icon = null, id = null) } shouldBe a
            },
            UiBlock.ChipSelectable to {
                one<UiChip> { chip(label = "c", selectable = true) }.selectable shouldBe true
            },
            UiBlock.Column to {
                val a = one<UiColumn> { column { } }
                a shouldBe
                    UiColumn(
                        id = a.id,
                        width = v1.width,
                        height = v1.height,
                        state = v1.state,
                        a11y = unresolved,
                        align = v1.alignColumn,
                        arrange = v1.arrange,
                        spacing = sp(DefaultsContext.Column).spacing!!,
                        padding = sp(DefaultsContext.Column).padding!!,
                        children = emptyList(),
                    )
                one<UiColumn> { column(align = null, arrange = null, spacing = null, padding = null, id = null) { } } shouldBe a
            },
            UiBlock.Row to {
                val a = one<UiRow> { row { } }
                a shouldBe
                    UiRow(
                        id = a.id,
                        width = v1.width,
                        height = v1.height,
                        state = v1.state,
                        a11y = unresolved,
                        align = v1.alignRow,
                        arrange = v1.arrange,
                        spacing = sp(DefaultsContext.Row).spacing!!,
                        padding = sp(DefaultsContext.Row).padding!!,
                        children = emptyList(),
                    )
                one<UiRow> { row(align = null, arrange = null, spacing = null, padding = null, id = null) { } } shouldBe a
            },
            UiBlock.Box to {
                val a = one<UiBox> { box { } }
                a shouldBe
                    UiBox(
                        id = a.id,
                        width = v1.width,
                        height = v1.height,
                        state = v1.state,
                        a11y = unresolved,
                        align = v1.alignBox,
                        padding = sp(DefaultsContext.Box).padding!!,
                        children = emptyList(),
                    )
                one<UiBox> { box(align = null, padding = null, id = null) { } } shouldBe a
                one<UiBox> { box(align = BoxAlign.Bottom) { } }.align shouldBe BoxAlign.Bottom
            },
            UiBlock.Spacer to {
                val a = one<UiSpacer> { spacer() }
                a shouldBe UiSpacer(id = a.id, width = v1.width, height = v1.height, state = v1.state, a11y = unresolved, size = null)
                one<UiSpacer> { spacer(size = null, id = null, width = null, height = null, a11y = null) } shouldBe a
            },
        )

    @Test
    fun everyNodeSignatureHasACheck() {
        // Screen, Region and Dialog are structural (checked in their own tests); all others here.
        val structural = setOf(UiBlock.Screen, UiBlock.Region, UiBlock.Dialog)
        checks.keys shouldBe UiBlock.entries.toSet() - structural
    }

    @Test
    fun everySignatureResolvesToTheDefaultsTable() {
        for ((_, check) in checks) check()
    }

    @Test
    fun structuralSignaturesResolveToTheDefaultsTable() {
        val model =
            ui(name = "m", lang = "en") {
                screen(title = "S") {
                    region(kind = dev.kuml.ui.RegionKind.Content) { }
                    dialog(title = "D", returnFocusTo = dev.kuml.ui.FocusTarget.ScreenStart) { }
                }
                screen(title = "N", device = null, showTitle = null, id = null, a11y = null) { }
            }
        val screen = model.screens[0]
        screen.device shouldBe v1.screenDevice
        screen.showTitle shouldBe v1.screenShowTitle
        screen.state shouldBe v1.screenState
        val region = screen.regions.single()
        region.align shouldBe v1.alignRegion
        region.state shouldBe v1.state
        region.a11y shouldBe unresolved
        val dialog = screen.dialogs.single()
        dialog.open shouldBe v1.dialogOpen
        dialog.closeOnEscape shouldBe v1.dialogCloseOnEscape
        dialog.actions shouldBe v1.dialogActions
        dialog.initialFocus shouldBe v1.dialogInitialFocus
        dialog.state shouldBe v1.state
        model.screens[1].device shouldBe v1.screenDevice
    }

    @Test
    fun placeholderA11yIsInertAndStandardRolesAreNotCopied() {
        unresolved.role shouldBe A11yRole.Generic
        unresolved.focusable shouldBe false
        unresolved.decorative shouldBe false
        unresolved.headingLevel shouldBe null
        unresolved.label shouldBe null
    }
}
