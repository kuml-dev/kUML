package dev.kuml.plugin.loader.text

import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe

class PluginDisplayTextTest :
    FunSpec({
        test("control, format and separator characters are replaced") {
            val esc = 0x1b.toChar()
            val c1 = 0x9b.toChar()
            val bidi = 0x202e.toChar()
            val zeroWidth = 0x200b.toChar()
            val lineSeparator = 0x2028.toChar()
            PluginDisplayText.sanitize(raw = "a${esc}b\r\nc${c1}d${bidi}e${zeroWidth}f$lineSeparator") shouldBe "a?b??c?d?e?f?"
        }

        test("supplementary tag characters are replaced once") {
            PluginDisplayText.sanitize(raw = "x" + String(Character.toChars(0xE0041))) shouldBe "x?"
        }

        test("a lone surrogate is replaced, a pair is kept") {
            val emoji = String(Character.toChars(0x1F600))
            PluginDisplayText.sanitize(raw = "a" + 0xD800.toChar() + emoji) shouldBe "a?$emoji"
        }

        test("long text is cut without splitting a surrogate pair") {
            val emoji = String(Character.toChars(0x1F600))
            PluginDisplayText.sanitize(raw = "ab$emoji$emoji", maxLength = 4) shouldBe "ab…"
            PluginDisplayText.sanitize(raw = "abcd", maxLength = 4) shouldBe "abcd"
            PluginDisplayText.sanitize(raw = "abcde", maxLength = 4) shouldBe "abc…"
        }
    })
