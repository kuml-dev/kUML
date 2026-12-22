package dev.kuml.io.svg.ui.validate

import dev.kuml.io.svg.ui.WcagContrast
import io.kotest.matchers.shouldBe
import kotlin.math.round
import kotlin.test.Test

/**
 * Reference values from the WCAG 2.2 formula (relative luminance of sRGB, success criterion 1.4.3), recomputed
 * independently of the implementation and cross-checked with the well-known pairs: black on white is 21:1,
 * #767676 on white is the lightest gray that reaches 4.5:1, #777777 does not.
 */
class WcagContrastTest {
    private fun ratio3(
        a: String,
        b: String,
    ): Double? = WcagContrast.ratio(foreground = a, background = b)?.let { round(it * 1000) / 1000 }

    @Test
    fun blackOnWhiteIsTwentyOneInBothOrders() {
        ratio3(a = "#000000", b = "#FFFFFF") shouldBe 21.0
        ratio3(a = "#FFFFFF", b = "#000000") shouldBe 21.0
    }

    @Test
    fun identicalColorsGiveOne() {
        ratio3(a = "#FFFFFF", b = "#FFFFFF") shouldBe 1.0
        ratio3(a = "#123456", b = "#123456") shouldBe 1.0
    }

    @Test
    fun referencePairsOnWhite() {
        ratio3(a = "#767676", b = "#FFFFFF") shouldBe 4.542
        ratio3(a = "#777777", b = "#FFFFFF") shouldBe 4.478
        ratio3(a = "#808080", b = "#FFFFFF") shouldBe 3.949
        ratio3(a = "#FF0000", b = "#FFFFFF") shouldBe 3.998
        ratio3(a = "#595959", b = "#FFFFFF") shouldBe 7.005
        ratio3(a = "#1A1A1A", b = "#FFFFFF") shouldBe 17.404
    }

    @Test
    fun theRatioIsNotRoundedUp() {
        val gray = WcagContrast.ratio(foreground = "#777777", background = "#FFFFFF")!!
        (gray >= 4.5) shouldBe false
        (WcagContrast.ratio(foreground = "#767676", background = "#FFFFFF")!! >= 4.5) shouldBe true
    }

    @Test
    fun luminanceOfWhiteAndBlack() {
        WcagContrast.relativeLuminance(color = "#FFFFFF") shouldBe 1.0
        WcagContrast.relativeLuminance(color = "#000000") shouldBe 0.0
    }

    @Test
    fun caseDoesNotMatter() {
        WcagContrast.ratio(foreground = "#abcdef", background = "#FEDCBA") shouldBe
            WcagContrast.ratio(foreground = "#ABCDEF", background = "#fedcba")
    }

    @Test
    fun malformedColorsAreNullAndNeverBlack() {
        for (bad in listOf("#12345", "123456", "#GG0000", "", "#1234567", "red", "#12 456")) {
            WcagContrast.parse(color = bad) shouldBe null
            WcagContrast.ratio(foreground = bad, background = "#FFFFFF") shouldBe null
            WcagContrast.ratio(foreground = "#FFFFFF", background = bad) shouldBe null
            WcagContrast.relativeLuminance(color = bad) shouldBe null
        }
    }

    @Test
    fun parseReturnsTheChannels() {
        WcagContrast.parse(color = "#0A10FF")!!.toList() shouldBe listOf(10, 16, 255)
    }
}
