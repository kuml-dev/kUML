package dev.kuml.io.svg.ui

import dev.kuml.ui.ElementRef
import dev.kuml.ui.FocusTarget
import dev.kuml.ui.UiModel
import dev.kuml.ui.UiState
import dev.kuml.ui.applyVariant
import dev.kuml.ui.dsl.ui
import io.kotest.matchers.shouldNotBe
import io.kotest.matchers.string.shouldContain
import kotlin.test.Test

/** A variant is rendered through its effective model (wave 1c); structure only, no byte-exact goldens. */
class UiSvgVariantTest {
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
    fun everyVariantRendersToSvgAndDiffersFromTheBase() {
        val base =
            render(model = model())
                .second.screens
                .single()
                .svg
        for (name in listOf("Fehler", "Hilfe offen")) {
            val svg =
                render(model = model().applyVariant(screenId = "anmelden", variantName = name))
                    .second.screens
                    .single()
                    .svg
            svg shouldContain "<svg"
            svg shouldNotBe base
        }
    }

    @Test
    fun theErrorTextAppearsInTheErrorVariant() {
        val svg =
            render(model = model().applyVariant(screenId = "anmelden", variantName = "Fehler"))
                .second.screens
                .single()
                .svg
        svg shouldContain "Kein Konto"
    }
}
