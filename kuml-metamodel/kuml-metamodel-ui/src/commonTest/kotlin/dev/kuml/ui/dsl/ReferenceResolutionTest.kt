package dev.kuml.ui.dsl

import dev.kuml.ui.ElementRef
import dev.kuml.ui.FocusReturn
import dev.kuml.ui.FocusTarget
import dev.kuml.ui.ScreenRef
import dev.kuml.ui.UiAction
import dev.kuml.ui.UiCollection
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.string.shouldNotContain
import kotlin.test.Test

class ReferenceResolutionTest {
    @Test
    fun backwardScreenHandleResolvesToTheFinalId() {
        lateinit var reset: ScreenRef
        val m =
            ui(name = "m", lang = "en") {
                reset = screen(title = "Reset") { }
                screen(title = "Login") { action(label = "Forgot", target = reset) }
            }
        (m.screens[1].content().single() as UiAction).target shouldBe "reset"
    }

    @Test
    fun forwardScreenReferenceById() {
        val m =
            ui(name = "m", lang = "en") {
                screen(title = "First") { action(label = "Next", target = screenRef("second")) }
                screen(title = "Second") { }
            }
        (m.screens[0].content().single() as UiAction).target shouldBe "second"
    }

    @Test
    fun rowTargetIsResolvedToo() {
        val m =
            ui(name = "m", lang = "en") {
                screen(title = "List") { collection(rowTarget = screenRef("detail")) { } }
                screen(title = "Detail") { }
            }
        (m.screens[0].content().single() as UiCollection).rowTarget shouldBe "detail"
    }

    @Test
    fun dialogHandlesResolveToFinalIds() {
        val m =
            ui(name = "m", lang = "en") {
                screen(title = "S") {
                    lateinit var go: ElementRef
                    row { go = action(label = "Go", id = "go") }
                    val plain = section(title = "Box") { }
                    dialog(title = "A", returnFocusTo = go, initialFocus = go) { }
                    dialog(title = "B", returnFocusTo = plain) { }
                    dialog(title = "C", returnFocusTo = FocusTarget.ScreenStart) { }
                }
            }
        val dialogs = m.screens.single().dialogs
        dialogs[0].returnFocusTo shouldBe FocusReturn.Element(id = "go")
        dialogs[0].initialFocus shouldBe "go"
        dialogs[1].returnFocusTo shouldBe FocusReturn.Element(id = "s.box")
        dialogs[2].returnFocusTo shouldBe FocusReturn.ScreenStart
    }

    @Test
    fun childReferenceAndDerivedIdReference() {
        val m =
            ui(name = "m", lang = "en") {
                screen(title = "S") {
                    section(title = "A") { action(label = "Save") }
                    dialog(title = "D", returnFocusTo = FocusTarget.ScreenStart, initialFocus = elementRef("close")) {
                        footer { action(label = "Close", id = "close") }
                    }
                    dialog(title = "E", returnFocusTo = elementRef("s.a.save"), initialFocus = elementRef("s.a.save")) { }
                }
            }
        val dialogs = m.screens.single().dialogs
        dialogs[0].initialFocus shouldBe "close"
        dialogs[1].returnFocusTo shouldBe FocusReturn.Element(id = "s.a.save")
    }

    @Test
    fun unknownElementSuggestsTheClosestId() {
        val e =
            expectRule(ruleId = "UI-ID-003") {
                ui(name = "m", lang = "en") {
                    screen(title = "S") {
                        action(label = "Mail", id = "email")
                        dialog(title = "D", returnFocusTo = elementRef("emial")) { }
                    }
                }
            }
        e.message!! shouldContain "did you mean `email`"
        e.message!! shouldContain "emial"
    }

    @Test
    fun suggestionAlsoMatchesTheLastSegment() {
        val e =
            expectRule(ruleId = "UI-ID-003") {
                ui(name = "m", lang = "en") {
                    screen(title = "Login") {
                        form(title = "Sign in") { field(label = "E-Mail") }
                        dialog(title = "D", returnFocusTo = elementRef("email")) { }
                    }
                }
            }
        e.message!! shouldContain "did you mean `login.sign-in.e-mail`"
    }

    @Test
    fun unknownScreenSuggestsAScreen() {
        val e =
            expectRule(ruleId = "UI-ID-003") {
                ui(name = "m", lang = "en") {
                    screen(title = "Login") { action(label = "Go", target = screenRef("logn")) }
                }
            }
        e.message!! shouldContain "did you mean `login`"
    }

    @Test
    fun noSuggestionWhenNothingIsClose() {
        val e =
            expectRule(ruleId = "UI-ID-003") {
                ui(name = "m", lang = "en") {
                    screen(title = "Login") { action(label = "Go", target = screenRef("zzzzzzzzzz")) }
                }
            }
        e.message!! shouldNotContain "did you mean"
    }

    @Test
    fun screenReferenceToAnElementIsVoc005() {
        expectRule(ruleId = "UI-VOC-005") {
            ui(name = "m", lang = "en") {
                screen(title = "S") {
                    action(label = "Go", id = "go")
                    action(label = "Other", target = screenRef("go"))
                }
            }
        }
        expectRule(ruleId = "UI-VOC-005") {
            ui(name = "m", lang = "en") {
                screen(title = "S") {
                    action(label = "Go")
                    collection(rowTarget = screenRef("s.go")) { }
                }
            }
        }
    }

    @Test
    fun handleFromAnotherScreenIsUnknown() {
        lateinit var other: ElementRef
        expectRule(ruleId = "UI-ID-003") {
            ui(name = "m", lang = "en") {
                screen(title = "A") { other = action(label = "X") }
                screen(title = "B") { dialog(title = "D", returnFocusTo = other) { } }
            }
        }
    }

    @Test
    fun referenceToAnAmbiguousExplicitIdFails() {
        val e =
            expectRule(ruleId = null) {
                ui(name = "m", lang = "en") {
                    screen(title = "S") {
                        action(label = "One", id = "dup")
                        action(label = "Two", id = "dup")
                        dialog(title = "D", returnFocusTo = FocusTarget.ScreenStart, initialFocus = elementRef("dup")) { }
                    }
                }
            }
        e.message!! shouldContain "Ambiguous"
    }

    @Test
    fun handlesToDuplicateExplicitIdsStayUnambiguous() {
        lateinit var first: ElementRef
        lateinit var second: ElementRef
        val m =
            ui(name = "m", lang = "en") {
                screen(title = "S") {
                    first = action(label = "One", id = "dup")
                    second = action(label = "Two", id = "dup")
                    dialog(title = "D", returnFocusTo = second, initialFocus = first) { }
                }
            }
        m.screens
            .single()
            .dialogs
            .single()
            .initialFocus shouldBe "dup"
    }

    @Test
    fun longUnknownIdIsTruncatedInTheMessage() {
        val e =
            expectRule(ruleId = "UI-ID-003") {
                ui(name = "m", lang = "en") {
                    screen(title = "S") { dialog(title = "D", returnFocusTo = elementRef("x".repeat(500))) { } }
                }
            }
        (e.message!!.length < 200) shouldBe true
        e.message!! shouldContain "..."
    }
}
