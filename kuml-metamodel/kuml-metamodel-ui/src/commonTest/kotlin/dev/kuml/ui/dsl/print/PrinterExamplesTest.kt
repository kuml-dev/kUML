package dev.kuml.ui.dsl.print

import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import kotlin.test.Test

/** The pinned text of the ADR-0019 6.1 login example (6.2, with the two variants). */
class PrinterExamplesTest {
    private val expectedLogin =
        "ui(name = \"Konto\", lang = \"de\") {\n" +
            "    val screen0 = screen(\"Passwort zurücksetzen\", id = \"reset\") {\n" +
            "        form(\"Passwort zurücksetzen\") {\n" +
            "            field(\"E-Mail\", kind = FieldKind.Email, required = true)\n" +
            "            action(\"Link anfordern\", intent = ActionIntent.Primary)\n" +
            "        }\n" +
            "    }\n" +
            "    screen(\"Anmelden\") {\n" +
            "        lateinit var field0: ElementRef\n" +
            "        lateinit var action2: ElementRef\n" +
            "        region(RegionKind.Content, align = CrossAlign.Center, padding = Spacing.L) {\n" +
            "            card(\"Willkommen zurück\", elevation = Elevation.Raised, width = fixed(Dimension.L)) {\n" +
            "                notice(\"Ihr Konto wird nach drei Fehlversuchen kurz gesperrt.\")\n" +
            "                form(\"Mit Konto anmelden\") {\n" +
            "                    field0 = field(\n" +
            "                        \"E-Mail\",\n" +
            "                        kind = FieldKind.Email,\n" +
            "                        required = true,\n" +
            "                        hint = \"Die Adresse Ihres Kontos\",\n" +
            "                        autocomplete = \"username\",\n" +
            "                    )\n" +
            "                    field(\"Passwort\", kind = FieldKind.Secret, required = true)\n" +
            "                    field(\"Angemeldet bleiben\", kind = FieldKind.Toggle())\n" +
            "                    action(\"Anmelden\", intent = ActionIntent.Primary)\n" +
            "                }\n" +
            "                row(arrange = MainArrange.SpaceBetween) {\n" +
            "                    action(\"Passwort vergessen?\", emphasis = ActionEmphasis.Link, target = screen0)\n" +
            "                    action2 = action(\"Hilfe\", emphasis = ActionEmphasis.Link)\n" +
            "                }\n" +
            "            }\n" +
            "        }\n" +
            "        val dialog0 = dialog(\n" +
            "            \"Hilfe zur Anmeldung\",\n" +
            "            returnFocusTo = action2,\n" +
            "            initialFocus = elementRef(\"close\"),\n" +
            "        ) {\n" +
            "            text(\"Haben Sie Ihr Passwort vergessen, fordern Sie einen Link zum Zurücksetzen an.\")\n" +
            "            footer {\n" +
            "                action(\"Schließen\", intent = ActionIntent.Primary, id = \"close\")\n" +
            "            }\n" +
            "        }\n" +
            "        variant(\"Fehler\") {\n" +
            "            patch(field0) { state = UiState.Error(\"Zu dieser Adresse gibt es kein Konto.\") }\n" +
            "        }\n" +
            "        variant(\"Hilfe offen\") {\n" +
            "            patch(dialog0) { open = true }\n" +
            "        }\n" +
            "    }\n" +
            "}\n"

    @Test
    fun loginExamplePrintsExactlyAsPinned() {
        UiDslPrinter.print(model = loginExample()) shouldBe expectedLogin
    }

    @Test
    fun loginUsesAHandleForTheBackwardsReferenceAndAStringForTheForwardOne() {
        val text = UiDslPrinter.print(model = loginExample())
        text shouldContain "val screen0 = screen("
        text shouldContain "target = screen0"
        text shouldContain "lateinit var action2: ElementRef"
        text shouldContain "returnFocusTo = action2"
        text shouldContain "patch(field0) { state = UiState.Error(\"Zu dieser Adresse gibt es kein Konto.\") }"
        text shouldContain "patch(dialog0) { open = true }"
        text shouldContain "initialFocus = elementRef(\"close\")"
    }

    @Test
    fun loginDoesNotRepeatDefaults() {
        val text = UiDslPrinter.print(model = loginExample())
        for (default in listOf(
            "device = Device.Desktop",
            "showTitle = true",
            "layout = FormLayout.Stacked",
            "intent = ActionIntent.Default",
        )) {
            check(default !in text) { "default printed: $default" }
        }
    }
}
