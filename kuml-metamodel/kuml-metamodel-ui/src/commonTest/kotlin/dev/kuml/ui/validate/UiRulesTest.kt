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
            "UI-VOC-007" to DiagnosticLevel.Error,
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
            "UI-A11Y-001" to DiagnosticLevel.Error,
            "UI-A11Y-004" to DiagnosticLevel.Error,
            "UI-A11Y-005" to DiagnosticLevel.Error,
            "UI-A11Y-008" to DiagnosticLevel.Warning,
            "UI-A11Y-009" to DiagnosticLevel.Warning,
            "UI-A11Y-010" to DiagnosticLevel.Hint,
            "UI-A11Y-011" to DiagnosticLevel.Warning,
            "UI-A11Y-012" to DiagnosticLevel.Error,
            "UI-A11Y-013" to DiagnosticLevel.Hint,
            "UI-A11Y-014" to DiagnosticLevel.Warning,
            "UI-A11Y-015" to DiagnosticLevel.Warning,
            "UI-A11Y-016" to DiagnosticLevel.Warning,
            "UI-A11Y-017" to DiagnosticLevel.Warning,
            "UI-A11Y-018" to DiagnosticLevel.Warning,
            "UI-A11Y-019" to DiagnosticLevel.Error,
            "UI-A11Y-020" to DiagnosticLevel.Hint,
            "UI-A11Y-021" to DiagnosticLevel.Hint,
            "UI-A11Y-022" to DiagnosticLevel.Warning,
            "UI-A11Y-023" to DiagnosticLevel.Error,
        )

    @Test
    fun exactlyTheSixtySevenRulesOfTheSpecTable() {
        UiRules.all shouldHaveSize 67
        UiRules.all.map { it.id } shouldBe expected.keys.toList()
        UiRules.all.map { it.id }.toSet() shouldHaveSize 67
    }

    @Test
    fun levelsEqualTheSpecTable() {
        for (rule in UiRules.all) {
            rule.level shouldBe expected.getValue(rule.id)
        }
    }

    @Test
    fun deliberateGapsStayGaps() {
        for (id in listOf("UI-STR-007", "UI-VOC-002", "UI-VOC-016", "UI-A11Y-002", "UI-A11Y-003", "UI-A11Y-006", "UI-A11Y-007")) {
            UiRules.byId(id = id) shouldBe null
        }
        UiRules.all.count { it.id.startsWith("UI-A11Y") } shouldBe 19
    }

    @Test
    fun theSourceOfARuleSaysWhichInputItNeeds() {
        fun idsOf(source: UiRuleSource) =
            UiRules.all
                .filter { it.source == source }
                .map { it.id }
                .toSet()
        idsOf(source = UiRuleSource.Builder) shouldBe setOf("UI-STR-002")
        idsOf(source = UiRuleSource.Layout) shouldBe setOf("UI-A11Y-016", "UI-A11Y-022")
        idsOf(source = UiRuleSource.Theme) shouldBe setOf("UI-VOC-007", "UI-A11Y-011", "UI-A11Y-023")
        UiRules.all
            .filter { !it.checkedOnModel }
            .map { it.id }
            .toSet() shouldBe
            setOf("UI-STR-002", "UI-A11Y-016", "UI-A11Y-022", "UI-VOC-007", "UI-A11Y-011", "UI-A11Y-023")
        UiRules.byId(id = "UI-DLG-007") shouldNotBe null
    }

    @Test
    fun diagnosticTakesTheLevelFromTheTableAndRejectsAnUnknownId() {
        val d = UiRules.diagnostic(ruleId = "UI-A11Y-022", message = "m", screenId = "s", elementId = "e", variant = "v")
        d.level shouldBe DiagnosticLevel.Warning
        d.screenId shouldBe "s"
        d.elementId shouldBe "e"
        d.variant shouldBe "v"
        shouldThrow<IllegalArgumentException> { UiRules.diagnostic(ruleId = "UI-XXX-001", message = "m", screenId = null) }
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
        for (family in listOf("UI-DLG-", "UI-ID-", "UI-STR-", "UI-VOC-", "UI-STA-", "UI-A11Y-")) {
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
