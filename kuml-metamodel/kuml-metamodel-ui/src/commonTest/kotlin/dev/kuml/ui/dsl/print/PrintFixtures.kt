package dev.kuml.ui.dsl.print

import dev.kuml.ui.A11yRole
import dev.kuml.ui.ActionEmphasis
import dev.kuml.ui.ActionIntent
import dev.kuml.ui.AspectRatio
import dev.kuml.ui.BoxAlign
import dev.kuml.ui.CollectionView
import dev.kuml.ui.CrossAlign
import dev.kuml.ui.Device
import dev.kuml.ui.DialogActions
import dev.kuml.ui.Dimension
import dev.kuml.ui.ElementRef
import dev.kuml.ui.Elevation
import dev.kuml.ui.ErrorSummary
import dev.kuml.ui.FieldKind
import dev.kuml.ui.FocusTarget
import dev.kuml.ui.FormLayout
import dev.kuml.ui.HAlign
import dev.kuml.ui.LiveRegion
import dev.kuml.ui.MainArrange
import dev.kuml.ui.PlaceholderKind
import dev.kuml.ui.RegionKind
import dev.kuml.ui.RowDensity
import dev.kuml.ui.SelectionMode
import dev.kuml.ui.Severity
import dev.kuml.ui.Spacing
import dev.kuml.ui.Trend
import dev.kuml.ui.TypeStyle
import dev.kuml.ui.UiModel
import dev.kuml.ui.UiState
import dev.kuml.ui.dsl.a11y
import dev.kuml.ui.dsl.elementRef
import dev.kuml.ui.dsl.fill
import dev.kuml.ui.dsl.fixed
import dev.kuml.ui.dsl.grid
import dev.kuml.ui.dsl.screenRef
import dev.kuml.ui.dsl.ui

/** ADR-0019 6.3a: stats in a grid section, plus a navigation and a footer region around the content. */
internal fun dashboardExample(): UiModel =
    ui(name = "Support", lang = "de") {
        screen(title = "Dashboard") {
            region(kind = RegionKind.Header, label = "Kopfzeile") {
                row(arrange = MainArrange.SpaceBetween, align = CrossAlign.Center) {
                    text(content = "Support-Dashboard")
                    action(label = "Abmelden", emphasis = ActionEmphasis.Link)
                }
            }
            region(kind = RegionKind.Navigation) {
                row {
                    action(label = "Übersicht", intent = ActionIntent.Primary)
                    action(label = "Tickets")
                    action(label = "Berichte")
                }
            }
            region(kind = RegionKind.Content) {
                section(title = "Übersicht", layout = grid(columns = 3)) {
                    stat(label = "Offene Tickets", value = "42", delta = "+5", trend = Trend.Up)
                    stat(label = "Median-Antwortzeit", value = "3,2 h", delta = "−0,4 h", trend = Trend.Down)
                    stat(label = "Zufriedenheit", value = "94 %", trend = Trend.Flat)
                }
                section(title = "Verlauf") {
                    placeholder(label = "Tickets pro Woche", kind = PlaceholderKind.Chart, ratio = AspectRatio.R4x3)
                    placeholder(label = "Standorte", kind = PlaceholderKind.Map)
                }
                notice(message = "Wartung am Sonntag.", severity = Severity.Warning, title = "Hinweis")
                notice(message = "Alle Systeme laufen.", severity = Severity.Success)
                notice(message = "Datenbank nicht erreichbar.", severity = Severity.Error)
            }
            region(kind = RegionKind.Footer) {
                text(content = "Stand: heute", style = TypeStyle.Caption)
            }
        }
    }

/** ADR-0019 6.3b: tabs with a table collection (rowTarget back to an earlier screen), chips and an image. */
internal fun tabsExample(): UiModel =
    ui(name = "Tickets", lang = "de") {
        val detailScreen =
            screen(title = "Ticket") {
                detail(title = "Eckdaten") {
                    entry(label = "Status", value = "Offen")
                    entry(label = "Priorität", value = "Hoch", id = "prio")
                }
            }
        screen(title = "Ticketliste") {
            tabs(label = "Ansicht") {
                tab(label = "Liste", selected = true) {
                    collection(
                        title = "Tickets",
                        presentation = CollectionView.Table,
                        density = RowDensity.Compact,
                        rowTarget = detailScreen,
                    ) {
                        col(header = "Titel", width = fill(weight = 3))
                        col(header = "Status", width = fixed(token = Dimension.S), align = HAlign.Center)
                        col(header = "Aufwand", width = fixed(dp = 120), align = HAlign.End)
                        sampleRow("Login schlägt fehl", "Offen", "2 h")
                        sampleRow("Export hängt", "In Arbeit", "5 h", state = UiState.Selected)
                        whenEmpty { text(content = "Keine Tickets gefunden.") }
                        whenLoading { text(content = "Lädt ...") }
                        whenError { notice(message = "Laden fehlgeschlagen.", severity = Severity.Error) }
                    }
                }
                tab(label = "Filter", icon = "filter") {
                    chip(label = "Offen", selectable = true)
                    chip(label = "Alle", icon = "list")
                    image(alt = "Beispieldiagramm")
                    image(alt = null)
                }
                tab(label = "Archiv", state = UiState.Disabled) {
                    text(content = "Leer")
                }
            }
        }
    }

/** Every field kind and every basic container, inside forms. */
internal fun formExample(): UiModel =
    ui(name = "Formular", lang = "de") {
        screen(title = "Profil bearbeiten") {
            form(title = "Profil", layout = FormLayout.TwoColumn, errorSummary = ErrorSummary.None, spacing = Spacing.L) {
                field(label = "Name", hint = "Vor- und Nachname", value = "Max", placeholder = "Name", required = true)
                field(label = "E-Mail", kind = FieldKind.Email, autocomplete = "username")
                field(label = "Kein Vorschlag", kind = FieldKind.Email, autocomplete = "")
                field(label = "Passwort", kind = FieldKind.Secret)
                field(label = "Alter", kind = FieldKind.Number, state = UiState.Disabled)
                field(label = "Geburtstag", kind = FieldKind.Date)
                field(label = "Bio", kind = FieldKind.Multiline, state = UiState.Error(message = "Zu lang"))
                field(label = "Suche", kind = FieldKind.Search, state = UiState.Focused)
                field(
                    label = "Rolle",
                    kind = FieldKind.Choice(options = listOf("Admin", "Nutzer"), selected = listOf("Nutzer")),
                )
                field(
                    label = "Interessen",
                    kind =
                        FieldKind.Choice(
                            options = listOf("A", "B", "C"),
                            selection = SelectionMode.Multi,
                            selected = listOf("A", "C"),
                        ),
                )
                field(label = "Leer", kind = FieldKind.Choice(options = emptyList()))
                field(label = "Newsletter", kind = FieldKind.Toggle(on = true))
                field(label = "Autocomplete", autocomplete = "name")
                divider()
                row(spacing = Spacing.S, padding = Spacing.Xs) {
                    action(label = "Speichern", intent = ActionIntent.Primary)
                    action(label = "Löschen", intent = ActionIntent.Destructive, icon = "trash", state = UiState.Disabled)
                    spacer(size = Spacing.L)
                    spacer()
                }
                column(align = CrossAlign.End, arrange = MainArrange.Center) {
                    text(content = "Hinweis")
                    box(align = BoxAlign.BottomEnd, padding = Spacing.S) {
                        icon(name = "info", label = "Information")
                        icon(name = "decor")
                    }
                }
            }
        }
    }

/** Explicit ids, forward and backward references, handles for elements and screens. */
internal fun referencesExample(): UiModel =
    ui(name = "Verweise", lang = "de") {
        val first =
            screen(title = "Erster", id = "start") {
                lateinit var helpLink: ElementRef
                action(label = "Zum zweiten", target = screenRef(id = "zweiter"))
                helpLink = action(label = "Hilfe", emphasis = ActionEmphasis.Link)
                action(label = "Selbst", target = screenRef(id = "start"))
                dialog(title = "Dialog", returnFocusTo = helpLink, initialFocus = elementRef(id = "ok")) {
                    text(content = "Text")
                    footer { action(label = "OK", id = "ok") }
                }
                dialog(title = "Zweiter Dialog", returnFocusTo = FocusTarget.ScreenStart, open = true) {
                    text(content = "Anderer Text")
                }
            }
        screen(title = "Zweiter") {
            val a = action(label = "Zurück", target = first)
            dialog(title = "Fokus", returnFocusTo = a) {
                text(content = "x")
            }
            form(title = "Nachträglich") {
                field(label = "Zielfeld")
            }
            action(label = "Zum Feld", target = first)
            dialog(title = "Noch ein Dialog", returnFocusTo = elementRef(id = "zweiter.nachtraeglich.zielfeld")) {
                text(content = "y")
            }
        }
    }

/** Accessibility overrides on every kind of owner. */
internal fun a11yExample(): UiModel =
    ui(name = "A11y", lang = "de") {
        screen(title = "Zugänglich", a11y = a11y(label = "Eigener Name", description = "Beschreibung")) {
            region(kind = RegionKind.Header, a11y = a11y(role = A11yRole.Region)) {
                text(content = "Kopf", a11y = a11y(hidden = true))
            }
            region(kind = RegionKind.Content) {
                section(title = "Abschnitt", a11y = a11y(role = A11yRole.Group, tabIndex = 2)) {
                    action(label = "Los", a11y = a11y(focusable = false, readingOrder = 3))
                    notice(message = "Live", severity = Severity.Info, a11y = a11y(liveRegion = LiveRegion.Polite))
                }
                form { field(label = "Ohne Titel") }
                form(title = "Mit Titel", a11y = a11y(label = "Anderer Formularname")) { field(label = "Feld") }
                form(a11y = a11y(label = "Formularname ohne Titel")) { field(label = "Feld 2") }
                column(state = UiState.Default, a11y = a11y(role = A11yRole.List)) { text(content = "Eintrag") }
                action(label = "Laden", state = UiState.Loading)
            }
            dialog(title = "Dialog", returnFocusTo = FocusTarget.ScreenStart, a11y = a11y(role = A11yRole.AlertDialog)) {
                text(content = "Warnung")
            }
        }
    }

/** Strings with every character the printer has to escape. */
internal fun escapeExample(): UiModel =
    ui(name = "Zitat \"A\" \$name", lang = "de") {
        screen(title = "Sonder\\zeichen \${x}") {
            text(content = "Zeile 1\nZeile 2\r\n\tTab \"zitiert\" \\ \$preis \${preis}")
            text(content = "Emoji \uD83D\uDE00 und Umlaute äöüß")
            text(content = "Steuer \u0001\u0007 \u007F \u0085 \u2028\u2029\uFEFF Waise \uD83D allein \uDE00 hinten")
            text(content = "")
            field(label = "Wert", hint = "He said \"hi\"", value = "\$1", placeholder = "\\")
            field(label = "Wahl", kind = FieldKind.Choice(options = listOf("a\"b", "c\$d")))
            image(alt = "Bild \"1\"")
            notice(message = "Fehler: \"x\"", title = "T\$")
            collection(title = "Zellen") {
                col(header = "Spalte \"1\"")
                sampleRow("a\nb", state = UiState.Selected)
            }
            action(label = "OK", state = UiState.Loading)
            field(label = "Fehlerfeld", state = UiState.Error(message = "Das ist \"falsch\"\n\$"))
        }
    }

/** Id collisions: derived suffixes, explicit ids shadowing derived ones, nested explicit parents. */
internal fun idsExample(): UiModel =
    ui(name = "Ids", lang = "de") {
        screen(title = "Foo") {
            action(label = "Gleich")
            action(label = "Gleich")
            section(title = "Eltern", id = "eltern") {
                action(label = "Kind")
                text(content = "ohne Label")
            }
            section(title = "Content") { text(content = "x") }
            action(label = "Anmelden", id = "anmelden")
        }
        screen(title = "Anmelden", id = "foo") {
            action(label = "Rein")
        }
        screen(title = "Foo") {
            action(label = "Foo-Zwei")
        }
        screen(title = "Gleich", id = "gleich") {
            action(label = "Eins")
        }
        screen(title = "Gleich") {
            action(label = "Zwei")
        }
    }

/** Empty and region-only screens. */
internal fun emptyExample(): UiModel =
    ui(name = "Leer", lang = "de") {
        screen(title = "Leerer Screen") { }
        screen(title = "Nur Kopf", device = Device.Phone, showTitle = false) {
            region(kind = RegionKind.Header) { text(content = "Kopf") }
        }
        screen(title = "Inhalt und Dialog") {
            text(content = "Inhalt")
            dialog(title = "Leerer Dialog", returnFocusTo = FocusTarget.ScreenStart) { }
        }
        screen(title = "Zwei Inhalte") {
            region(kind = RegionKind.Content, label = "Haupt") { text(content = "a") }
            region(kind = RegionKind.Footer) { }
        }
    }

/** Dialog parameters other than the defaults. */
internal fun dialogExample(): UiModel =
    ui(name = "Dialoge", lang = "de") {
        screen(title = "Dialogseite") {
            dialog(
                title = "Löschen?",
                returnFocusTo = FocusTarget.ScreenStart,
                actions = DialogActions.Stretch,
                closeOnEscape = false,
                open = true,
                spacing = Spacing.S,
                padding = Spacing.Xl,
                state = UiState.Loading,
            ) {
                section(title = "Inhalt") { text(content = "Sicher?") }
                footer {
                    text(content = "Nicht umkehrbar", style = TypeStyle.Caption)
                    action(label = "Abbrechen")
                    action(label = "Löschen", intent = ActionIntent.Destructive)
                }
            }
        }
    }

/** Sizes, states and layout parameters on containers. */
internal fun layoutExample(): UiModel =
    ui(name = "Layout", lang = "de") {
        screen(title = "Layoutseite") {
            region(
                kind = RegionKind.Content,
                align = CrossAlign.Center,
                arrange = MainArrange.SpaceBetween,
                spacing = Spacing.L,
                padding = Spacing.None,
                width = fill(weight = 2),
                height = fixed(dp = 600),
                state = UiState.Loading,
            ) {
                card(title = "Karte", elevation = Elevation.Raised, align = CrossAlign.Start, spacing = Spacing.Xs, state = UiState.Empty) {
                    text(content = "Breit", width = fill(), height = fixed(token = Dimension.Xl))
                }
                section(
                    title = "Raster",
                    layout = grid(columns = 2),
                    align = CrossAlign.End,
                    arrange = MainArrange.End,
                    spacing = Spacing.None,
                    padding = Spacing.S,
                    state = UiState.Error(message = "Teilweise"),
                ) {
                    text(content = "Eins")
                    divider(width = fixed(dp = 3), height = fixed(dp = 1))
                }
                detail(title = "Leer", state = UiState.Empty) { }
                stat(label = "Zahl", value = "1", state = UiState.Loading)
                placeholder(label = "Bild", state = UiState.Error(message = "Nicht ladbar"))
                collection(presentation = CollectionView.Cards, state = UiState.Disabled) { }
                tabs { }
            }
        }
    }

/** Every fixture by name, for the tests that run over all of them. */
internal fun allPrintFixtures(): Map<String, () -> UiModel> =
    mapOf(
        "login" to ::loginExample,
        "dashboard" to ::dashboardExample,
        "tabs" to ::tabsExample,
        "form" to ::formExample,
        "references" to ::referencesExample,
        "a11y" to ::a11yExample,
        "escape" to ::escapeExample,
        "ids" to ::idsExample,
        "empty" to ::emptyExample,
        "dialog" to ::dialogExample,
        "layout" to ::layoutExample,
        "variants" to ::variantsExample,
    )

/** Variants (wave 1c): screen state only, an empty variant, tab selection, a sample row, state plus open on a dialog. */
internal fun variantsExample(): UiModel =
    ui(name = "Varianten", lang = "de") {
        screen(title = "Varianten") {
            lateinit var nameField: ElementRef
            lateinit var views: ElementRef
            lateinit var closed: ElementRef
            region(kind = RegionKind.Content) {
                nameField = field(label = "Name")
                views =
                    tabs(label = "Ansicht") {
                        tab(label = "Offen") { text(content = "Offene Tickets") }
                        closed = tab(label = "Geschlossen") { text(content = "Geschlossene Tickets") }
                    }
                collection(title = "Liste") {
                    col(header = "Titel")
                    sampleRow("Eins", id = "row-eins")
                    sampleRow("Zwei", id = "row-zwei")
                }
            }
            val confirm =
                dialog(title = "Bestätigen", returnFocusTo = FocusTarget.ScreenStart) {
                    text(content = "Sicher?")
                }
            variant(name = "error", screenState = UiState.Error(message = "Server \"nicht\" erreichbar")) { }
            variant(name = "loading", screenState = UiState.Loading) { }
            variant(name = "Zweiter Tab") { patch(target = views) { selectedTab = closed } }
            variant(name = "Zeile gewählt") { patch(target = elementRef("row-zwei")) { state = UiState.Selected } }
            variant(name = "Bestätigen") {
                patch(target = confirm) {
                    state = UiState.Loading
                    open = true
                }
                patch(target = nameField) { state = UiState.Error(message = "Pflichtfeld") }
            }
            variant(name = "leer") { }
        }
    }
