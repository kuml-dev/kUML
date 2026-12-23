// Fields outside a form: warnings only (UI-VOC-011), the exit code stays 0.
ui(name = "Support", lang = "en") {
    screen(title = "Sign in") {
        region(kind = RegionKind.Content) {
            section(title = "Welcome back") {
                field(label = "Email", kind = FieldKind.Email, required = true)
                field(label = "Password", kind = FieldKind.Secret, required = true)
                action(label = "Sign in", intent = ActionIntent.Primary)
            }
        }
    }
}
