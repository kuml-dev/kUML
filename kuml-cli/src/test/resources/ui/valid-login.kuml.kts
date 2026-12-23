// A clean UI wireframe model: kuml validate reports no error, no warning (ADR-0019 wave 1d-2).
ui(name = "Support", lang = "en") {
    screen(title = "Sign in") {
        region(kind = RegionKind.Content) {
            form(title = "Welcome back") {
                field(label = "Email", kind = FieldKind.Email, required = true, autocomplete = "username")
                field(label = "Password", kind = FieldKind.Secret, required = true, autocomplete = "current-password")
                action(label = "Sign in", intent = ActionIntent.Primary)
            }
        }
    }
}
