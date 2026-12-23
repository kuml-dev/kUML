// A table collection without columns: UI-VOC-001 is an error, kuml validate exits with 5.
ui(name = "Broken", lang = "en") {
    screen(title = "Tickets") {
        region(kind = RegionKind.Content) {
            collection(title = "Tickets", presentation = CollectionView.Table) { }
        }
    }
}
