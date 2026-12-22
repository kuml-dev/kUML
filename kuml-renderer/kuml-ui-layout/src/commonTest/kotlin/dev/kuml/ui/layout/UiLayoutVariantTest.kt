package dev.kuml.ui.layout

import dev.kuml.ui.ElementRef
import dev.kuml.ui.FocusTarget
import dev.kuml.ui.UiModel
import dev.kuml.ui.UiState
import dev.kuml.ui.applyVariant
import dev.kuml.ui.dsl.ui
import io.kotest.matchers.shouldBe
import kotlin.test.Test

/** The effective model of a variant (wave 1c) is laid out like any other model. */
class UiLayoutVariantTest {
    private fun model(): UiModel =
        ui(name = "Konto", lang = "de") {
            screen(title = "Anmelden", id = "anmelden") {
                lateinit var email: ElementRef
                lateinit var help: ElementRef
                form(title = "Anmelden") {
                    email = field(label = "E-Mail", id = "email")
                    action(label = "Anmelden")
                }
                help = dialog(title = "Hilfe", returnFocusTo = FocusTarget.ScreenStart, id = "hilfe") { text(content = "Hilfetext") }
                variant(name = "Fehler") { patch(target = email) { state = UiState.Error(message = "Kein Konto") } }
                variant(name = "Hilfe offen") { patch(target = help) { open = true } }
            }
        }

    @Test
    fun theErrorVariantAddsTheErrorTextAndTheBaseDoesNot() {
        val base = UiLayout.layout(model = model())
        val effective = UiLayout.layout(model = model().applyVariant(screenId = "anmelden", variantName = "Fehler"))
        base.has("email/error") shouldBe false
        effective.has("email/error") shouldBe true
        effective
            .node("email/error")
            .text!!
            .lines
            .joinToString(" ") shouldBe "Fehler: Kein Konto"
    }

    @Test
    fun theOpenDialogVariantIsLaidOut() {
        val effective = UiLayout.layout(model = model().applyVariant(screenId = "anmelden", variantName = "Hilfe offen"))
        effective.screens
            .single()
            .dialogs
            .single()
            .w shouldBe 480
        effective.warnings.size shouldBe UiLayout.layout(model = model()).warnings.size
    }
}
