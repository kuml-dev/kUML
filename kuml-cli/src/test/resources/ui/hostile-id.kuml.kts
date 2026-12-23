// An explicit id full of control characters, a bidi override and 5000 characters: the builder rejects it
// (UI-ID-005) and quotes it; the CLI must not pass line breaks or bidi controls through.
ui(name = "BadId", lang = "en") {
    screen(title = "Home") {
        region(kind = RegionKind.Content) {
            action(label = "Go", id = "\u001B[31m\u202Eevil\r\nline2" + "x".repeat(5000))
        }
    }
}
