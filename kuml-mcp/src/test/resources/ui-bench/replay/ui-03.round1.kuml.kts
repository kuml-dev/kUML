ui(name = "Tickets", lang = "de") {
    screen(title = "Tickets", id = "start") {
        region(kind = RegionKind.Content) {
            form(title = "Suche") {
                field(label = "E-Mail", kind = FieldKind.Email, required = true, autocomplete = "username", id = "email")
                action(label = "Weiter", intent = ActionIntent.Primary)
            }
        }
    }
}
