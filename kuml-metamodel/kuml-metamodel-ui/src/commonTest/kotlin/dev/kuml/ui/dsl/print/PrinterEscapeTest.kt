package dev.kuml.ui.dsl.print

import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import kotlin.test.Test

class PrinterEscapeTest {
    @Test
    fun quotesBackslashesAndTemplates() {
        quote(value = "a\"b\\c\$d") shouldBe "\"a\\\"b\\\\c\\\$d\""
    }

    @Test
    fun usualLineBreaksUseShortEscapes() {
        quote(value = "a\nb\r\tc") shouldBe "\"a\\nb\\r\\tc\""
    }

    @Test
    fun invisibleCharactersUseLowercaseUnicodeEscapes() {
        quote(value = "\u0001\u007F\u0085\u2028\u2029\uFEFF") shouldBe "\"\\u0001\\u007f\\u0085\\u2028\\u2029\\ufeff\""
    }

    @Test
    fun validSurrogatePairsStayLoneSurrogatesAreEscaped() {
        quote(value = "\uD83D\uDE00") shouldBe "\"\uD83D\uDE00\""
        quote(value = "a\uD83Db") shouldBe "\"a\\ud83db\""
        quote(value = "a\uDE00b") shouldBe "\"a\\ude00b\""
        quote(value = "\uD83D") shouldBe "\"\\ud83d\""
    }

    @Test
    fun umlautsAndEmptyStringStayAsTheyAre() {
        quote(value = "äöüß") shouldBe "\"äöüß\""
        quote(value = "") shouldBe "\"\""
        quoteOrNull(value = null) shouldBe "null"
    }

    @Test
    fun theEscapeFixturePrintsEveryHostileStringEscaped() {
        val text = UiDslPrinter.print(model = escapeExample())
        text shouldContain "ui(name = \"Zitat \\\"A\\\" \\\$name\""
        text shouldContain "\\\$preis \\\${preis}"
        text shouldContain "Zeile 1\\nZeile 2\\r\\n\\tTab"
        text shouldContain "\\u0001\\u0007 \\u007f \\u0085 \\u2028\\u2029\\ufeff"
        text shouldContain "Waise \\ud83d allein \\ude00 hinten"
        text shouldContain "text(\"\")"
    }
}
