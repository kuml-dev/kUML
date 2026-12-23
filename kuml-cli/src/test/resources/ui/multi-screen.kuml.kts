// Two screens, two variants and a dialog: kuml render writes one image per screen, variant and dialog.
ui(name = "Konto", lang = "de") {
    screen(title = "Anmelden", id = "anmelden") {
        lateinit var email: ElementRef
        lateinit var help: ElementRef
        region(kind = RegionKind.Content) {
            form(title = "Anmelden") {
                email = field(label = "E-Mail", kind = FieldKind.Email, required = true, autocomplete = "username", id = "email")
                action(label = "Anmelden", intent = ActionIntent.Primary)
            }
        }
        help = dialog(title = "Hilfe", returnFocusTo = FocusTarget.ScreenStart, id = "hilfe") { text(content = "Hilfetext"); action(label = "Schließen") }
        variant(name = "Fehler") { patch(target = email) { state = UiState.Error(message = "Kein Konto") } }
        variant(name = "Hilfe offen") { patch(target = help) { open = true } }
    }
    screen(title = "Start", id = "start") {
        region(kind = RegionKind.Content) { text(content = "Willkommen") }
    }
}
