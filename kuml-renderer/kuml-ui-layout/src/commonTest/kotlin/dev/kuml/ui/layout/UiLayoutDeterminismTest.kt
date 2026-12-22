package dev.kuml.ui.layout

import io.kotest.matchers.shouldBe
import kotlin.test.Test

class UiLayoutDeterminismTest {
    @Test
    fun layingOutTwiceGivesEqualResults() {
        UiLayout.layout(model = loginModel()) shouldBe UiLayout.layout(model = loginModel())
        UiLayout.layout(model = kitchenSink()) shouldBe UiLayout.layout(model = kitchenSink())
    }

    @Test
    fun loginDumpMatchesGoldenOnEveryTarget() {
        UiLayoutDump.toText(UiLayout.layout(model = loginModel())) shouldBe LOGIN_DESKTOP_GOLDEN
    }

    @Test
    fun textScaleEnlargesText() {
        val normal = UiLayout.layout(model = loginModel())
        val big = UiLayout.layout(model = loginModel(), textScalePercent = 200)
        (big.node("anmelden/title").h > normal.node("anmelden/title").h) shouldBe true
        (big.warnings.size >= normal.warnings.size) shouldBe true
    }
}
