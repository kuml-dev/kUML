package dev.kuml.io.svg.ui.validate

import dev.kuml.io.svg.ui.UiStatusMarker
import dev.kuml.io.svg.ui.UiTheme
import dev.kuml.io.svg.ui.contentModel
import dev.kuml.ui.ElementRef
import dev.kuml.ui.RegionKind
import dev.kuml.ui.Severity
import dev.kuml.ui.UiModel
import dev.kuml.ui.UiState
import dev.kuml.ui.dsl.ui
import dev.kuml.ui.validate.UiDiagnostic
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.shouldBe
import kotlin.test.Test

class UiThemeModelRulesTest {
    private val colorOnly = UiTheme.Wireframe.copy(statusMarker = UiStatusMarker.ColorOnly)
    private val bad = UiState.Error(message = "bad")

    private fun run(
        model: UiModel,
        theme: UiTheme,
    ): List<UiDiagnostic> = mutableListOf<UiDiagnostic>().also { UiThemeModelRules.check(model = model, theme = theme, out = it) }

    @Test
    fun aFieldInTheErrorStateIsReportedWhenTheThemeMarksByColorOnly() {
        val model = contentModel { field(label = "Name", state = bad, id = "f") }
        val found = run(model = model, theme = colorOnly)
        found.map { it.ruleId } shouldBe listOf("UI-A11Y-011")
        found.single().elementId shouldBe "f"
        found.single().screenId shouldBe "s"
        run(model = model, theme = UiTheme.Wireframe).shouldBeEmpty()
    }

    @Test
    fun anErrorNoticeIsReportedEvenInTheDefaultState() {
        val model = contentModel { notice(message = "Failed", severity = Severity.Error, id = "n") }
        run(model = model, theme = colorOnly).single().elementId shouldBe "n"
        contentModel {
            notice(
                message = "Heads up",
                severity = Severity.Warning,
            )
        }.let { run(model = it, theme = colorOnly).shouldBeEmpty() }
    }

    @Test
    fun anErrorOnlyThroughAVariantPatchNamesTheVariant() {
        val model =
            ui(name = "m", lang = "en") {
                screen(title = "S", id = "s") {
                    lateinit var field: ElementRef
                    region(kind = RegionKind.Content) { field = field(label = "Name", id = "f") }
                    variant(name = "Failed") { patch(target = field) { state = bad } }
                    variant(name = "error", screenState = bad) { }
                }
            }
        val found = run(model = model, theme = colorOnly)
        found.map { it.variant } shouldBe listOf("Failed", "error")
        found.first().elementId shouldBe "f"
        found.last().elementId shouldBe null
        run(model = model, theme = UiTheme.Wireframe).shouldBeEmpty()
    }

    @Test
    fun theFindingsPerScreenAreCut() {
        val model = contentModel { repeat(300) { field(label = "F$it", state = bad, id = "f$it") } }
        val found = run(model = model, theme = colorOnly)
        // 100 findings plus one element-less closing note
        found.size shouldBe 101
        found.count { it.elementId == null } shouldBe 1
    }

    @Test
    fun exactlyTheLimitGetsNoClosingNote() {
        val model = contentModel { repeat(100) { field(label = "F$it", state = bad, id = "f$it") } }
        val found = run(model = model, theme = colorOnly)
        found.size shouldBe 100
        found.none { it.elementId == null } shouldBe true
    }
}
