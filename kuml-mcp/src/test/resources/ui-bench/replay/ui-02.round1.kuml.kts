ui(name = "Registrierung", lang = "de") {
    screen(title = "Registrieren", id = "start") {
        region(kind = RegionKind.Content) {
            form(title = "Neu hier") {
                field(label = "E-Mail", kind = FieldKind.Email, required = true, autocomplete = "username", id = "email")
                action(label = "Weiter", intent = ActionIntent.Primary)
            }
        }
    }
}
