---
title: 76 UI-Wireframe – Liste
date: 2026-12-23
tags:
  - kUML
  - beispiel
  - ui
  - wireframe
status: aktiv
---

# 76 UI-Wireframe – Liste

← [[00 Übersicht]] · Bereich [[03 Bereiche/kUML/Übersicht|kUML]]

> [!info] Worum es geht
> Tabelle mit Zeilenziel auf einen zweiten Screen und Leerzustand. Referenzbeispiel der UI-Wireframe-Sprache (ADR-0019, Welle 1d-3b); `kuml validate` meldet keine Verstöße, `kuml render` erzeugt je Screen und Variante ein Bild.

## Diagramm

```kuml
ui(name = "Mitgliederliste", lang = "de") {
    lateinit var detail: ScreenRef
    detail = screen(title = "Mitglied", id = "mitglied") {
        region(kind = RegionKind.Content) { text(content = "Details des Mitglieds") }
    }
    screen(title = "Mitglieder", id = "mitglieder") {
        region(kind = RegionKind.Header) {
            row(arrange = MainArrange.SpaceBetween) {
                text(content = "Mitglieder")
                action(label = "Neu anlegen", intent = ActionIntent.Primary)
            }
        }
        region(kind = RegionKind.Content) {
            collection(title = "Alle Mitglieder", presentation = CollectionView.Table, rowTarget = detail) {
                col(header = "Name")
                col(header = "Landesverband")
                col(header = "Seit", align = HAlign.End)
                sampleRow("Anna Beispiel", "Niedersachsen", "2021")
                sampleRow("Ben Muster", "Bayern", "2023")
                sampleRow("Cora Test", "Hessen", "2024")
                whenEmpty { text(content = "Noch keine Mitglieder.") }
            }
        }
    }
}
```
