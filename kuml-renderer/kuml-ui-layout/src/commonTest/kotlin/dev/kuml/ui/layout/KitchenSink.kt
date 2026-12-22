package dev.kuml.ui.layout

import dev.kuml.ui.CollectionView
import dev.kuml.ui.CrossAlign
import dev.kuml.ui.Device
import dev.kuml.ui.Dimension
import dev.kuml.ui.ErrorSummary
import dev.kuml.ui.FieldKind
import dev.kuml.ui.FormLayout
import dev.kuml.ui.RegionKind
import dev.kuml.ui.SectionLayout
import dev.kuml.ui.Severity
import dev.kuml.ui.Spacing
import dev.kuml.ui.Trend
import dev.kuml.ui.UiModel
import dev.kuml.ui.UiState
import dev.kuml.ui.dsl.fill
import dev.kuml.ui.dsl.fixed
import dev.kuml.ui.dsl.ui

/** A model that uses most building blocks, for the geometry property test. */
internal fun kitchenSink(device: Device = Device.Desktop): UiModel =
    ui(name = "sink", lang = "en") {
        screen(title = "Sink", device = device, id = "sink") {
            region(kind = RegionKind.Header) {
                text(content = "Header text")
            }
            region(kind = RegionKind.Navigation, label = "Main") {
                action(label = "Home", emphasis = dev.kuml.ui.ActionEmphasis.Link)
                action(label = "Settings", emphasis = dev.kuml.ui.ActionEmphasis.Link)
            }
            region(kind = RegionKind.Content, padding = Spacing.M) {
                section(title = "Overview", layout = SectionLayout.Grid(3)) {
                    stat(label = "Users", value = "1,204", delta = "+4%", trend = Trend.Up)
                    stat(label = "Orders", value = "88", delta = "-2%", trend = Trend.Down)
                    stat(label = "Errors", value = "0", trend = Trend.Flat)
                    stat(label = "Open", value = "12")
                }
                notice(
                    message = "Something to know that is a bit longer than a single line of text.",
                    severity = Severity.Warning,
                    title = "Heads up",
                )
                form(title = "Edit", layout = FormLayout.TwoColumn, errorSummary = ErrorSummary.Top) {
                    field(label = "Name", required = true, state = UiState.Error("missing"))
                    field(label = "Mail", kind = FieldKind.Email, hint = "work address")
                    field(label = "Notes", kind = FieldKind.Multiline)
                    field(label = "Active", kind = FieldKind.Toggle(on = true))
                    field(label = "Role", kind = FieldKind.Choice(options = listOf("a", "b")))
                    action(label = "Save", intent = dev.kuml.ui.ActionIntent.Primary)
                }
                collection(title = "People", presentation = CollectionView.Table) {
                    col(header = "Name", width = fill(2))
                    col(header = "Age", width = fixed(Dimension.Xs))
                    col(header = "City")
                    sampleRow("Ada Lovelace", "36", "London")
                    sampleRow("Grace Hopper", "85", "New York")
                }
                collection(title = "Cards", presentation = CollectionView.Cards) {
                    col(header = "A")
                    col(header = "B")
                    sampleRow("one", "uno")
                    sampleRow("two", "dos")
                    sampleRow("three", "tres")
                }
                collection(title = "List", presentation = CollectionView.List) {
                    col(header = "A")
                    col(header = "B")
                    sampleRow("x", "y")
                }
                tabs(label = "Tabs") {
                    tab(label = "One", selected = true) { text(content = "panel one") }
                    tab(label = "Two") { text(content = "panel two") }
                }
                detail(title = "Detail") {
                    entry(label = "Key", value = "Value")
                    entry(label = "Other", value = "Another value")
                }
                row(align = CrossAlign.Center) {
                    chip(label = "Tag", selectable = true)
                    chip(label = "Other")
                    icon(name = "star", label = "Star")
                    spacer()
                    action(label = "Go")
                }
                column {
                    divider()
                    image(alt = "Alt")
                    placeholder(label = "Chart")
                    box {
                        text(content = "overlay")
                    }
                }
            }
            region(kind = RegionKind.Footer) {
                text(content = "Footer", style = dev.kuml.ui.TypeStyle.Caption)
            }
            dialog(
                title = "Confirm",
                returnFocusTo = dev.kuml.ui.FocusTarget.ScreenStart,
            ) {
                text(content = "Really?")
                footer {
                    action(label = "Yes", intent = dev.kuml.ui.ActionIntent.Primary)
                    action(label = "No")
                }
            }
        }
    }
