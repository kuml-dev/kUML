package dev.kuml.ui

import io.kotest.matchers.shouldBe
import io.kotest.matchers.shouldNotBe
import kotlin.test.Test

class UiRefTest {
    @Test
    fun valueSemanticsByIdAndToString() {
        ElementRef(id = "a") shouldBe ElementRef(id = "a")
        ElementRef(id = "a").hashCode() shouldBe ElementRef(id = "a").hashCode()
        ElementRef(id = "a") shouldNotBe ElementRef(id = "b")
        ScreenRef(id = "s") shouldBe ScreenRef(id = "s")
        ElementRef(id = "a").toString() shouldBe "ElementRef(a)"
        ScreenRef(id = "s").toString() shouldBe "ScreenRef(s)"
    }

    @Test
    fun usableAsBothSupertypes() {
        val ref = ElementRef(id = "x")
        val asUi: UiRef = ref
        val asFocus: FocusTarget = ref
        asUi.id shouldBe "x"
        (asFocus === ref) shouldBe true
    }

    @Test
    fun toFocusReturnMapsBothCases() {
        ElementRef(id = "x").toFocusReturn() shouldBe FocusReturn.Element(id = "x")
        FocusTarget.ScreenStart.toFocusReturn() shouldBe FocusReturn.ScreenStart
    }

    @Test
    fun lateinitHandlePattern() {
        // Spike evidence: a lateinit handle assigned in a lambda and read later (needs a normal class).
        lateinit var handle: ElementRef
        val assign = { handle = ElementRef(id = "late") }
        assign()
        handle.id shouldBe "late"
    }
}
