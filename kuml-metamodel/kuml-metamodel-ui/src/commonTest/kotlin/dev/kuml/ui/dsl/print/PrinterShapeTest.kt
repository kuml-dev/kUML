package dev.kuml.ui.dsl.print

import dev.kuml.core.model.KumlMetaValue
import dev.kuml.ui.UiModel
import dev.kuml.ui.dsl.ui
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.string.shouldStartWith
import kotlin.test.Test

class PrinterShapeTest {
    @Test
    fun everyFixturePrintsDeterministically() {
        for ((name, fixture) in allPrintFixtures()) {
            val first = UiDslPrinter.print(model = fixture())
            val second = UiDslPrinter.print(model = fixture())
            check(first == second) { "Fixture '$name' prints differently on the second run" }
        }
    }

    @Test
    fun outputUsesLfSpacesAndEndsWithOneNewline() {
        for ((name, fixture) in allPrintFixtures()) {
            val text = UiDslPrinter.print(model = fixture())
            check(text.endsWith("}\n") || text.contains("// TODO")) { "Fixture '$name' does not end with a closing brace" }
            check(!text.endsWith("\n\n")) { "Fixture '$name' ends with a blank line" }
            check('\r' !in text && '\t' !in text) { "Fixture '$name' contains CR or tab" }
            check(text.lines().none { it.endsWith(" ") }) { "Fixture '$name' has trailing spaces" }
        }
    }

    @Test
    fun noLineIsLongerThanTheLimitUnlessItHoldsOneLongString() {
        for ((name, fixture) in allPrintFixtures()) {
            for (line in UiDslPrinter.print(model = fixture()).lines()) {
                if (line.length > MAX_LINE_WIDTH && !line.endsWith(",")) {
                    check(line.count { it == ',' } <= 1 || line.trimStart().startsWith("\"")) {
                        "Fixture '$name' has an overlong multi-argument line: $line"
                    }
                }
            }
        }
    }

    @Test
    fun theModelHeaderCarriesNameAndLanguage() {
        UiDslPrinter.print(model = ui(name = "Ein Modell", lang = "en") { screen(title = "A") { } }) shouldStartWith
            "ui(name = \"Ein Modell\", lang = \"en\") {\n"
    }

    @Test
    fun schemaVersionIsWrittenOnlyForOtherThanOne() {
        schemaVersionArg(version = 1) shouldBe null
        schemaVersionArg(version = 2) shouldBe "schemaVersion = 2"
        schemaVersionArg(version = 17) shouldBe "schemaVersion = 17"
    }

    @Test
    fun metadataIsNotPrintedButAnnounced() {
        val model =
            ui(name = "M", lang = "de") { screen(title = "A") { } }
                .copy(metadata = mapOf("a" to KumlMetaValue.Text(value = "t"), "b" to KumlMetaValue.Flag(value = true)))
        val text = UiDslPrinter.print(model = model)
        text shouldStartWith "// TODO: metadata (2 entries) is not representable in the DSL and was not printed.\nui("
        check(!text.contains("\"t\""))
    }

    @Test
    fun aModelWithoutMetadataHasNoComment() {
        check("TODO" !in UiDslPrinter.print(model = loginExample()))
    }

    @Test
    fun aModelWithoutScreensPrintsAnEmptyUiBlock() {
        UiDslPrinter.print(model = UiModel(name = "Leer", lang = "de", screens = emptyList())) shouldBe
            "ui(name = \"Leer\", lang = \"de\") { }\n"
    }

    @Test
    fun emptyScreensUseTheEmptyBlockForm() {
        UiDslPrinter.print(model = emptyExample()) shouldContain "screen(\"Leerer Screen\") { }"
    }
}
