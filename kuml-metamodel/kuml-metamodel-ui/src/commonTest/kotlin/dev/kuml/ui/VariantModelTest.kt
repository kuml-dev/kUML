package dev.kuml.ui

import io.kotest.matchers.shouldBe
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlin.test.Test

class VariantModelTest {
    @Test
    fun aScreenWithoutVariantsHasAnEmptyList() {
        val screen = testScreen().copy(variants = emptyList())
        screen.variants shouldBe emptyList()
    }

    @Test
    fun copyKeepsVariants() {
        val screen = testScreen()
        screen.variants.size shouldBe 2
        screen.copy(title = "Other").variants shouldBe screen.variants
    }

    @Test
    fun valueEquality() {
        val a = Patch(targetId = "x", state = UiState.Loading, open = null, selectedTabId = null)
        a shouldBe Patch(targetId = "x", state = UiState.Loading, open = null, selectedTabId = null)
        ScreenVariant(name = "v", screenState = null, patches = listOf(a)) shouldBe
            ScreenVariant(name = "v", screenState = null, patches = listOf(a))
    }

    @Test
    fun variantsRoundTripThroughJson() {
        val model = fullModel()
        UiJson.decode(UiJson.encode(model)) shouldBe model
    }

    @Test
    fun unsetPatchFieldsAreWrittenAsNull() {
        val model = UiModel(name = "n", lang = "de", screens = listOf(testScreen().copy(variants = testVariants())))
        val text = UiJson.encode(model)
        val tree = UiJson.json.parseToJsonElement(text) as JsonObject
        val screen = (tree["screens"] as kotlinx.serialization.json.JsonArray)[0] as JsonObject
        val variants = screen["variants"] as kotlinx.serialization.json.JsonArray
        val patch = ((variants[0] as JsonObject)["patches"] as kotlinx.serialization.json.JsonArray)[1] as JsonObject
        patch["state"] shouldBe JsonNull
        patch["open"] shouldBe JsonNull
    }

    @Test
    fun jsonWithoutVariantsStillDecodes() {
        val model = UiModel(name = "n", lang = "de", screens = listOf(testScreen().copy(variants = emptyList())))
        val tree = UiJson.json.parseToJsonElement(UiJson.encode(model)) as JsonObject
        val screens =
            (tree["screens"] as kotlinx.serialization.json.JsonArray).map { screen ->
                JsonObject((screen as JsonObject) - "variants")
            }
        val old = JsonObject(tree + ("screens" to kotlinx.serialization.json.JsonArray(screens)))
        UiJson.decode(old.toString()) shouldBe model
    }

    @Test
    fun schemaVersionStaysOne() {
        fullModel().schemaVersion shouldBe 1
    }
}
