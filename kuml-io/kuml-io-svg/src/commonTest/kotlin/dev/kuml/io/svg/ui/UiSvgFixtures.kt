package dev.kuml.io.svg.ui

import dev.kuml.ui.ActionEmphasis
import dev.kuml.ui.ActionIntent
import dev.kuml.ui.CollectionView
import dev.kuml.ui.CrossAlign
import dev.kuml.ui.Device
import dev.kuml.ui.DialogActions
import dev.kuml.ui.Dimension
import dev.kuml.ui.Elevation
import dev.kuml.ui.ErrorSummary
import dev.kuml.ui.FieldKind
import dev.kuml.ui.FocusTarget
import dev.kuml.ui.FormLayout
import dev.kuml.ui.MainArrange
import dev.kuml.ui.PlaceholderKind
import dev.kuml.ui.RegionKind
import dev.kuml.ui.RowDensity
import dev.kuml.ui.SectionLayout
import dev.kuml.ui.Severity
import dev.kuml.ui.Spacing
import dev.kuml.ui.Trend
import dev.kuml.ui.UiModel
import dev.kuml.ui.UiState
import dev.kuml.ui.dsl.elementRef
import dev.kuml.ui.dsl.fill
import dev.kuml.ui.dsl.fixed
import dev.kuml.ui.dsl.ui
import dev.kuml.ui.layout.UiLayout
import dev.kuml.ui.layout.UiLayoutResult

internal fun render(
    model: UiModel,
    textScale: Int = 100,
): Pair<UiLayoutResult, UiSvgResult> {
    val layout = UiLayout.layout(model = model, textScalePercent = textScale)
    return layout to UiSvgRenderer.render(model = model, layout = layout)
}

/** The login example of ADR-0019 6.1 (copy of the layout test fixture; desktop by default). */
internal fun loginModel(
    device: Device = Device.Desktop,
    emailError: String? = null,
    openDialog: Boolean = false,
): UiModel =
    ui(name = "Konto", lang = "de") {
        val reset =
            screen(title = "Passwort zurücksetzen", id = "reset", device = Device.Desktop) {
                form(title = "Passwort zurücksetzen", layout = FormLayout.Stacked) {
                    field(label = "E-Mail", kind = FieldKind.Email, required = true)
                    action(label = "Link anfordern", intent = ActionIntent.Primary)
                }
            }
        screen(title = "Anmelden", device = device, showTitle = true) {
            lateinit var help: dev.kuml.ui.ElementRef
            region(kind = RegionKind.Content, align = CrossAlign.Center, padding = Spacing.L) {
                card(title = "Willkommen zurück", elevation = Elevation.Raised, width = fixed(Dimension.L)) {
                    notice(message = "Ihr Konto wird nach drei Fehlversuchen kurz gesperrt.", severity = Severity.Info)
                    form(title = "Mit Konto anmelden", layout = FormLayout.Stacked, errorSummary = ErrorSummary.Top) {
                        field(
                            label = "E-Mail",
                            kind = FieldKind.Email,
                            required = true,
                            hint = "Die Adresse Ihres Kontos",
                            autocomplete = "username",
                            state = emailError?.let { UiState.Error(it) },
                        )
                        field(label = "Passwort", kind = FieldKind.Secret, required = true)
                        field(label = "Angemeldet bleiben", kind = FieldKind.Toggle(on = false))
                        action(label = "Anmelden", intent = ActionIntent.Primary)
                    }
                    row(arrange = MainArrange.SpaceBetween) {
                        action(label = "Passwort vergessen?", emphasis = ActionEmphasis.Link, target = reset)
                        help = action(label = "Hilfe", intent = ActionIntent.Secondary, emphasis = ActionEmphasis.Link)
                    }
                }
            }
            dialog(
                title = "Hilfe zur Anmeldung",
                returnFocusTo = help,
                initialFocus = elementRef("close"),
                actions = DialogActions.End,
                closeOnEscape = true,
                open = openDialog,
            ) {
                text(content = "Haben Sie Ihr Passwort vergessen, fordern Sie einen Link zum Zurücksetzen an.")
                footer { action(label = "Schließen", intent = ActionIntent.Primary, id = "close") }
            }
        }
    }

/** List screen: navigation, search, filter chips, a list collection with a selected row. */
internal fun listModel(device: Device = Device.Desktop): UiModel =
    ui(name = "Aufträge", lang = "de") {
        screen(title = "Aufträge", device = device, id = "orders") {
            region(kind = RegionKind.Header) { text(content = "Auftragsverwaltung") }
            region(kind = RegionKind.Navigation, label = "Hauptmenü") {
                action(label = "Aufträge", emphasis = ActionEmphasis.Link)
                action(label = "Kunden", emphasis = ActionEmphasis.Link)
                action(label = "Einstellungen", emphasis = ActionEmphasis.Link)
            }
            region(kind = RegionKind.Content, padding = Spacing.M, spacing = Spacing.M) {
                field(label = "Suche", kind = FieldKind.Search, placeholder = "Auftrag suchen")
                row(spacing = Spacing.S) {
                    chip(label = "Offen", selectable = true, id = "f-open", state = UiState.Selected)
                    chip(label = "Erledigt", selectable = true, id = "f-done")
                    chip(label = "Alle", selectable = true, id = "f-all", state = UiState.Disabled)
                }
                collection(title = "Offene Aufträge", presentation = CollectionView.List, rowTarget = null, density = RowDensity.Compact) {
                    col(header = "Titel")
                    col(header = "Kunde")
                    sampleRow("Heizung warten", "Müller GmbH", id = "o1")
                    sampleRow("Rohrbruch Keller", "Schmidt", id = "o2", state = UiState.Selected)
                    sampleRow("Zähler tauschen", "Weber & Söhne", id = "o3")
                }
                action(label = "Neuer Auftrag", intent = ActionIntent.Primary)
            }
        }
    }

/** Detail screen: detail block, stat row, image, notice, destructive action. */
internal fun detailModel(device: Device = Device.Desktop): UiModel =
    ui(name = "Auftrag", lang = "de") {
        screen(title = "Auftrag 4711", device = device, id = "order") {
            region(kind = RegionKind.Content, padding = Spacing.M, spacing = Spacing.M) {
                notice(message = "Dieser Auftrag wartet auf Freigabe.", severity = Severity.Warning, title = "Freigabe")
                section(title = "Stammdaten", layout = SectionLayout.Stack) {
                    detail(title = "Kunde") {
                        entry(label = "Name", value = "Müller GmbH")
                        entry(label = "Ort", value = "Braunschweig")
                        entry(label = "Telefon", value = "0531 12345")
                    }
                }
                row(spacing = Spacing.M) {
                    stat(label = "Dauer", value = "3 h", delta = "+10 %", trend = Trend.Up)
                    stat(label = "Material", value = "120 €", trend = Trend.Flat)
                }
                image(alt = "Foto der Anlage")
                row(spacing = Spacing.S) {
                    action(label = "Freigeben", intent = ActionIntent.Primary)
                    action(label = "Löschen", intent = ActionIntent.Destructive)
                    action(label = "Zurück", intent = ActionIntent.Secondary)
                }
            }
        }
    }

/** Form screen: every field kind, an error, a disabled field, an error summary. */
internal fun formModel(device: Device = Device.Desktop): UiModel =
    ui(name = "Formular", lang = "en") {
        screen(title = "New customer", device = device, id = "form") {
            region(kind = RegionKind.Content, padding = Spacing.M) {
                form(title = "Customer", layout = FormLayout.Stacked, errorSummary = ErrorSummary.Top) {
                    field(label = "Name", required = true, state = UiState.Error("Name is missing"))
                    field(label = "E-mail", kind = FieldKind.Email, hint = "Work address", value = "ada@example.org")
                    field(label = "Password", kind = FieldKind.Secret, value = "secret")
                    field(label = "Age", kind = FieldKind.Number, placeholder = "0")
                    field(label = "Birthday", kind = FieldKind.Date, placeholder = "YYYY-MM-DD")
                    field(label = "Notes", kind = FieldKind.Multiline, value = "Prefers morning appointments.")
                    field(label = "Role", kind = FieldKind.Choice(options = listOf("a", "b"), selected = listOf("a")))
                    field(label = "Active", kind = FieldKind.Toggle(on = true))
                    field(label = "Newsletter", kind = FieldKind.Toggle(on = false), state = UiState.Disabled)
                    field(label = "Company", value = "Locked", state = UiState.Disabled)
                    field(label = "City", state = UiState.Focused, placeholder = "City")
                    row(spacing = Spacing.S) {
                        action(label = "Save", intent = ActionIntent.Primary)
                        action(label = "Cancel")
                    }
                }
            }
        }
    }

/** Dashboard: stats grid, cards, table, tabs, placeholders. */
internal fun dashboardModel(device: Device = Device.Desktop): UiModel =
    ui(name = "Dashboard", lang = "en") {
        screen(title = "Dashboard", device = device, id = "dash") {
            region(kind = RegionKind.Navigation, label = "Main") {
                action(label = "Home", emphasis = ActionEmphasis.Link)
                action(label = "Reports", emphasis = ActionEmphasis.Link)
            }
            region(kind = RegionKind.Content, padding = Spacing.M, spacing = Spacing.M) {
                section(title = "Overview", layout = SectionLayout.Grid(3)) {
                    stat(label = "Users", value = "1,204", delta = "+4%", trend = Trend.Up)
                    stat(label = "Orders", value = "88", delta = "-2%", trend = Trend.Down)
                    stat(label = "Errors", value = "0", trend = Trend.Flat)
                }
                tabs(label = "Views") {
                    tab(label = "Sales", selected = true) {
                        placeholder(label = "Sales chart", kind = PlaceholderKind.Chart)
                    }
                    tab(label = "Regions") { placeholder(label = "Map", kind = PlaceholderKind.Map) }
                }
                collection(title = "Top customers", presentation = CollectionView.Table) {
                    col(header = "Name", width = fill(2))
                    col(header = "Orders", width = fixed(Dimension.S))
                    sampleRow("Ada Lovelace", "36")
                    sampleRow("Grace Hopper", "85")
                }
                collection(title = "Cards", presentation = CollectionView.Cards) {
                    col(header = "A")
                    col(header = "B")
                    sampleRow("one", "uno")
                    sampleRow("two", "dos", state = UiState.Selected)
                }
            }
        }
    }

/** One screen with every state of the state matrix and an open dialog. */
internal fun statesModel(): UiModel =
    ui(name = "States", lang = "en") {
        screen(title = "States", device = Device.Desktop, id = "states") {
            region(kind = RegionKind.Content, padding = Spacing.M, spacing = Spacing.S) {
                card(title = "Loading card", state = UiState.Loading, id = "c-load") { text(content = "hidden while loading") }
                card(title = "Error card", state = UiState.Error("Card failed"), id = "c-err") { text(content = "body") }
                card(title = "Empty card", state = UiState.Empty, id = "c-empty") {}
                action(label = "Disabled", state = UiState.Disabled, id = "a-dis")
                action(label = "Focused", state = UiState.Focused, id = "a-foc")
                action(label = "Link disabled", emphasis = ActionEmphasis.Link, state = UiState.Disabled, id = "l-dis")
                chip(label = "Picked", selectable = true, state = UiState.Selected, id = "chip-sel")
                collection(title = "Empty list", presentation = CollectionView.List, state = UiState.Empty, id = "col-empty") {
                    col(header = "A")
                }
                collection(
                    title = "Broken list",
                    presentation = CollectionView.List,
                    state = UiState.Error("Server down"),
                    id = "col-err",
                ) {
                    col(header = "A")
                }
                collection(title = "Loading list", presentation = CollectionView.List, state = UiState.Loading, id = "col-load") {
                    col(header = "A")
                }
                field(label = "Disabled field", value = "x", state = UiState.Disabled, id = "f-dis")
                field(label = "Focused field", placeholder = "p", state = UiState.Focused, id = "f-foc")
                field(label = "Error field", state = UiState.Error("Bad"), id = "f-err")
            }
            dialog(title = "Open dialog", returnFocusTo = FocusTarget.ScreenStart, open = true, id = "dlg") {
                text(content = "Sure?")
                footer {
                    action(label = "Yes", intent = ActionIntent.Primary)
                    action(label = "No")
                }
            }
        }
    }

/** A model that uses most building blocks (copy of the layout test kitchen sink). */
internal fun kitchenSink(device: Device = Device.Desktop): UiModel =
    ui(name = "sink", lang = "en") {
        screen(title = "Sink", device = device, id = "sink") {
            region(kind = RegionKind.Header) { text(content = "Header text") }
            region(kind = RegionKind.Navigation, label = "Main") {
                action(label = "Home", emphasis = ActionEmphasis.Link)
                action(label = "Settings", emphasis = ActionEmphasis.Link)
            }
            region(kind = RegionKind.Content, padding = Spacing.M) {
                section(title = "Overview", layout = SectionLayout.Grid(3)) {
                    stat(label = "Users", value = "1,204", delta = "+4%", trend = Trend.Up)
                    stat(label = "Open", value = "12")
                }
                notice(message = "Something to know.", severity = Severity.Success, title = "Done")
                notice(message = "Danger.", severity = Severity.Error)
                form(title = "Edit", layout = FormLayout.TwoColumn, errorSummary = ErrorSummary.Top) {
                    field(label = "Name", required = true, state = UiState.Error("missing"))
                    field(label = "Mail", kind = FieldKind.Email, hint = "work address")
                    field(label = "Active", kind = FieldKind.Toggle(on = true))
                    action(label = "Save", intent = ActionIntent.Primary)
                }
                collection(title = "People", presentation = CollectionView.Table) {
                    col(header = "Name")
                    col(header = "City")
                    sampleRow("Ada Lovelace", "London")
                }
                tabs(label = "Tabs") {
                    tab(label = "One", selected = true) { text(content = "panel one") }
                    tab(label = "Two", state = UiState.Disabled) { text(content = "panel two") }
                }
                row(align = CrossAlign.Center) {
                    chip(label = "Tag", selectable = true)
                    chip(label = "Other")
                    icon(name = "star", label = "Star")
                    icon(name = "info")
                    spacer()
                    action(label = "Go", icon = "arrow")
                }
                column {
                    divider()
                    placeholder(label = "Chart")
                    box { text(content = "overlay") }
                }
            }
            region(kind = RegionKind.Footer) { text(content = "Footer", style = dev.kuml.ui.TypeStyle.Caption) }
        }
    }

internal val EVIL_TEXTS: List<String> =
    listOf(
        "\"><script>alert(1)</script>",
        "]]> end",
        "&amp; &lt;b&gt;",
        "nul\u0000byte",
        "lone \uD800 surrogate",
        "javascript:alert(1)",
        "x\" onload=\"alert(1)",
        "bell\u0007 and \uFFFE",
    )

/** Every label of the model is hostile. */
internal fun evilModel(): UiModel =
    ui(name = "evil", lang = "en") {
        screen(title = EVIL_TEXTS[0], device = Device.Desktop, id = "evil") {
            region(kind = RegionKind.Content, label = EVIL_TEXTS[6]) {
                text(content = EVIL_TEXTS[1])
                field(label = EVIL_TEXTS[2], placeholder = EVIL_TEXTS[3], value = null, hint = EVIL_TEXTS[4])
                action(label = EVIL_TEXTS[5], intent = ActionIntent.Primary)
                notice(message = EVIL_TEXTS[7], severity = Severity.Error, title = EVIL_TEXTS[0])
                image(alt = EVIL_TEXTS[6])
                chip(label = EVIL_TEXTS[2], selectable = true)
            }
        }
    }

/** A very narrow column with an overlong word: UI-LAY-001. */
internal fun overflowModel(): UiModel =
    ui(name = "overflow", lang = "en") {
        screen(title = "Overflow", device = Device.Desktop, id = "ovf") {
            region(kind = RegionKind.Content) {
                column(width = fixed(Dimension.Xs)) { text(content = "a".repeat(100), id = "long") }
            }
        }
    }
