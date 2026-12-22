package dev.kuml.io.svg.ui.validate

import dev.kuml.io.svg.ui.UiStatusMarker
import dev.kuml.io.svg.ui.UiTheme
import dev.kuml.io.svg.ui.contentModel
import dev.kuml.io.svg.ui.loginModel
import dev.kuml.io.svg.ui.statesModel
import dev.kuml.ui.UiState
import dev.kuml.ui.layout.UiLayout
import dev.kuml.ui.layout.UiLayoutResult
import dev.kuml.ui.layout.UiScreenLayout
import dev.kuml.ui.validate.UiValidator
import io.kotest.matchers.shouldBe
import kotlin.test.Test

class UiRenderValidatorTest {
    @Test
    fun theStandardLayoutAndTheWireframeThemeAreClean() {
        val model = loginModel()
        UiRenderValidator.validate(model = model, layout = UiLayout.layout(model = model)) shouldBe emptyList()
    }

    @Test
    fun validateAllIsTheModelRulesPlusTheLayoutAndThemeRulesInBucketOrder() {
        val model = contentModel { field(label = "Name", state = UiState.Error(message = "bad"), id = "f") }
        val theme = UiTheme.Wireframe.copy(textDisabled = "#999999", statusMarker = UiStatusMarker.ColorOnly)
        val all = UiRenderValidator.validateAll(model = model, theme = theme)
        // model level first (the theme), then the screen
        all.map { it.screenId }.let { ids -> ids shouldBe ids.sortedBy { it != null } }
        all.filter { it.screenId == null }.map { it.ruleId }.toSet() shouldBe setOf("UI-A11Y-023")
        all.filter { it.screenId == "s" }.map { it.ruleId } shouldBe
            (UiValidator.validate(model = model).map { it.ruleId } + "UI-A11Y-011").sorted()
    }

    @Test
    fun theModelRulesOfValidateAllEqualTheValidator() {
        val model = statesModel()
        UiRenderValidator.validateAll(model = model) shouldBe UiValidator.validate(model = model)
    }

    @Test
    fun aLayoutOfAnotherScreenIsSkippedAndDoesNotThrow() {
        val foreign = UiLayout.layout(model = loginModel())
        val model = contentModel { text(content = "x") }
        UiRenderValidator.validate(model = model, layout = foreign) shouldBe emptyList()
        UiRenderValidator.validateAll(model = model, layout = foreign).none { it.screenId == "anmelden" } shouldBe true
        UiRenderValidator.validate(
            model = model,
            layout = UiLayoutResult(screens = emptyList<UiScreenLayout>(), warnings = emptyList()),
        ) shouldBe
            emptyList()
    }

    @Test
    fun theResultIsDeterministic() {
        val model = statesModel()
        val theme = UiTheme.Wireframe.copy(statusMarker = UiStatusMarker.ColorOnly)
        UiRenderValidator.validateAll(model = model, theme = theme) shouldBe UiRenderValidator.validateAll(model = model, theme = theme)
    }
}
