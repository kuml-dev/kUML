---
title: 75 UI-Wireframe – Login
date: 2026-12-23
tags:
  - kUML
  - beispiel
  - ui
  - wireframe
status: aktiv
---

# 75 UI-Wireframe – Login

← [[00 Übersicht]] · Bereich [[03 Bereiche/kUML/Übersicht|kUML]]

> [!info] Worum es geht
> Anmeldeformular mit Pflichtfeldern, Autocomplete-Tokens, Link-Aktion und einer Fehlervariante. Referenzbeispiel der UI-Wireframe-Sprache (ADR-0019, Welle 1d-3b); `kuml validate` meldet keine Verstöße, `kuml render` erzeugt je Screen und Variante ein Bild.

## Diagramm

```kuml
ui(name = "Konto-Anmeldung", lang = "de") {
    screen(title = "Anmelden", id = "anmelden") {
        lateinit var email: ElementRef
        region(kind = RegionKind.Content) {
            form(title = "Willkommen zurück", errorSummary = ErrorSummary.Top) {
                email = field(label = "E-Mail", kind = FieldKind.Email, required = true, autocomplete = "username", id = "email")
                field(label = "Passwort", kind = FieldKind.Secret, required = true, autocomplete = "current-password", id = "passwort")
                action(label = "Anmelden", intent = ActionIntent.Primary)
                action(label = "Passwort vergessen?", emphasis = ActionEmphasis.Link)
            }
        }
        variant(name = "Fehler") { patch(target = email) { state = UiState.Error(message = "Kein Konto mit dieser Adresse") } }
    }
}
```
