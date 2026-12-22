package dev.kuml.ui.layout

import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldNotBeBlank
import kotlin.test.Test

class UiStringsTest {
    @Test
    fun everyKeyHasTextInEveryLanguage() {
        for (lang in listOf("de", "en")) {
            val table = UiStrings.of(lang)
            UiString.entries.forEach { table.getValue(it).shouldNotBeBlank() }
        }
    }

    @Test
    fun primarySubtagDecides() {
        UiStrings.of("de-AT") shouldBe UiStrings.of("de")
        UiStrings.of("DE_ch") shouldBe UiStrings.of("de")
        UiStrings.of("fr") shouldBe UiStrings.of("en")
        UiStrings.of("") shouldBe UiStrings.of("en")
    }
}
