package dev.kuml.io.svg

import dev.kuml.io.svg.ui.MiniXml
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldNotContain
import kotlin.test.Test

class SvgRootTitleTest {
    private fun parsedText(name: String?): String {
        val element = MiniXml.parse(svgRootTitleElement(name = name))
        element.name shouldBe "title"
        element.attrs shouldBe emptyList()
        element.children.size shouldBe 0
        return element.text.toString()
    }

    @Test
    fun markupInNamesStaysText() {
        for (name in listOf("</title><script>alert(1)</script>", "\"><img onerror=x>", "a & b", "x]]>y", "it's")) {
            parsedText(name = name) shouldBe name
            svgRootTitleElement(name = name) shouldNotContain "<script"
            svgRootTitleElement(name = name) shouldNotContain "<img"
        }
    }

    @Test
    fun forbiddenCharactersAreReplaced() {
        parsedText(name = "a\u0000b\u000Bc") shouldBe "a b c"
        parsedText(name = "a\uD800b") shouldBe "a\uFFFDb"
        parsedText(name = "a\uDC00b") shouldBe "a\uFFFDb"
        parsedText(name = "a\uFFFEb\uFFFFc") shouldBe "a\uFFFDb\uFFFDc"
        parsedText(name = "ok \uD83D\uDE00") shouldBe "ok \uD83D\uDE00"
    }

    @Test
    fun whitespaceRunsBecomeOneSpace() {
        parsedText(name = "  a\r\n\r\nb\t\t c \n") shouldBe "a b c"
        svgRootTitleElement(name = "a\n\nb") shouldNotContain "\n"
    }

    @Test
    fun missingNamesFallBack() {
        for (name in listOf(null, "", "   ", "\u0000\u0001\n\u007F")) {
            parsedText(name = name) shouldBe "kUML diagram"
        }
    }
}
