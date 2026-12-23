```kuml
ui(name = "Anmeldung", lang = "de") {
    screen(title = "Anmelden", id = "start") {
        region(kind = RegionKind.Content) {
            form(title = "Willkommen") {
                field(label = "E-Mail", kind = FieldKind.Email, required = true, autocomplete = "username", id = "email")
                action(label = "Weiter", intent = ActionIntent.Primary)
            }
        }
    }
}
```
