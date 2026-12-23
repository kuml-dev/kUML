// Fixed pixel sizes: only hints (UI-VOC-014). Hints are shown with --verbose and never change the exit code.
ui(name = "Hints", lang = "en") {
    screen(title = "Home") {
        region(kind = RegionKind.Content) {
            action(label = "Tiny", width = fixed(120), height = fixed(48))
        }
    }
}
