package dev.kuml.ui.dsl

import io.kotest.matchers.shouldBe
import kotlin.test.Test

/**
 * Fingerprint of the slug over U+0000..U+024F: the same value on JVM, JS and Wasm proves that the
 * table-based slug does not depend on a platform normalizer.
 */
class SlugFingerprintTest {
    private fun fnv1a64(text: String): ULong {
        var hash = 0xcbf29ce484222325uL
        for (b in text.encodeToByteArray()) {
            hash = (hash xor b.toUByte().toULong()) * 0x100000001b3uL
        }
        return hash
    }

    @Test
    fun fingerprintIsPlatformIndependent() {
        val joined = (0..0x24F).joinToString(separator = "|") { Slug.of(text = "x" + it.toChar() + "y") }
        fnv1a64(joined).toString() shouldBe EXPECTED
    }

    @Test
    fun latinDecompositionTableSize() {
        LATIN_DECOMPOSITION.size shouldBe 176
    }

    private companion object {
        const val EXPECTED = "5844648891118853969"
    }
}
