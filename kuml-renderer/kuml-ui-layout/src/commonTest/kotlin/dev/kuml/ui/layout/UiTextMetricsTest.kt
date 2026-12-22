package dev.kuml.ui.layout

import io.kotest.matchers.shouldBe
import kotlin.test.Test
import kotlin.test.assertFailsWith

class UiTextMetricsTest {
    @Test
    fun scalesAreRoundedUp() {
        val m100 = UiTextMetrics(100)
        val m150 = UiTextMetrics(150)
        val m200 = UiTextMetrics(200)
        m100.lineHeight(UiTextStyle.Body) shouldBe 20
        m150.lineHeight(UiTextStyle.Body) shouldBe 30
        m200.lineHeight(UiTextStyle.Body) shouldBe 40
        m150.advance(UiTextStyle.Caption) shouldBe 11
        m200.advance(UiTextStyle.H1) shouldBe 32
    }

    @Test
    fun scaleOutOfRangeIsRejected() {
        assertFailsWith<IllegalArgumentException> { UiTextMetrics(49) }
        assertFailsWith<IllegalArgumentException> { UiTextMetrics(401) }
    }

    @Test
    fun wrapIsGreedyAndKeepsOverlongWords() {
        val m = UiTextMetrics()
        m.wrap(text = "aa bb cc", style = UiTextStyle.Body, maxWidth = 8 * 5).lines shouldBe listOf("aa bb", "cc")
        m.wrap(text = "abcdefghij kl", style = UiTextStyle.Body, maxWidth = 16).lines shouldBe listOf("abcdefghij", "kl")
        m.wrap(text = "   ", style = UiTextStyle.Body, maxWidth = 100).lines shouldBe emptyList()
    }

    @Test
    fun exoticWhitespaceNeverBreaksAWord() {
        // JS treats U+00A0 and U+2003 as regex whitespace, the JVM does not: the result must not depend on that.
        val m = UiTextMetrics()
        m.wrap(text = "a\u00A0b c", style = UiTextStyle.Body, maxWidth = 8 * 3).lines shouldBe listOf("a\u00A0b", "c")
        m.wrap(text = "x\u2003y z", style = UiTextStyle.Body, maxWidth = 8 * 3).lines shouldBe listOf("x\u2003y", "z")
        m.wrap(text = "\u00A0 a", style = UiTextStyle.Body, maxWidth = 100).lines shouldBe listOf("\u00A0 a")
    }

    @Test
    fun lineWidthIsClamped() {
        UiTextMetrics().lineWidth(line = "a".repeat(100_000), style = UiTextStyle.H1) shouldBe UiLayoutTokens.MAX_DP
    }
}
