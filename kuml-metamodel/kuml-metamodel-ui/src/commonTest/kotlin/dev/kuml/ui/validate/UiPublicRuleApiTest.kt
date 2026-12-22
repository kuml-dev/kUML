package dev.kuml.ui.validate

import dev.kuml.ui.FieldKind
import dev.kuml.ui.RegionKind
import dev.kuml.ui.canonicalRank
import dev.kuml.ui.dsl.ui
import io.kotest.matchers.shouldBe
import kotlin.test.Test

/** The public pieces other modules build their rules on (wave 1d-1). */
class UiPublicRuleApiTest {
    @Test
    fun theCanonicalRankOrdersTheRegions() {
        RegionKind.entries.sortedBy { it.canonicalRank() } shouldBe
            listOf(RegionKind.Header, RegionKind.Navigation, RegionKind.Content, RegionKind.Footer)
    }

    @Test
    fun theComparatorPutsTheBaseModelFirstThenRuleElementAndMessage() {
        fun d(
            rule: String,
            element: String?,
            variant: String?,
            message: String = "m",
        ) = UiRules.diagnostic(ruleId = rule, message = message, screenId = "s", elementId = element, variant = variant)

        val unsorted =
            listOf(
                d(rule = "UI-DLG-004", element = "b", variant = "v"),
                d(rule = "UI-DLG-004", element = "b", variant = null),
                d(rule = "UI-A11Y-001", element = "z", variant = null),
                d(rule = "UI-A11Y-001", element = "a", variant = null),
                d(rule = "UI-A11Y-001", element = null, variant = null),
            )
        val sorted = unsorted.sortedWith(UiDiagnosticOrder.comparator)
        sorted.map { "${it.ruleId}/${it.elementId}/${it.variant}" } shouldBe
            listOf("UI-A11Y-001/null/null", "UI-A11Y-001/a/null", "UI-A11Y-001/z/null", "UI-DLG-004/b/null", "UI-DLG-004/b/v")
    }

    @Test
    fun theTextHelperCleansAndCuts() {
        UiDiagnosticText.plain(text = "a\u0000b\nc") shouldBe "abc"
        UiDiagnosticText.quoted(text = "x") shouldBe "\"x\""
        UiDiagnosticText.plain(text = "y".repeat(100)) shouldBe "y".repeat(40) + "..."
    }

    @Test
    fun theModelBucketHoldsTheModelLevelFindingsOfTwoFamiliesInRuleOrder() {
        val model =
            ui(name = "T", lang = "e") {
                screen(title = "One", id = "one") { field(label = "Email", kind = FieldKind.Email, id = "e1") }
                screen(title = "Two", id = "two") { field(label = "Email", kind = FieldKind.Email, id = "e2") }
            }
        val modelLevel = diagnose(model = model).filter { it.screenId == null }.map { it.ruleId }
        modelLevel shouldBe listOf("UI-A11Y-010", "UI-STR-006")
    }
}
