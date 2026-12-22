package dev.kuml.ui.validate

import dev.kuml.ui.RegionKind
import dev.kuml.ui.dsl.UiBuildException
import dev.kuml.ui.dsl.ui
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.matchers.collections.shouldContain
import io.kotest.matchers.collections.shouldContainAll
import io.kotest.matchers.collections.shouldHaveSize
import io.kotest.matchers.shouldBe
import io.kotest.matchers.shouldNotBe
import io.kotest.matchers.string.shouldContain
import kotlin.test.Test

class UiRulesTest {
    private val expected: Map<String, DiagnosticLevel> =
        mapOf(
            "UI-DLG-001" to DiagnosticLevel.Error,
            "UI-DLG-002" to DiagnosticLevel.Error,
            "UI-DLG-003" to DiagnosticLevel.Error,
            "UI-DLG-004" to DiagnosticLevel.Error,
            "UI-DLG-005" to DiagnosticLevel.Warning,
            "UI-DLG-006" to DiagnosticLevel.Warning,
            "UI-DLG-007" to DiagnosticLevel.Error,
            "UI-DLG-008" to DiagnosticLevel.Error,
            "UI-DLG-009" to DiagnosticLevel.Hint,
            "UI-DLG-010" to DiagnosticLevel.Warning,
            "UI-DLG-011" to DiagnosticLevel.Hint,
            "UI-DLG-012" to DiagnosticLevel.Error,
            "UI-DLG-013" to DiagnosticLevel.Warning,
            "UI-ID-001" to DiagnosticLevel.Error,
            "UI-ID-002" to DiagnosticLevel.Warning,
            "UI-ID-003" to DiagnosticLevel.Error,
            "UI-ID-004" to DiagnosticLevel.Warning,
            "UI-ID-005" to DiagnosticLevel.Error,
            "UI-STR-001" to DiagnosticLevel.Error,
            "UI-STR-002" to DiagnosticLevel.Error,
            "UI-STR-003" to DiagnosticLevel.Warning,
            "UI-STR-004" to DiagnosticLevel.Warning,
            "UI-STR-005" to DiagnosticLevel.Error,
            "UI-STR-006" to DiagnosticLevel.Error,
            "UI-STR-008" to DiagnosticLevel.Error,
            "UI-STR-009" to DiagnosticLevel.Error,
            "UI-VOC-001" to DiagnosticLevel.Error,
            "UI-VOC-003" to DiagnosticLevel.Error,
            "UI-VOC-004" to DiagnosticLevel.Error,
            "UI-VOC-005" to DiagnosticLevel.Error,
            "UI-VOC-006" to DiagnosticLevel.Error,
            "UI-VOC-008" to DiagnosticLevel.Hint,
            "UI-VOC-009" to DiagnosticLevel.Warning,
            "UI-VOC-010" to DiagnosticLevel.Error,
            "UI-VOC-011" to DiagnosticLevel.Warning,
            "UI-VOC-012" to DiagnosticLevel.Warning,
            "UI-VOC-013" to DiagnosticLevel.Warning,
            "UI-VOC-014" to DiagnosticLevel.Hint,
            "UI-VOC-015" to DiagnosticLevel.Warning,
            "UI-STA-001" to DiagnosticLevel.Error,
            "UI-STA-002" to DiagnosticLevel.Error,
            "UI-STA-003" to DiagnosticLevel.Error,
            "UI-STA-004" to DiagnosticLevel.Error,
            "UI-STA-005" to DiagnosticLevel.Hint,
            "UI-STA-006" to DiagnosticLevel.Hint,
            "UI-STA-007" to DiagnosticLevel.Error,
            "UI-STA-008" to DiagnosticLevel.Error,
        )

    @Test
    fun exactlyTheFortySevenRulesOfTheSpecTable() {
        UiRules.all shouldHaveSize 47
        UiRules.all.map { it.id } shouldBe expected.keys.toList()
        UiRules.all.map { it.id }.toSet() shouldHaveSize 47
    }

    @Test
    fun levelsEqualTheSpecTable() {
        for (rule in UiRules.all) {
            rule.level shouldBe expected.getValue(rule.id)
        }
    }

    @Test
    fun deliberateGapsStayGapsAndTheA11yFamilyIsAbsent() {
        UiRules.byId(id = "UI-STR-007") shouldBe null
        UiRules.byId(id = "UI-VOC-002") shouldBe null
        UiRules.byId(id = "UI-VOC-007") shouldBe null
        UiRules.all.none { it.id.startsWith("UI-A11Y") } shouldBe true
    }

    @Test
    fun onlyStrTwoIsNotCheckedOnTheModel() {
        UiRules.all.filter { !it.checkedOnModel }.map { it.id } shouldBe listOf("UI-STR-002")
        UiRules.byId(id = "UI-DLG-007") shouldNotBe null
    }

    @Test
    fun strTwoIsEnforcedByTheBuilderNotTheValidator() {
        val e =
            shouldThrow<UiBuildException> {
                ui(name = "m", lang = "en") {
                    screen(title = "S") {
                        region(kind = RegionKind.Content) { text(content = "inside") }
                        text(content = "outside")
                    }
                }
            }
        e.ruleId shouldBe "UI-STR-002"
        e.message shouldContain "region(RegionKind.Content)"
    }

    @Test
    fun idsAscendWithinTheirFamily() {
        for (family in listOf("UI-DLG-", "UI-ID-", "UI-STR-", "UI-VOC-", "UI-STA-")) {
            val numbers = UiRules.all.filter { it.id.startsWith(family) }.map { it.id.removePrefix(family).toInt() }
            numbers shouldBe numbers.sorted()
        }
    }

    @Test
    fun theLevelOfAFindingComesFromTheTable() {
        val model = validModel().mapDialog { it.copy(closeOnEscape = false) }
        val finding = diagnose(model = model).single()
        finding.ruleId shouldBe "UI-DLG-005"
        finding.level shouldBe UiRules.byId(id = "UI-DLG-005")?.level
        UiRules.all.map { it.id } shouldContainAll listOf("UI-DLG-005")
        UiRules.all.map { it.id } shouldContain "UI-STR-009"
    }
}
