package dev.kuml.ui.dsl.print

import dev.kuml.ui.ActionEmphasis
import dev.kuml.ui.ActionIntent
import dev.kuml.ui.CrossAlign
import dev.kuml.ui.Device
import dev.kuml.ui.DialogActions
import dev.kuml.ui.Dimension
import dev.kuml.ui.ElementRef
import dev.kuml.ui.Elevation
import dev.kuml.ui.ErrorSummary
import dev.kuml.ui.FieldKind
import dev.kuml.ui.FormLayout
import dev.kuml.ui.MainArrange
import dev.kuml.ui.RegionKind
import dev.kuml.ui.Severity
import dev.kuml.ui.Spacing
import dev.kuml.ui.UiModel
import dev.kuml.ui.UiState
import dev.kuml.ui.dsl.elementRef
import dev.kuml.ui.dsl.fixed
import dev.kuml.ui.dsl.ui

/** The detailed login example of ADR-0019 6.1 with its two variants (wave 1c), named arguments. */
internal fun loginExample(): UiModel =
    ui(name = "Konto", lang = "de") {
        val reset =
            screen(title = "Passwort zurücksetzen", id = "reset", device = Device.Desktop) {
                form(title = "Passwort zurücksetzen", layout = FormLayout.Stacked) {
                    field(label = "E-Mail", kind = FieldKind.Email, required = true)
                    action(label = "Link anfordern", intent = ActionIntent.Primary)
                }
            }

        screen(title = "Anmelden", device = Device.Desktop, showTitle = true) {
            lateinit var email: ElementRef
            lateinit var help: ElementRef

            region(kind = RegionKind.Content, align = CrossAlign.Center, padding = Spacing.L) {
                card(title = "Willkommen zurück", elevation = Elevation.Raised, width = fixed(token = Dimension.L)) {
                    notice(
                        message = "Ihr Konto wird nach drei Fehlversuchen kurz gesperrt.",
                        severity = Severity.Info,
                    )
                    form(
                        title = "Mit Konto anmelden",
                        layout = FormLayout.Stacked,
                        errorSummary = ErrorSummary.Top,
                    ) {
                        email =
                            field(
                                label = "E-Mail",
                                kind = FieldKind.Email,
                                required = true,
                                hint = "Die Adresse Ihres Kontos",
                                autocomplete = "username",
                            )
                        field(label = "Passwort", kind = FieldKind.Secret, required = true)
                        field(label = "Angemeldet bleiben", kind = FieldKind.Toggle(on = false))
                        action(label = "Anmelden", intent = ActionIntent.Primary)
                    }
                    row(arrange = MainArrange.SpaceBetween) {
                        action(
                            label = "Passwort vergessen?",
                            emphasis = ActionEmphasis.Link,
                            target = reset,
                        )
                        help =
                            action(
                                label = "Hilfe",
                                intent = ActionIntent.Secondary,
                                emphasis = ActionEmphasis.Link,
                            )
                    }
                }
            }

            val helpDialog =
                dialog(
                    title = "Hilfe zur Anmeldung",
                    returnFocusTo = help,
                    initialFocus = elementRef("close"),
                    actions = DialogActions.End,
                    closeOnEscape = true,
                    open = false,
                ) {
                    text(content = "Haben Sie Ihr Passwort vergessen, fordern Sie einen Link zum Zurücksetzen an.")
                    footer {
                        action(label = "Schließen", intent = ActionIntent.Primary, id = "close")
                    }
                }

            variant(name = "Fehler") {
                patch(target = email) { state = UiState.Error(message = "Zu dieser Adresse gibt es kein Konto.") }
            }
            variant(name = "Hilfe offen") {
                patch(target = helpDialog) { open = true }
            }
        }
    }
