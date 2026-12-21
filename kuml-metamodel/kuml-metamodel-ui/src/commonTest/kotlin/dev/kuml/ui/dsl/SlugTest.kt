package dev.kuml.ui.dsl

import io.kotest.matchers.shouldBe
import kotlin.test.Test

class SlugTest {
    private fun slug(text: String) = Slug.of(text = text)

    @Test
    fun latinAndGermanExamples() {
        slug("E-Mail") shouldBe "e-mail"
        slug("Passwort zurücksetzen") shouldBe "passwort-zuruecksetzen"
        slug("Straße") shouldBe "strasse"
        slug("ÄÖÜ") shouldBe "aeoeue"
        slug("Café") shouldBe "cafe"
        slug("Señor") shouldBe "senor"
    }

    @Test
    fun separatorsCollapseAndAreTrimmed() {
        slug("  Hallo,  Welt! ") shouldBe "hallo-welt"
        slug("Version 2.0") shouldBe "version-2-0"
    }

    @Test
    fun compatibilityDecompositions() {
        slug("\u00BD") shouldBe "1-2"
        slug("\u013F") shouldBe "l"
        slug("\u0149") shouldBe "n"
    }

    @Test
    fun combiningMarksTypedDirectlyAreDropped() {
        slug("e\u0301") shouldBe "e"
        slug("\u0130") shouldBe "i"
    }

    @Test
    fun emptyRestIsReportedAsEmptyString() {
        slug("---") shouldBe ""
        slug("日本") shouldBe ""
        slug("\uD83D\uDE00") shouldBe ""
        slug("\u0180") shouldBe ""
        slug("") shouldBe ""
    }
}
