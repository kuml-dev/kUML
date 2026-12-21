package dev.kuml.ui.dsl

import io.kotest.matchers.shouldBe
import kotlin.test.Test

/**
 * Documents the PROVISIONAL decision on letters without a Unicode decomposition (ADR-0019 spike,
 * "to be confirmed"). Change `EXTRA_LETTER_FOLDS` and this test together.
 */
class ExtraLetterFoldsTest {
    private fun slug(text: String) = Slug.of(text = text)

    @Test
    fun provisionalFolds() {
        slug("Søren") shouldBe "soren"
        slug("Æsir") shouldBe "aesir"
        slug("Œuvre") shouldBe "oeuvre"
        slug("Łódź") shouldBe "lodz"
        slug("Đorđe") shouldBe "dorde"
        slug("Þór") shouldBe "thor"
        slug("ı") shouldBe "i"
    }

    @Test
    fun tableHasExactlyTheEightLetters() {
        EXTRA_LETTER_FOLDS.size shouldBe 8
    }
}
