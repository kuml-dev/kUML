package dev.kuml.ui.dsl.print

import dev.kuml.ui.FieldKind
import dev.kuml.ui.dsl.contentModel
import dev.kuml.ui.dsl.ui
import io.kotest.matchers.shouldBe
import kotlin.test.Test

/** Every building block prints as the ADR rules say: only what differs from the defaults of its context. */
class PrinterBlocksTest {
    private fun check(name: String) {
        val fixture = blockFixtures().single { it.name == name }
        printedContent(block = fixture.build) shouldBe fixture.expected
    }

    @Test
    fun leafBlocksWithDefaults() {
        for (name in listOf("text", "divider", "icon-decorative", "image-alt", "image-decorative", "placeholder", "stat", "notice")) {
            check(name = name)
        }
        for (name in listOf("chip", "spacer", "action", "field")) check(name = name)
    }

    @Test
    fun leafBlocksWithParameters() {
        for (name in listOf("text-params", "divider-params", "icon-labeled", "image-ratio", "placeholder-params", "stat-params")) {
            check(name = name)
        }
        for (name in listOf("notice-params", "chip-params", "spacer-size", "action-params", "field-params")) check(name = name)
    }

    @Test
    fun containersPrintTheirChildren() {
        for (name in listOf("section", "section-params", "card-defaults-differ-from-section", "containers", "form-params")) {
            check(name = name)
        }
    }

    @Test
    fun detailAndCollection() {
        for (name in listOf("detail", "collection-minimal", "collection-params")) check(name = name)
    }

    @Test
    fun tabsSelectionRules() {
        for (name in listOf(
            "tabs-first-selected-by-default",
            "tabs-second-selected",
            "tabs-first-selected-explicitly",
            "tabs-several-selected",
        )) {
            check(name = name)
        }
    }

    @Test
    fun everyFieldKindHasItsLiteral() {
        for ((kind, expected) in fieldKindFixtures()) {
            val model = contentModel { field(label = "F", kind = kind) }
            bodyOf(model = model) shouldBe expected
        }
    }

    @Test
    fun everyBlockFixtureIsCovered() {
        // A new fixture must be named in one of the tests above; this keeps the list and the tests in step.
        val covered =
            setOf(
                "text",
                "divider",
                "icon-decorative",
                "image-alt",
                "image-decorative",
                "placeholder",
                "stat",
                "notice",
                "chip",
                "spacer",
                "action",
                "field",
                "text-params",
                "divider-params",
                "icon-labeled",
                "image-ratio",
                "placeholder-params",
                "stat-params",
                "notice-params",
                "chip-params",
                "spacer-size",
                "action-params",
                "field-params",
                "section",
                "section-params",
                "card-defaults-differ-from-section",
                "containers",
                "form-params",
                "detail",
                "collection-minimal",
                "collection-params",
                "tabs-first-selected-by-default",
                "tabs-second-selected",
                "tabs-first-selected-explicitly",
                "tabs-several-selected",
            )
        blockFixtures().map { it.name }.toSet() shouldBe covered
    }

    @Test
    fun theFrameIsTheUiCallWithTheScreen() {
        val model = ui(name = "M", lang = "de") { screen(title = "S") { } }
        UiDslPrinter.print(model = model) shouldBe "ui(name = \"M\", lang = \"de\") {\n    screen(\"S\") { }\n}\n"
        FieldKind.Text shouldBe FieldKind.Text
    }
}
