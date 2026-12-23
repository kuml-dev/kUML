// Hostile text everywhere a finding can quote it: terminal escape, bidi override, line breaks, 10 000 characters.
// The findings must reach stdout without ESC, bidi controls or an over-long line.
val esc = "\u001B[31mRED\u001B[0m"
val bidi = "\u202Eevil\u2066x\u2069"
val breaks = "line1\r\nline2\nline3"
val long = "L".repeat(10_000)
ui(name = "Hostile $esc $bidi", lang = "en") {
    screen(title = "Home $esc") {
        region(kind = RegionKind.Content) {
            collection(title = "$esc $bidi $breaks $long", presentation = CollectionView.Table) { }
            collection(title = long, presentation = CollectionView.Table) { }
            field(label = "$bidi $breaks $long", kind = FieldKind.Text)
            action(label = "$esc")
        }
    }
}
