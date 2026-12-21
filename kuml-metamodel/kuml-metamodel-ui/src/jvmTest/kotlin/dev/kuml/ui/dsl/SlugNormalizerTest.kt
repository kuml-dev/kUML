package dev.kuml.ui.dsl

import io.kotest.matchers.shouldBe
import java.text.Normalizer
import kotlin.test.Test

/** Checks the table-based slug against the JVM `Normalizer` as reference (JVM only). */
class SlugNormalizerTest {
    private val marks = Regex("\\p{Mn}")

    private fun stripped(c: Char): String = Normalizer.normalize(c.toString(), Normalizer.Form.NFKD).replace(marks, "")

    private fun reference(text: String): String {
        var s = text.lowercase()
        for ((k, v) in GERMAN_FOLDS) s = s.replace(k.toString(), v)
        for ((k, v) in EXTRA_LETTER_FOLDS) s = s.replace(k.toString(), v)
        s = Normalizer.normalize(s, Normalizer.Form.NFKD).replace(marks, "")
        return s
            .replace(Regex("[^a-z0-9]"), "-")
            .replace(Regex("-+"), "-")
            .trim('-')
    }

    @Test
    fun everyTableEntryEqualsNfkdWithoutMarks() {
        for ((c, v) in LATIN_DECOMPOSITION) {
            stripped(c) shouldBe v
        }
    }

    @Test
    fun charactersOutsideTheTableNeedNoDecomposition() {
        for (cp in 0x00A0..0x017F) {
            val c = cp.toChar()
            if (c in LATIN_DECOMPOSITION) continue
            val nfkd = Normalizer.normalize(c.toString(), Normalizer.Form.NFKD)
            (nfkd == c.toString() || stripped(c).isBlank()) shouldBe true
        }
    }

    @Test
    fun slugEqualsTheJvmReferenceForTheWholeLatinRange() {
        for (cp in 0x0000..0x017F) {
            if (cp in 0xD800..0xDFFF) continue
            val text = "x" + cp.toChar() + "y"
            Slug.of(text = text) shouldBe reference(text)
        }
    }
}
