---
title: 79 UI-Wireframe – Dashboard
date: 2026-12-23
tags:
  - kUML
  - beispiel
  - ui
  - wireframe
status: aktiv
---

# 79 UI-Wireframe – Dashboard

← [[00 Übersicht]] · Bereich [[03 Bereiche/kUML/Übersicht|kUML]]

> [!info] Worum es geht
> Kennzahlen mit Trend, Hinweis (Warning) und Diagramm-Platzhalter. Referenzbeispiel der UI-Wireframe-Sprache (ADR-0019, Welle 1d-3b); `kuml validate` meldet keine Verstöße, `kuml render` erzeugt je Screen und Variante ein Bild.

## Diagramm

```kuml
ui(name = "Vorstandsübersicht", lang = "de") {
    screen(title = "Übersicht", id = "uebersicht") {
        region(kind = RegionKind.Content) {
            row {
                stat(label = "Mitglieder", value = "1 284", delta = "+12", trend = Trend.Up)
                stat(label = "Offene Beiträge", value = "37", delta = "-5", trend = Trend.Down)
                stat(label = "Anträge", value = "4", trend = Trend.Flat)
            }
            notice(message = "Die Abstimmung zum Haushalt endet am Freitag.", severity = Severity.Warning)
            placeholder(label = "Mitgliederentwicklung", kind = PlaceholderKind.Chart, ratio = AspectRatio.R16x9)
        }
    }
}
```
