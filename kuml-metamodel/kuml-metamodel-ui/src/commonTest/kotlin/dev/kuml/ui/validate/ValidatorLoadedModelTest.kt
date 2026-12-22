package dev.kuml.ui.validate

import dev.kuml.ui.A11yRole
import dev.kuml.ui.UiColumn
import dev.kuml.ui.UiJson
import dev.kuml.ui.UiModel
import dev.kuml.ui.UiNode
import dev.kuml.ui.dsl.nodeOf
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldNotContain
import kotlin.test.Test
import kotlin.time.Duration.Companion.seconds
import kotlin.time.measureTime

class ValidatorLoadedModelTest {
    private fun broken(): UiModel =
        validModel()
            .copy(lang = "e")
            .mapContent { it + handText(id = "t") + handText(id = "t") + handAction(id = "go", target = "hom") + handText(id = "A B") }
            .mapDialog { it.copy(closeOnEscape = false, a11y = it.a11y.copy(role = A11yRole.Generic), initialFocus = "closs") }

    @Test
    fun aBrokenModelGivesTheSameFindingsAfterAJsonRoundTrip() {
        val model = broken()
        val loaded = UiJson.decode(text = UiJson.encode(model = model))
        diagnose(model = loaded) shouldBe diagnose(model = model)
        (diagnose(model = loaded).size > 5) shouldBe true
    }

    @Test
    fun emptyEverythingDoesNotThrow() {
        val empty = UiModel(name = "", lang = "", screens = emptyList())
        diagnose(model = empty).map { it.ruleId } shouldBe listOf("UI-STR-006")
        val bare =
            validModel().mapScreen {
                it.copy(
                    regions = emptyList(),
                    dialogs = emptyList(),
                    variants = emptyList(),
                    id = "",
                    title = "",
                )
            }
        diagnose(model = bare).map { it.ruleId }.toSet() shouldBe setOf("UI-A11Y-018", "UI-ID-005", "UI-STR-001", "UI-STR-008")
    }

    @Test
    fun aVeryDeepNodeTreeDoesNotOverflowTheStack() {
        var node: UiNode = handText(id = "leaf")
        val template = nodeOf<UiColumn> { column { } }
        repeat(DEPTH) { node = template.copy(id = "c$it", children = listOf(node)) }
        val model = validModel().mapContent { it + node }
        val elapsed = measureTime { diagnose(model = model) }
        (elapsed < LIMIT.seconds) shouldBe true
        ruleIds(model = model) shouldBe emptyList()
    }

    @Test
    fun aHundredThousandDuplicateIdsAreReportedOncePerId() {
        val texts = (0 until DUPLICATES).map { handText(id = "d${it % (DUPLICATES / 2)}") }
        val model = validModel().mapContent { it + texts }
        var findings = emptyList<UiDiagnostic>()
        val elapsed = measureTime { findings = diagnose(model = model) }
        (elapsed < LIMIT.seconds) shouldBe true
        findings.count { it.ruleId == "UI-ID-001" } shouldBe DUPLICATES / 2
    }

    @Test
    fun tenThousandUnknownReferencesAreBoundedInWork() {
        val actions = (0 until UNKNOWN).map { handAction(id = "a$it", target = "missing-target-$it") }
        val model = validModel().mapContent { it + actions }
        var findings = emptyList<UiDiagnostic>()
        val elapsed = measureTime { findings = diagnose(model = model) }
        (elapsed < LIMIT.seconds) shouldBe true
        findings.count { it.ruleId == "UI-ID-003" } shouldBe UNKNOWN
        (findings.count { it.message.contains("did you mean") } <= SUGGESTION_CEILING) shouldBe true
    }

    @Test
    fun hintBudgetIsSharedAcrossTheWholeValidateCall() {
        val pool = (0 until 1000).map { handText(id = "p".repeat(120) + it) }
        val actions = (0 until 500).map { handAction(id = "a$it", target = "p".repeat(128) + "q$it") }
        val model = validModel().mapContent { it + pool + actions }
        var findings = emptyList<UiDiagnostic>()
        val elapsed = measureTime { findings = diagnose(model = model) }
        (elapsed < LIMIT.seconds) shouldBe true
        (findings.count { it.message.contains("did you mean") } <= 50) shouldBe true
    }

    @Test
    fun hostileIdsNeverReachAMessageUncut() {
        val hostile = "x\u0000\u001b[31m\n" + "y".repeat(10_000)
        val model = validModel().mapContent { it + handText(id = hostile) + handText(id = hostile) }
        for (finding in diagnose(model = model)) {
            finding.message shouldNotContain "\u0000"
            finding.message shouldNotContain "\u001b"
            finding.message shouldNotContain "\n"
            (finding.message.length < 400) shouldBe true
            finding.location shouldNotContain "\u001b"
            (finding.location.length < 200) shouldBe true
        }
    }

    private companion object {
        const val DEPTH = 50_000
        const val DUPLICATES = 100_000
        const val UNKNOWN = 10_000
        const val LIMIT = 30
        const val SUGGESTION_CEILING = 100
    }
}
