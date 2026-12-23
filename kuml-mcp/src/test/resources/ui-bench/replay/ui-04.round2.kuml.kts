ui(name = "Profil", lang = "de") {
    screen(title = "Profil", id = "start") {
        region(kind = RegionKind.Content) {
            form(title = "Daten") {
                field(label = "E-Mail", kind = FieldKind.Email, required = true, autocomplete = "username", id = "email")
                action(label = "Weiter", intent = ActionIntent.Primary)
            }
        }
    }
}
