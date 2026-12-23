package dev.kuml.io.svg.ui

import dev.kuml.ui.ElementRef
import dev.kuml.ui.FocusTarget
import dev.kuml.ui.UiModel
import dev.kuml.ui.UiState
import dev.kuml.ui.dsl.ui
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.matchers.collections.shouldContainExactly
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.string.shouldNotContain
import kotlin.test.Test

/** Skeleton assertions only (names, counts, notes); no byte comparison of SVG text, so fonts do not matter. */
class UiRenderingTest {
    private fun multi(variantNames: List<String> = listOf("Fehler", "Hilfe offen")): UiModel =
        ui(name = "Konto", lang = "de") {
            screen(title = "Anmelden", id = "anmelden") {
                lateinit var email: ElementRef
                lateinit var help: ElementRef
                form(title = "Anmelden") {
                    email = field(label = "E-Mail", id = "email")
                    action(label = "Anmelden")
                }
                help = dialog(title = "Hilfe", returnFocusTo = FocusTarget.ScreenStart, id = "hilfe") { text(content = "Hilfetext") }
                for (n in variantNames) {
                    variant(name = n) {
                        patch(target = if (n == "Fehler") email else help) {
                            if (n == "Fehler") state = UiState.Error(message = "Kein Konto") else open = true
                        }
                    }
                }
            }
            screen(title = "Start", id = "start") { text(content = "Willkommen") }
        }

    private fun plain(): UiModel = ui(name = "P", lang = "de") { screen(title = "Start", id = "start") { text(content = "Hallo") } }

    @Test
    fun plainModelYieldsOneImageWithoutSuffix() {
        val out = UiRendering.render(model = plain())
        out.artefacts.size shouldBe 1
        out.artefacts[0].suffix shouldBe null
        out.artefacts[0].svg shouldContain "<svg"
        out.notes shouldBe emptyList()
    }

    @Test
    fun multiModeOrderAndSuffixes() {
        val out = UiRendering.render(model = multi())
        out.artefacts.map { it.suffix }.shouldContainExactly(
            "anmelden",
            "anmelden+fehler",
            "anmelden+hilfe-offen",
            "anmelden@hilfe",
            "start",
        )
        out.artefacts.map { it.kind }.shouldContainExactly(
            UiArtefactKind.Screen,
            UiArtefactKind.Variant,
            UiArtefactKind.Variant,
            UiArtefactKind.Dialog,
            UiArtefactKind.Screen,
        )
    }

    @Test
    fun selectionGivesOneImageAndNotes() {
        val out = UiRendering.render(model = multi(), selection = UiRenderSelection(screenId = "anmelden"))
        out.artefacts.size shouldBe 1
        out.artefacts[0].suffix shouldBe null
        out.notes.single() shouldContain "Not shown"
        val v = UiRendering.render(model = multi(), selection = UiRenderSelection(screenId = "anmelden", variantName = "Fehler"))
        v.artefacts.single().kind shouldBe UiArtefactKind.Variant
        v.artefacts.single().svg shouldContain "Kein Konto"
    }

    @Test
    fun singleSvgDefaultsToTheFirstScreen() {
        val (svg, out) = UiRendering.singleSvg(model = multi())
        svg shouldContain "<svg"
        out.artefacts.single().screenId shouldBe "anmelden"
        out.notes.single() shouldContain "other screen"
    }

    @Test
    fun slugRules() {
        UiRendering.variantSlug(name = "Größe & Fuß", index = 0) shouldBe "groesse-fuss"
        UiRendering.variantSlug(name = "  Ärger!! ", index = 0) shouldBe "aerger"
        UiRendering.variantSlug(name = "***", index = 2) shouldBe "variant-3"
    }

    @Test
    fun slugCollisionNamesBothVariants() {
        val m = multi()
        val clashing =
            m.copy(
                screens =
                    m.screens.map { s ->
                        if (s.id == "anmelden") s.copy(variants = s.variants + s.variants[1].copy(name = "Hilfe-Offen")) else s
                    },
            )
        val e = shouldThrow<UiRenderException> { UiRendering.render(model = clashing) }
        e.message!! shouldContain "Hilfe offen"
        e.message!! shouldContain "Hilfe-Offen"
    }

    @Test
    fun selectionErrors() {
        shouldThrow<UiRenderException> { UiRendering.render(model = multi(), selection = UiRenderSelection(variantName = "Fehler")) }
            .message!! shouldContain "--variant requires --screen; variants exist on: anmelden"
        shouldThrow<UiRenderException> { UiRendering.render(model = plain(), selection = UiRenderSelection(variantName = "x")) }
            .message!! shouldContain "no screen of this model has variants"
        shouldThrow<UiRenderException> { UiRendering.render(model = multi(), selection = UiRenderSelection(screenId = "anmelde")) }
            .message!! shouldContain "did you mean 'anmelden'"
        shouldThrow<UiRenderException> {
            UiRendering.render(model = multi(), selection = UiRenderSelection(screenId = "anmelden", variantName = "Fehle"))
        }.message!! shouldContain "Unknown variant"
        shouldThrow<UiRenderException> { UiRendering.render(model = multi(), selection = UiRenderSelection(textScalePercent = 49)) }
            .message!! shouldContain "between 50 and 400, got 49"
        shouldThrow<UiRenderException> { UiRendering.render(model = multi(), selection = UiRenderSelection(textScalePercent = 401)) }
        UiRendering.render(model = multi(), selection = UiRenderSelection(textScalePercent = 50)).artefacts.size shouldBe 5
        UiRendering.render(model = multi(), selection = UiRenderSelection(textScalePercent = 400)).artefacts.size shouldBe 5
    }

    @Test
    fun warningsAreDeduplicated() {
        val w = UiRendering.render(model = multi(), selection = UiRenderSelection(textScalePercent = 400)).warnings
        w.size shouldBe w.distinct().size
    }

    @Test
    fun userTextIsEscapedInTheSvg() {
        val m = ui(name = "X", lang = "de") { screen(title = "S", id = "s") { text(content = "<script>alert(1)</script> & co") } }
        val svg =
            UiRendering
                .render(model = m)
                .artefacts
                .single()
                .svg
        svg shouldNotContain "<script>alert"
        svg shouldContain "&lt;script&gt;"
    }

    @Test
    fun sanitizeRemovesControlsAndCuts() {
        UiRendering.sanitize(text = "a\nb\u0007c\u202Ed") shouldBe "a bcd"
        UiRendering.sanitize(text = "x".repeat(600)).length shouldBe 503
    }

    @Test
    fun requireRenderableAcceptsCleanModels() {
        UiRendering.requireRenderable(plain())
    }

    @Test
    fun requireRenderableRejectsErrorModels() {
        val m =
            ui(name = "Broken", lang = "en") {
                screen(title = "Tickets") {
                    region(kind = dev.kuml.ui.RegionKind.Content) {
                        collection(title = "Tickets", presentation = dev.kuml.ui.CollectionView.Table) { }
                    }
                }
            }
        shouldThrow<UiRenderException> { UiRendering.requireRenderable(m) }.message!! shouldContain "UI-VOC-001:"
    }

    @Test
    fun modelWithoutScreensIsRejectedInEveryMode() {
        val empty = ui(name = "Leer", lang = "de") { }
        shouldThrow<UiRenderException> { UiRendering.render(model = empty) }.message!! shouldContain "has no screens"
        shouldThrow<UiRenderException> { UiRendering.singleSvg(model = empty) }.message!! shouldContain "has no screens"
    }
}
