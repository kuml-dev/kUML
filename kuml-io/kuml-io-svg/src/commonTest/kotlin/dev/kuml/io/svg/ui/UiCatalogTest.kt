package dev.kuml.io.svg.ui

import dev.kuml.ui.ElementRef
import dev.kuml.ui.FocusTarget
import dev.kuml.ui.UiModel
import dev.kuml.ui.UiState
import dev.kuml.ui.dsl.screenRef
import dev.kuml.ui.dsl.ui
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.matchers.collections.shouldContainExactly
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.string.shouldNotContain
import kotlin.test.Test

class UiCatalogTest {
    private fun konto(open: Boolean = false): UiModel =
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
                variant(name = "Hilfe offen") { patch(target = help) { this.open = true } }
            }
            screen(title = "Start", id = "start") { text(content = "Willkommen") }
        }

    private fun screens(
        n: Int,
        title: (Int) -> String = { "Screen $it" },
    ): UiModel =
        ui(name = "Viele", lang = "en") {
            for (i in 0 until n) screen(title = title(i), id = "s$i") { text(content = "Text $i") }
        }

    private fun assertSameAsRender(model: UiModel) {
        val all = UiRendering.render(model = model).artefacts
        val catalog = UiRendering.catalog(model = model)
        catalog.total shouldBe all.size
        catalog.entries.size shouldBe all.size
        catalog.entries.map { it.kind } shouldBe all.map { it.kind }
        catalog.entries.forEachIndexed { i, entry ->
            val one = UiRendering.renderEntry(model = model, entry = entry)
            one.artefacts.single().svg shouldBe all[i].svg
            one.notes shouldBe emptyList()
            all[i].suffix?.let { entry.key shouldBe it }
        }
    }

    @Test
    fun renderEntryEqualsRenderForVariantsAndDialogs() {
        assertSameAsRender(konto())
        UiRendering.catalog(model = konto()).entries.map { it.key }.shouldContainExactly(
            "anmelden",
            "anmelden+fehler",
            "anmelden+hilfe-offen",
            "anmelden@hilfe",
            "start",
        )
    }

    @Test
    fun renderEntryEqualsRenderForOneAndManyScreens() {
        assertSameAsRender(screens(n = 1))
        assertSameAsRender(screens(n = 12))
    }

    @Test
    fun renderEntryEqualsRenderWithTargetsAcrossScreens() {
        val model =
            ui(name = "Nav", lang = "en") {
                screen(title = "Home", id = "home") {
                    action(label = "Cart", target = screenRef("cart"))
                }
                screen(title = "Cart", id = "cart") {
                    action(label = "Back", target = screenRef("home"))
                }
            }
        assertSameAsRender(model)
    }

    @Test
    fun emptyModelHasAnEmptyCatalog() {
        val catalog = UiRendering.catalog(model = screens(n = 0))
        catalog.entries shouldBe emptyList()
        catalog.total shouldBe 0
        catalog.resolve("x") shouldBe null
    }

    @Test
    fun resolveFallsBackToTheBaseScreenThenTheFirstEntry() {
        val catalog = UiRendering.catalog(model = konto())
        catalog.resolve("anmelden@hilfe")?.key shouldBe "anmelden@hilfe"
        catalog.resolve("start+weg")?.key shouldBe "start"
        catalog.resolve("anmelden@weg")?.key shouldBe "anmelden"
        catalog.resolve("weg")?.key shouldBe "anmelden"
        catalog.resolve(null)?.key shouldBe "anmelden"
    }

    @Test
    fun moreThanTheLimitIsCutButStillRenderable() {
        val model = screens(n = 501)
        val catalog = UiRendering.catalog(model = model)
        catalog.entries.size shouldBe UiRendering.MAX_ARTEFACTS
        catalog.total shouldBe 501
        UiRendering
            .renderEntry(model = model, entry = catalog.entries.last())
            .artefacts
            .single()
            .svg shouldContain "Text 499"
        shouldThrow<UiRenderException> { UiRendering.render(model = model) }.message.orEmpty() shouldContain "501 images"
    }

    @Test
    fun clashingVariantSlugsGetNumberedKeys() {
        val model =
            ui(name = "K", lang = "en") {
                screen(title = "A", id = "a") {
                    lateinit var email: ElementRef
                    form(title = "F") { email = field(label = "E", id = "email") }
                    variant(name = "Fehler!") { patch(target = email) { state = UiState.Error(message = "x") } }
                    variant(name = "fehler?") { patch(target = email) { state = UiState.Error(message = "y") } }
                }
            }
        val catalog = UiRendering.catalog(model = model)
        catalog.entries.map { it.key }.shouldContainExactly("a", "a+fehler", "a+fehler~2")
        catalog.duplicateKey shouldBe true
        UiRendering
            .renderEntry(model = model, entry = catalog.entries[2])
            .artefacts
            .single()
            .svg shouldContain "Error: y"
        shouldThrow<UiRenderException> { UiRendering.render(model = model) }
    }

    @Test
    fun idsThatLookLikeKeysStayDistinct() {
        val model =
            ui(name = "K", lang = "en") {
                screen(title = "A", id = "a") {
                    lateinit var email: ElementRef
                    form(title = "F") { email = field(label = "E", id = "email") }
                    variant(name = "b") { patch(target = email) { state = UiState.Error(message = "x") } }
                }
                screen(title = "AB", id = "ab") { text(content = "other") }
            }
        // The DSL forbids '+' in ids, a loaded model does not.
        val loaded = model.copy(screens = listOf(model.screens[0], model.screens[1].copy(id = "a+b")))
        val catalog = UiRendering.catalog(model = loaded)
        catalog.entries
            .map { it.key }
            .toSet()
            .size shouldBe 3
        catalog.duplicateKey shouldBe true
    }

    @Test
    fun hostileNamesAreCutAndSanitized() {
        val long = "x".repeat(10_000)
        val model =
            ui(name = "H", lang = "en") {
                screen(title = "<script>alert(1)</script>‮ ../$long", id = long) {
                    lateinit var email: ElementRef
                    form(title = "F") { email = field(label = "E", id = "email") }
                    variant(name = "../$long") { patch(target = email) { state = UiState.Error(message = "x") } }
                }
                screen(title = "b", id = "$long-2") { text(content = "b") }
            }
        val catalog = UiRendering.catalog(model = model)
        catalog.entries.forEach { entry ->
            (entry.key.length <= 200) shouldBe true
            (entry.title.length <= 83) shouldBe true
            entry.screenTitle shouldNotContain "‮"
            val suffix = UiRendering.fileSuffix(entry.key)
            (suffix.length <= 100) shouldBe true
            suffix shouldNotContain "/"
        }
        catalog.entries
            .map { it.key }
            .toSet()
            .size shouldBe catalog.entries.size
    }

    @Test
    fun fileSuffixKeepsOnlySafeCharacters() {
        UiRendering.fileSuffix("a+b@c~2") shouldBe "a+b@c~2"
        UiRendering.fileSuffix("../ä b#1") shouldBe "..---b-1"
    }
}
