package dev.kuml.ui.dsl

import dev.kuml.ui.UiModel
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.matchers.shouldBe
import kotlin.test.Test

class UiEntryTest {
    @Test
    fun nameAndLanguage() {
        val model = ui(name = "Konto", lang = "de") { }
        model.name shouldBe "Konto"
        model.lang shouldBe "de"
        model.screens shouldBe emptyList()
        model.metadata shouldBe emptyMap()
    }

    @Test
    fun schemaVersionDefaultsToOne() {
        ui(name = "m", lang = "en") { }.schemaVersion shouldBe 1
        ui(name = "m", lang = "en", schemaVersion = 1) { }.schemaVersion shouldBe 1
        UiModel.DEFAULT_SCHEMA_VERSION shouldBe 1
    }

    @Test
    fun unknownSchemaVersionIsRejected() {
        shouldThrow<IllegalArgumentException> { ui(name = "m", lang = "en", schemaVersion = 2) { } }
    }

    @Test
    fun screensKeepDeclarationOrder() {
        val model =
            ui(name = "m", lang = "en") {
                screen(title = "A") { }
                screen(title = "B") { }
                screen(title = "C") { }
            }
        model.screens.map { it.title } shouldBe listOf("A", "B", "C")
    }

    private fun sample(): UiModel =
        ui(name = "m", lang = "en") {
            screen(title = "A") {
                section(title = "x") {
                    text(content = "t")
                    row { action(label = "go") }
                }
                form { field(label = "f") }
            }
            screen(title = "B", id = "bee") { text(content = "t") }
        }

    @Test
    fun buildingTwiceGivesEqualModels() {
        sample() shouldBe sample()
    }

    @Test
    fun provisionalIdsAreMarkedAndUnique() {
        val ids = allIds(sample())
        ids.size shouldBe ids.toSet().size
        for (id in ids) {
            if (id != "bee") (id.startsWith("~")) shouldBe true
        }
    }

    @Test
    fun explicitIdsStayUnchanged() {
        val model =
            ui(name = "m", lang = "en") {
                screen(title = "A", id = "login") {
                    text(content = "t", id = "greeting")
                    action(label = "go", id = "go-1")
                }
            }
        val ids = allIds(model)
        ids.contains("login") shouldBe true
        ids.contains("greeting") shouldBe true
        ids.contains("go-1") shouldBe true
    }

    @Test
    fun numberingIsIndependentOfExplicitIds() {
        val plain =
            ui(name = "m", lang = "en") {
                screen(title = "A") {
                    text(content = "t")
                    text(content = "u")
                }
            }
        val withExplicit =
            ui(name = "m", lang = "en") {
                screen(title = "A") {
                    text(content = "t", id = "x")
                    text(content = "u")
                }
            }
        // The second text keeps the same provisional key in both builds.
        plain.screens
            .single()
            .content()[1]
            .id shouldBe
            withExplicit.screens
                .single()
                .content()[1]
                .id
    }

    @Test
    fun counterIsPerCall() {
        val first = ui(name = "m", lang = "en") { screen(title = "A") { text(content = "t") } }
        val second = ui(name = "m", lang = "en") { screen(title = "A") { text(content = "t") } }
        allIds(first) shouldBe allIds(second)
    }
}
