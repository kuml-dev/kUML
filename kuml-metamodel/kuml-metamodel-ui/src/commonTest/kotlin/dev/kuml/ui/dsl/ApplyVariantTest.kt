package dev.kuml.ui.dsl

import dev.kuml.ui.ElementRef
import dev.kuml.ui.FocusTarget
import dev.kuml.ui.LiveRegion
import dev.kuml.ui.RegionKind
import dev.kuml.ui.UiCollection
import dev.kuml.ui.UiField
import dev.kuml.ui.UiModel
import dev.kuml.ui.UiState
import dev.kuml.ui.UiTabs
import dev.kuml.ui.UiText
import dev.kuml.ui.applyVariant
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import kotlin.test.Test

class ApplyVariantTest {
    private fun model(): UiModel =
        ui(name = "m", lang = "en") {
            screen(title = "Main", id = "main") {
                lateinit var email: ElementRef
                lateinit var tabsRef: ElementRef
                lateinit var second: ElementRef
                lateinit var help: ElementRef
                val content =
                    region(kind = RegionKind.Content, id = "content") {
                        email = field(label = "E-Mail", id = "email")
                        text(content = "Hallo", id = "greeting")
                        tabsRef =
                            tabs(id = "tabs") {
                                tab(label = "One", id = "one") { }
                                second = tab(label = "Two", id = "two") { }
                            }
                        collection(id = "list") {
                            col(header = "H")
                            sampleRow("a", id = "row-a")
                            sampleRow("b", id = "row-b")
                        }
                    }
                help = dialog(title = "Hilfe", returnFocusTo = FocusTarget.ScreenStart, id = "help") { }
                variant(name = "Fehler") { patch(target = email) { state = UiState.Error(message = "kaputt") } }
                variant(name = "Hilfe offen") { patch(target = help) { open = true } }
                variant(name = "Tab") { patch(target = tabsRef) { selectedTab = second } }
                variant(name = "Tab state") { patch(target = second) { state = UiState.Disabled } }
                variant(name = "Region") { patch(target = content) { state = UiState.Loading } }
                variant(name = "Zeile") { patch(target = elementRef(id = "row-b")) { state = UiState.Selected } }
                variant(name = "Laden") {
                    patch(target = email) { state = UiState.Disabled }
                }
                variant(name = "Collection") { patch(target = elementRef(id = "list")) { state = UiState.Loading } }
                variant(name = "error", screenState = UiState.Error(message = "Server weg")) { }
            }
            screen(title = "Other", id = "other") {
                variant(name = "x") { }
            }
        }

    private fun UiModel.field(): UiField = (allNodes(model = this).single { it.id == "email" }) as UiField

    @Test
    fun aFieldStateIsApplied() {
        val effective = model().applyVariant(screenId = "main", variantName = "Fehler")
        effective.field().state shouldBe UiState.Error(message = "kaputt")
    }

    @Test
    fun theBaseModelIsNotChanged() {
        val base = model()
        val copy = model()
        base.applyVariant(screenId = "main", variantName = "Fehler")
        base shouldBe copy
        base.field().state shouldBe UiState.Default
    }

    @Test
    fun theResultHasNoVariantsAndOtherScreensStay() {
        val base = model()
        val effective = base.applyVariant(screenId = "main", variantName = "Fehler")
        effective.screens[0].variants shouldBe emptyList()
        effective.screens[1] shouldBe base.screens[1]
        effective.screens[0].id shouldBe "main"
    }

    @Test
    fun applyingTwiceGivesTheSameModelAndTheResultHasNothingLeftToApply() {
        val base = model()
        val once = base.applyVariant(screenId = "main", variantName = "Fehler")
        base.applyVariant(screenId = "main", variantName = "Fehler") shouldBe once
        shouldThrow<IllegalArgumentException> { once.applyVariant(screenId = "main", variantName = "Fehler") }
    }

    @Test
    fun theScreenStateIsApplied() {
        val effective = model().applyVariant(screenId = "main", variantName = "error")
        effective.screens[0].state shouldBe UiState.Error(message = "Server weg")
    }

    @Test
    fun aDialogIsOpened() {
        val effective = model().applyVariant(screenId = "main", variantName = "Hilfe offen")
        effective.screens[0]
            .dialogs
            .single()
            .open shouldBe true
        model()
            .screens[0]
            .dialogs
            .single()
            .open shouldBe false
    }

    @Test
    fun theTabSelectionMovesAndExactlyOneTabIsSelected() {
        val effective = model().applyVariant(screenId = "main", variantName = "Tab")
        val tabs = allNodes(model = effective).filterIsInstance<UiTabs>().single()
        tabs.tabs.map { it.selected } shouldBe listOf(false, true)
    }

    @Test
    fun aTabStateIsApplied() {
        val effective = model().applyVariant(screenId = "main", variantName = "Tab state")
        allNodes(model = effective)
            .filterIsInstance<UiTabs>()
            .single()
            .tabs[1]
            .state shouldBe UiState.Disabled
    }

    @Test
    fun aRegionStateIsApplied() {
        val effective = model().applyVariant(screenId = "main", variantName = "Region")
        effective.screens[0]
            .regions
            .single()
            .state shouldBe UiState.Loading
    }

    @Test
    fun aSampleRowStateIsApplied() {
        val effective = model().applyVariant(screenId = "main", variantName = "Zeile")
        val rows = allNodes(model = effective).filterIsInstance<UiCollection>().single().rows
        rows.map { it.state } shouldBe listOf(UiState.Default, UiState.Selected)
    }

    @Test
    fun loadingAddsAPoliteLiveRegionButNotOnACollection() {
        val fieldLoading =
            ui(name = "m", lang = "en") {
                screen(title = "S") {
                    val c = card { text(content = "x") }
                    variant(name = "v") { patch(target = c) { state = UiState.Loading } }
                }
            }
        val effective = fieldLoading.applyVariant(screenId = fieldLoading.screens.single().id, variantName = "v")
        allNodes(model = effective).first().a11y.liveRegion shouldBe LiveRegion.Polite
        val collection = model().applyVariant(screenId = "main", variantName = "Collection")
        allNodes(model = collection)
            .filterIsInstance<UiCollection>()
            .single()
            .a11y.liveRegion shouldBe null
    }

    @Test
    fun otherNodesStayUntouched() {
        val effective = model().applyVariant(screenId = "main", variantName = "Fehler")
        val greeting = allNodes(model = effective).single { it.id == "greeting" } as UiText
        greeting shouldBe (allNodes(model = model()).single { it.id == "greeting" } as UiText)
    }

    @Test
    fun theFunctionFormMatchesTheExtension() {
        val base = model()
        applyVariant(model = base, screen = base.screens[0], variantName = "Fehler") shouldBe
            base.applyVariant(screenId = "main", variantName = "Fehler")
    }

    @Test
    fun unknownNamesGiveASuggestion() {
        val base = model()
        shouldThrow<IllegalArgumentException> { base.applyVariant(screenId = "mian", variantName = "Fehler") }
            .message!! shouldContain "did you mean `main`?"
        shouldThrow<IllegalArgumentException> { base.applyVariant(screenId = "main", variantName = "Fehlr") }
            .message!! shouldContain "did you mean `Fehler`?"
        shouldThrow<IllegalArgumentException> { base.applyVariant(screenId = "main", variantName = "zzzzzzzz") }
    }

    @Test
    fun anUnknownPatchTargetOfALoadedModelIsRejected() {
        val base = model()
        val broken =
            base.copy(
                screens =
                    base.screens.map {
                        if (it.id == "main") {
                            it.copy(variants = it.variants.map { v -> v.copy(patches = v.patches.map { p -> p.copy(targetId = "emial") }) })
                        } else {
                            it
                        }
                    },
            )
        shouldThrow<IllegalArgumentException> { broken.applyVariant(screenId = "main", variantName = "Fehler") }
            .message!! shouldContain "patch target"
    }
}
