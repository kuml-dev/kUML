package dev.kuml.ui.validate

import dev.kuml.ui.FieldKind
import dev.kuml.ui.SectionLayout
import dev.kuml.ui.UiColumn
import dev.kuml.ui.UiJson
import dev.kuml.ui.UiNode
import dev.kuml.ui.UiState
import dev.kuml.ui.dsl.nodeOf
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldNotContain
import kotlin.test.Test
import kotlin.time.Duration.Companion.seconds
import kotlin.time.measureTime

/** Hostile and loaded models for the rules of wave 1d-0b: bounded work, no throw, bounded messages. */
class ValidatorVocStaHostileTest {
    private fun timed(model: dev.kuml.ui.UiModel): List<UiDiagnostic> {
        var findings = emptyList<UiDiagnostic>()
        val elapsed = measureTime { findings = diagnose(model = model) }
        (elapsed < LIMIT.seconds) shouldBe true
        return findings
    }

    @Test
    fun aHundredThousandOptionsAreCheckedInLinearTime() {
        val options = (0 until COUNT).map { "o${it % (COUNT / 2)}" }
        val kind = FieldKind.Choice(options = options, selected = (0 until COUNT).map { "none$it" })
        val findings = timed(content(hField(id = "f", kind = kind))).filter { it.ruleId == "UI-VOC-010" }
        findings.size shouldBe 2
    }

    @Test
    fun aHundredThousandSampleRowsAreChecked() {
        val rows = (0 until COUNT).map { hSampleRow(id = "r$it", cells = listOf("a", "b")) }
        val findings = timed(content(hCollection(id = "c", rows = rows)))
        findings.count { it.ruleId == "UI-VOC-003" } shouldBe COUNT
    }

    @Test
    fun tenThousandVariantsAreCheckedByTheirPatchesOnly() {
        val variants =
            (0 until VARIANTS).map {
                variant(name = "v$it", patch(target = "f", state = UiState.Disabled), patch(target = "f", open = true))
            }
        val model = content(hField(id = "f")).withVariants(*variants.toTypedArray())
        val findings = timed(model)
        findings.count { it.ruleId == "UI-STA-002" } shouldBe VARIANTS
        findings.count { it.ruleId == "UI-STA-007" } shouldBe 0
    }

    @Test
    fun tenThousandVariantsWithTheSameNameAreReportedOncePerRepeat() {
        val variants = (0 until VARIANTS).map { variant(name = "same") }
        val findings = timed(content(hField(id = "f")).withVariants(*variants.toTypedArray()))
        findings.count { it.ruleId == "UI-STA-002" } shouldBe VARIANTS - 1
    }

    @Test
    fun aHundredThousandPatchesOnTheSameTabsAreChecked() {
        val tabs = hTabs(id = "tb", hTab(id = "ta", selected = true), hTab(id = "tc"))
        val patches = (0 until COUNT).map { patch(target = "tb", tab = "ghost-tab$it") }
        val model = content(tabs).withVariants(variant(name = "v", *patches.toTypedArray()))
        timed(model).count { it.ruleId == "UI-STA-002" } shouldBe COUNT - 1
    }

    @Test
    fun aDeepTreeWithFormsAndPrimaryActionsDoesNotOverflowTheStack() {
        var node: UiNode = primary("leaf")
        val column = nodeOf<UiColumn> { column { } }
        repeat(DEPTH) { node = if (it % 2 == 0) hForm(id = "f$it", node) else column.copy(id = "c$it", children = listOf(node)) }
        val findings = timed(content(node, primary("top")))
        findings.count { it.ruleId == "UI-VOC-013" } shouldBe 0
        findings.count { it.ruleId == "UI-VOC-012" } shouldBe 0
    }

    @Test
    fun aDeepTreeOfFormsWithoutActionsReportsEveryForm() {
        var node: UiNode = handText(id = "leaf")
        repeat(DEPTH) { node = hForm(id = "f$it", node) }
        timed(content(node)).count { it.ruleId == "UI-VOC-012" } shouldBe DEPTH
    }

    @Test
    fun extremeNumbersAndHostileTextNeverBreakTheMessages() {
        val hostile = "x\u0000\u001b[31m\n" + "y".repeat(10_000)
        val model =
            content(
                hSection(id = "s", layout = SectionLayout.Grid(columns = Int.MIN_VALUE)),
                hIcon(id = "i", name = hostile),
                hField(id = "f", kind = FieldKind.Choice(options = listOf(hostile, hostile))),
            )
        for (finding in timed(model)) {
            finding.message shouldNotContain "\u0000"
            finding.message shouldNotContain "\u001b"
            finding.message shouldNotContain "\n"
            (finding.message.length < 400) shouldBe true
        }
    }

    @Test
    fun aBrokenModelGivesTheSameVocAndStaFindingsAfterAJsonRoundTrip() {
        val model =
            content(
                hCollection(id = "c", cols = emptyList(), rows = listOf(hSampleRow(id = "r", cells = listOf("x"))), state = UiState.Empty),
                hTabs(id = "tb", hTab(id = "a"), hTab(id = "b", selected = true), hTab(id = "c", selected = true)),
                hField(id = "f", kind = FieldKind.Toggle(), value = "x", state = UiState.Error(message = "")),
                hForm(id = "fo", hField(id = "g")),
                primary("p1"),
                primary("p2"),
                hIcon(id = "i", name = "BAD"),
            ).withVariants(
                variant(name = "error"),
                variant(name = "v", patch(target = "c-c", open = true), patch(target = "f", tab = "a"), patch(target = "f")),
            )
        val loaded = UiJson.decode(text = UiJson.encode(model = model))
        val expected = diagnose(model = model)
        diagnose(model = loaded) shouldBe expected
        val families = expected.map { it.ruleId.substringBeforeLast('-') }.toSet()
        (families.containsAll(setOf("UI-VOC", "UI-STA"))) shouldBe true
        val ids = expected.map { it.ruleId }.toSet()
        (ids.containsAll(setOf("UI-VOC-001", "UI-VOC-004", "UI-VOC-010", "UI-VOC-013", "UI-STA-002", "UI-STA-003", "UI-STA-004"))) shouldBe
            true
    }

    private companion object {
        const val COUNT = 100_000
        const val VARIANTS = 10_000
        const val DEPTH = 50_000
        const val LIMIT = 30
    }
}
