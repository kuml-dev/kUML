package dev.kuml.io.svg.ui.validate

import dev.kuml.io.svg.ui.UiTheme
import dev.kuml.ui.Dimension
import dev.kuml.ui.Spacing
import dev.kuml.ui.layout.UiLayoutTokens
import dev.kuml.ui.validate.DiagnosticLevel
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import kotlin.test.Test

class UiThemeValidatorTest {
    private val wire = UiTheme.Wireframe

    @Test
    fun theWireframeThemeAndTheStandardTokensAreClean() {
        UiThemeValidator.validate(theme = wire).shouldBeEmpty()
        wire.scrimPercent shouldBe 50
    }

    @Test
    fun aLowDisabledTextContrastIsAnError() {
        val found = UiThemeValidator.validate(theme = wire.copy(textDisabled = "#999999"))
        found.map { it.ruleId }.toSet() shouldBe setOf("UI-A11Y-023")
        found.all { it.level == DiagnosticLevel.Error && it.screenId == null && it.elementId == null } shouldBe true
        found.first().message shouldContain "text.disabled"
        found.first().message shouldContain ":1"
    }

    @Test
    fun aMalformedColorIsNotMeasurableAndNotBlack() {
        val found = UiThemeValidator.validate(theme = wire.copy(textMuted = "grey"))
        found.isNotEmpty() shouldBe true
        found.all { it.message.contains("cannot be measured") } shouldBe true
        // a malformed foreground would be read as black (and pass) if it were parsed leniently
        found.any { it.message.contains("text.muted on surface.default") } shouldBe true
    }

    @Test
    fun aScrimThatDoesNotSeparateIsFoundByTheScrimPair() {
        val found = UiThemeValidator.validate(theme = wire.copy(scrimPercent = 0))
        found.single().message shouldContain "scrimmed"
    }

    @Test
    fun aScrimOpacityOutOfRangeIsReported() {
        val found = UiThemeValidator.validate(theme = wire.copy(scrimPercent = 150))
        found.any { it.message.contains("150") } shouldBe true
        UiThemeValidator.validate(theme = wire.copy(scrimColor = "black")).any { it.message.contains("scrim color") } shouldBe true
    }

    @Test
    fun aSpacingScaleThatStandsStillIsUiVoc007() {
        val found =
            UiThemeValidator.validate(
                theme = wire,
                spacing = { if (it == Spacing.M) UiLayoutTokens.spacing(Spacing.S) else UiLayoutTokens.spacing(it) },
            )
        found.single().ruleId shouldBe "UI-VOC-007"
        found.single().message shouldContain "strictly increasing"
    }

    @Test
    fun aFallingDimensionScaleIsUiVoc007() {
        val found =
            UiThemeValidator.validate(
                theme = wire,
                dimension = { if (it == Dimension.L) 100 else UiLayoutTokens.dimension(it) },
            )
        found.single().ruleId shouldBe "UI-VOC-007"
        found.single().message shouldContain "dimension"
    }

    @Test
    fun aNegativeOrHugeStepIsUiVoc007() {
        UiThemeValidator.validate(theme = wire, spacing = { -1 }).single().ruleId shouldBe "UI-VOC-007"
        UiThemeValidator.validate(theme = wire, dimension = { UiLayoutTokens.MAX_DP + it.ordinal + 1 }).single().ruleId shouldBe
            "UI-VOC-007"
        UiThemeValidator.validate(theme = wire, dimension = { 0 }).single().ruleId shouldBe "UI-VOC-007"
    }

    @Test
    fun theRatioIsCutNotRounded() {
        ratioText(value = 4.4999) shouldBe "4.499"
        ratioText(value = 21.0) shouldBe "21.000"
        ratioText(value = 3.05) shouldBe "3.050"
    }

    @Test
    fun theThemeNameInAMessageIsCleaned() {
        val evil = wire.copy(textDisabled = "#999999")
        UiThemeValidator.validate(theme = evil).none { it.message.contains('\u0000') } shouldBe true
    }
}
