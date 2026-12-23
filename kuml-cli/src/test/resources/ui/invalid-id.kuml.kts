// An explicit id that breaks the character rule: the builder throws UiBuildException (UI-ID-005) while the
// script runs, so kuml validate ends with the script-error exit code 3, not with a validation result.
ui(name = "BadId", lang = "en") {
    screen(title = "Home") {
        region(kind = RegionKind.Content) {
            action(label = "Go", id = "Bad Id!")
        }
    }
}
