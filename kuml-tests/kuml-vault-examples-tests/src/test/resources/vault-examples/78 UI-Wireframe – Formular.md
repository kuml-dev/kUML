---
title: 78 UI-Wireframe – Formular
date: 2026-12-23
tags:
  - kUML
  - beispiel
  - ui
  - wireframe
status: aktiv
---

# 78 UI-Wireframe – Formular

← [[00 Übersicht]] · Bereich [[03 Bereiche/kUML/Übersicht|kUML]]

> [!info] Worum es geht
> Zweispaltiges Formular mit Fehlerzusammenfassung, Hinweistext und primärer/sekundärer Aktion. Referenzbeispiel der UI-Wireframe-Sprache (ADR-0019, Welle 1d-3b); `kuml validate` meldet keine Verstöße, `kuml render` erzeugt je Screen und Variante ein Bild.

## Diagramm

```kuml
ui(name = "Beitrittsformular", lang = "de") {
    screen(title = "Mitglied werden", id = "beitritt") {
        region(kind = RegionKind.Content) {
            form(title = "Ihre Angaben", layout = FormLayout.TwoColumn, errorSummary = ErrorSummary.Top) {
                field(label = "Vorname", required = true, autocomplete = "given-name")
                field(label = "Nachname", required = true, autocomplete = "family-name")
                field(label = "E-Mail", kind = FieldKind.Email, required = true, autocomplete = "email")
                field(label = "Telefon", hint = "Für Rückfragen", autocomplete = "tel")
                action(label = "Beitritt absenden", intent = ActionIntent.Primary)
                action(label = "Abbrechen", intent = ActionIntent.Secondary)
            }
        }
    }
}
```
