package dev.kuml.ui.layout

import dev.kuml.ui.ActionEmphasis
import dev.kuml.ui.ActionIntent
import dev.kuml.ui.CrossAlign
import dev.kuml.ui.Device
import dev.kuml.ui.DialogActions
import dev.kuml.ui.Dimension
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

/** The login example of ADR-0019 6.1 without variants and patches (they come with wave 1c). */
internal fun loginModel(
    device: Device = Device.Desktop,
    emailError: String? = null,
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
                    notice(
                        message = "Ihr Konto wird nach drei Fehlversuchen kurz gesperrt.",
                        severity = Severity.Info,
                    )
                    form(
                        title = "Mit Konto anmelden",
                        layout = FormLayout.Stacked,
                        errorSummary = ErrorSummary.Top,
                    ) {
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
                        action(
                            label = "Passwort vergessen?",
                            emphasis = ActionEmphasis.Link,
                            target = reset,
                        )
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
                open = false,
            ) {
                text(content = "Haben Sie Ihr Passwort vergessen, fordern Sie einen Link zum Zurücksetzen an.")
                footer {
                    action(label = "Schließen", intent = ActionIntent.Primary, id = "close")
                }
            }
        }
    }
