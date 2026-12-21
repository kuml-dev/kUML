package dev.kuml.ui

import io.kotest.matchers.shouldBe
import kotlin.test.Test

class UiEnumsTest {
    @Test
    fun spacingScaleOrder() {
        Spacing.entries.map { it.name } shouldBe listOf("None", "Xs", "S", "M", "L", "Xl")
    }

    @Test
    fun dimensionScaleOrder() {
        dev.kuml.ui.Dimension.entries
            .map { it.name } shouldBe listOf("Xs", "S", "M", "L", "Xl")
    }

    @Test
    fun enumsSerializeByName() {
        val text = UiJson.encode(fullModel())
        listOf("\"device\":\"Phone\"", "\"kind\":\"Content\"", "\"role\":\"Dialog\"").forEach {
            if (it !in text) throw AssertionError("Missing $it")
        }
    }

    @Test
    fun noHeadingStyleAndNoNavigateIntent() {
        TypeStyle.entries.map { it.name } shouldBe listOf("Body", "Caption")
        ActionIntent.entries.map { it.name } shouldBe listOf("Primary", "Secondary", "Destructive")
    }
}
