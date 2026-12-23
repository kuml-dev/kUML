---
title: 77 UI-Wireframe – Detail
date: 2026-12-23
tags:
  - kUML
  - beispiel
  - ui
  - wireframe
status: aktiv
---

# 77 UI-Wireframe – Detail

← [[00 Übersicht]] · Bereich [[03 Bereiche/kUML/Übersicht|kUML]]

> [!info] Worum es geht
> Detailansicht mit Einträgen (Beschriftung/Wert) sowie einer primären und einer destruktiven Aktion. Referenzbeispiel der UI-Wireframe-Sprache (ADR-0019, Welle 1d-3b); `kuml validate` meldet keine Verstöße, `kuml render` erzeugt je Screen und Variante ein Bild.

## Diagramm

```kuml
ui(name = "Mitglied-Details", lang = "de") {
    screen(title = "Anna Beispiel", id = "mitglied") {
        region(kind = RegionKind.Content) {
            detail(title = "Stammdaten") {
                entry(label = "Mitgliedsnummer", value = "10432")
                entry(label = "Landesverband", value = "Niedersachsen")
                entry(label = "Mitglied seit", value = "2021-03-01")
                entry(label = "Beitrag", value = "bezahlt")
            }
            row {
                action(label = "Bearbeiten", intent = ActionIntent.Primary)
                action(label = "Austritt erfassen", intent = ActionIntent.Destructive)
            }
        }
    }
}
```
