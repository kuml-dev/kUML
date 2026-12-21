package dev.kuml.ui.dsl

import dev.kuml.ui.ElementRef
import dev.kuml.ui.FocusReturn
import dev.kuml.ui.FocusTarget
import dev.kuml.ui.RegionKind
import dev.kuml.ui.ScreenRef
import dev.kuml.ui.UiAction
import io.kotest.matchers.shouldBe
import kotlin.test.Test

class ReferenceTest {
    @Test
    fun lateinitVarAssignedInANestedLambda() {
        val model =
            ui(name = "m", lang = "en") {
                screen(title = "S") {
                    lateinit var help: ElementRef
                    region(kind = RegionKind.Content) {
                        row {
                            help = action(label = "Help")
                        }
                    }
                    dialog(title = "D", returnFocusTo = help) { }
                }
            }
        val screen = model.screens.single()
        val action =
            (
                screen.regions
                    .single()
                    .children
                    .single() as dev.kuml.ui.UiRow
            ).children.single() as UiAction
        screen.dialogs.single().returnFocusTo shouldBe FocusReturn.Element(id = action.id)
    }

    @Test
    fun handleIdEqualsNodeId() {
        lateinit var explicit: ElementRef
        lateinit var provisional: ElementRef
        val children =
            contentOf {
                explicit = text(content = "a", id = "known")
                provisional = text(content = "b")
            }
        explicit.id shouldBe "known"
        explicit.id shouldBe children[0].id
        provisional.id shouldBe children[1].id
        provisional.id.startsWith("~") shouldBe true
    }

    @Test
    fun idReferencesCarryTheIdAndAreNotChecked() {
        elementRef("x").id shouldBe "x"
        screenRef("y").id shouldBe "y"
        elementRef("x") shouldBe ElementRef(id = "x")
        screenRef("y") shouldBe ScreenRef(id = "y")
        val model =
            ui(name = "m", lang = "en") {
                screen(title = "S") {
                    action(label = "Go", target = screenRef("does-not-exist"))
                    dialog(title = "D", returnFocusTo = elementRef("missing"), initialFocus = elementRef("also-missing")) { }
                }
            }
        val screen = model.screens.single()
        (
            screen.regions
                .single()
                .children
                .single() as UiAction
        ).target shouldBe "does-not-exist"
        screen.dialogs.single().returnFocusTo shouldBe FocusReturn.Element(id = "missing")
        screen.dialogs.single().initialFocus shouldBe "also-missing"
    }

    @Test
    fun forwardReferenceToALaterScreen() {
        val model =
            ui(name = "m", lang = "en") {
                screen(title = "First") { action(label = "Next", target = screenRef("second")) }
                screen(title = "Second", id = "second") { }
            }
        model.screens[1].id shouldBe "second"
        (model.screens[0].content().single() as UiAction).target shouldBe "second"
        FocusTarget.ScreenStart shouldBe FocusTarget.ScreenStart
    }
}
