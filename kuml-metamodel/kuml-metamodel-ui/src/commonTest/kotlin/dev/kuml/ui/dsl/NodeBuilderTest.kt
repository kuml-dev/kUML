package dev.kuml.ui.dsl

import dev.kuml.ui.ActionEmphasis
import dev.kuml.ui.ActionIntent
import dev.kuml.ui.AspectRatio
import dev.kuml.ui.BoxAlign
import dev.kuml.ui.CrossAlign
import dev.kuml.ui.DetailEntry
import dev.kuml.ui.Dimension
import dev.kuml.ui.Elevation
import dev.kuml.ui.ErrorSummary
import dev.kuml.ui.FieldKind
import dev.kuml.ui.FormLayout
import dev.kuml.ui.MainArrange
import dev.kuml.ui.PlaceholderKind
import dev.kuml.ui.SectionLayout
import dev.kuml.ui.SelectionMode
import dev.kuml.ui.Severity
import dev.kuml.ui.Spacing
import dev.kuml.ui.Trend
import dev.kuml.ui.TypeStyle
import dev.kuml.ui.UiAction
import dev.kuml.ui.UiBox
import dev.kuml.ui.UiCard
import dev.kuml.ui.UiChip
import dev.kuml.ui.UiColumn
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
import dev.kuml.ui.UiSize
import dev.kuml.ui.UiSpacer
import dev.kuml.ui.UiStat
import dev.kuml.ui.UiState
import dev.kuml.ui.UiText
import io.kotest.matchers.shouldBe
import kotlin.test.Test

class NodeBuilderTest {
    @Test
    fun section() {
        val n =
            nodeOf<UiSection> {
                section(
                    title = "T",
                    layout = grid(columns = 3),
                    align = CrossAlign.Center,
                    arrange = MainArrange.End,
                    spacing = Spacing.L,
                    padding = Spacing.Xs,
                    id = "s",
                    width = fill(weight = 2),
                    height = fixed(token = Dimension.M),
                    state = UiState.Loading,
                ) {
                    text(content = "a")
                    text(content = "b")
                }
            }
        n.title shouldBe "T"
        n.layout shouldBe SectionLayout.Grid(columns = 3)
        n.align shouldBe CrossAlign.Center
        n.arrange shouldBe MainArrange.End
        n.spacing shouldBe Spacing.L
        n.padding shouldBe Spacing.Xs
        n.id shouldBe "s"
        n.width shouldBe UiSize.Fill(weight = 2)
        n.height shouldBe UiSize.FixedToken(token = Dimension.M)
        n.state shouldBe UiState.Loading
        n.children.map { (it as UiText).content } shouldBe listOf("a", "b")
    }

    @Test
    fun divider() {
        val n = nodeOf<UiDivider> { divider(id = "d", width = fill()) }
        n.id shouldBe "d"
        n.width shouldBe UiSize.Fill(weight = 1)
        n.state shouldBe UiState.Default
    }

    @Test
    fun card() {
        val n =
            nodeOf<UiCard> {
                card(title = "C", elevation = Elevation.Raised, spacing = Spacing.Xl, padding = Spacing.None) {
                    text(content = "x")
                }
            }
        n.title shouldBe "C"
        n.elevation shouldBe Elevation.Raised
        n.spacing shouldBe Spacing.Xl
        n.padding shouldBe Spacing.None
        n.children.size shouldBe 1
    }

    @Test
    fun text() {
        val n = nodeOf<UiText> { text(content = "hello", style = TypeStyle.Caption) }
        n.content shouldBe "hello"
        n.style shouldBe TypeStyle.Caption
    }

    @Test
    fun icon() {
        nodeOf<UiIcon> { icon(name = "search") }.label shouldBe null
        val n = nodeOf<UiIcon> { icon(name = "search", label = "Search") }
        n.name shouldBe "search"
        n.label shouldBe "Search"
    }

    @Test
    fun imageAltIsMandatoryButMayBeNull() {
        nodeOf<UiImage> { image(alt = null) }.alt shouldBe null
        val n = nodeOf<UiImage> { image(alt = "Logo", ratio = AspectRatio.Square) }
        n.alt shouldBe "Logo"
        n.ratio shouldBe AspectRatio.Square
    }

    @Test
    fun placeholder() {
        val n = nodeOf<UiPlaceholder> { placeholder(label = "Revenue", kind = PlaceholderKind.Chart, ratio = AspectRatio.R4x3) }
        n.label shouldBe "Revenue"
        n.kind shouldBe PlaceholderKind.Chart
        n.ratio shouldBe AspectRatio.R4x3
    }

    @Test
    fun stat() {
        val n = nodeOf<UiStat> { stat(label = "Open", value = "42", delta = "+5", trend = Trend.Up) }
        n.label shouldBe "Open"
        n.value shouldBe "42"
        n.delta shouldBe "+5"
        n.trend shouldBe Trend.Up
        nodeOf<UiStat> { stat(label = "a", value = "b") }.trend shouldBe null
    }

    @Test
    fun notice() {
        val n = nodeOf<UiNotice> { notice(message = "Careful", severity = Severity.Warning, title = "Hey") }
        n.message shouldBe "Careful"
        n.severity shouldBe Severity.Warning
        n.title shouldBe "Hey"
    }

    @Test
    fun detailAndEntries() {
        val n =
            nodeOf<UiDetail> {
                detail(title = "Facts") {
                    entry(label = "A", value = "1", id = "ea")
                    entry(label = "B", value = "2")
                }
            }
        n.title shouldBe "Facts"
        n.entries.size shouldBe 2
        n.entries[0] shouldBe DetailEntry(id = "ea", label = "A", value = "1")
        n.entries[1].label shouldBe "B"
        n.entries[1].id.startsWith("~") shouldBe true
    }

    @Test
    fun form() {
        val n =
            nodeOf<UiForm> {
                form(
                    title = "F",
                    layout = FormLayout.Inline,
                    errorSummary = ErrorSummary.None,
                    align = CrossAlign.End,
                    spacing = Spacing.Xs,
                ) {
                    field(label = "one")
                    action(label = "two")
                }
            }
        n.title shouldBe "F"
        n.layout shouldBe FormLayout.Inline
        n.errorSummary shouldBe ErrorSummary.None
        n.align shouldBe CrossAlign.End
        n.spacing shouldBe Spacing.Xs
        n.children.size shouldBe 2
    }

    @Test
    fun fieldKinds() {
        val kinds =
            listOf(
                FieldKind.Text,
                FieldKind.Secret,
                FieldKind.Email,
                FieldKind.Number,
                FieldKind.Date,
                FieldKind.Multiline,
                FieldKind.Search,
                FieldKind.Choice(options = listOf("a", "b"), selection = SelectionMode.Multi, selected = listOf("a")),
                FieldKind.Toggle(on = true),
            )
        for (kind in kinds) {
            val n =
                nodeOf<UiField> {
                    field(label = "L", kind = kind, required = true, hint = "h", value = "v", placeholder = "p")
                }
            n.kind shouldBe kind
            n.required shouldBe true
            n.hint shouldBe "h"
            n.value shouldBe "v"
            n.placeholder shouldBe "p"
        }
    }

    @Test
    fun action() {
        lateinit var target: dev.kuml.ui.ScreenRef
        val model =
            ui(name = "m", lang = "en") {
                target = screen(title = "T", id = "t") { }
                screen(title = "S") {
                    action(
                        label = "Go",
                        intent = ActionIntent.Destructive,
                        emphasis = ActionEmphasis.Link,
                        target = target,
                        icon = "arrow",
                    )
                    action(label = "Plain")
                }
            }
        val content = model.screens[1].content()
        (content[0] as UiAction).let {
            it.label shouldBe "Go"
            it.intent shouldBe ActionIntent.Destructive
            it.emphasis shouldBe ActionEmphasis.Link
            it.target shouldBe "t"
            it.icon shouldBe "arrow"
        }
        (content[1] as UiAction).target shouldBe null
        (content[1] as UiAction).icon shouldBe null
    }

    @Test
    fun chip() {
        val n = nodeOf<UiChip> { chip(label = "Open", selectable = true, icon = "tag", state = UiState.Selected) }
        n.label shouldBe "Open"
        n.selectable shouldBe true
        n.icon shouldBe "tag"
        n.state shouldBe UiState.Selected
    }

    @Test
    fun layoutContainers() {
        val column =
            nodeOf<UiColumn> {
                column(
                    align = CrossAlign.Center,
                    arrange = MainArrange.End,
                    spacing = Spacing.L,
                    padding = Spacing.S,
                ) { text(content = "x") }
            }
        column.align shouldBe CrossAlign.Center
        column.arrange shouldBe MainArrange.End
        column.spacing shouldBe Spacing.L
        column.padding shouldBe Spacing.S
        column.children.size shouldBe 1

        val row = nodeOf<UiRow> { row(align = CrossAlign.End, arrange = MainArrange.SpaceBetween) { text(content = "a") } }
        row.align shouldBe CrossAlign.End
        row.arrange shouldBe MainArrange.SpaceBetween

        val box = nodeOf<UiBox> { box(align = BoxAlign.Center, padding = Spacing.M) { text(content = "a") } }
        box.align shouldBe BoxAlign.Center
        box.padding shouldBe Spacing.M
    }

    @Test
    fun spacer() {
        nodeOf<UiSpacer> { spacer() }.size shouldBe null
        val n = nodeOf<UiSpacer> { spacer(size = Spacing.L, width = fixed(dp = 8)) }
        n.size shouldBe Spacing.L
        n.width shouldBe UiSize.FixedDp(dp = 8)
    }

    @Test
    fun nestedChildrenKeepOrder() {
        val n =
            nodeOf<UiColumn> {
                column {
                    text(content = "1")
                    row {
                        text(content = "2")
                        text(content = "3")
                    }
                    text(content = "4")
                }
            }
        n.children.size shouldBe 3
        ((n.children[1]) as UiRow).children.map { (it as UiText).content } shouldBe listOf("2", "3")
    }
}
