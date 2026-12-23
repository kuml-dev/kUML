package dev.kuml.ui.validate

import dev.kuml.ui.A11yRole
import dev.kuml.ui.FieldKind
import dev.kuml.ui.LiveRegion
import dev.kuml.ui.RegionKind
import dev.kuml.ui.ScreenVariant
import dev.kuml.ui.UiField
import dev.kuml.ui.UiJson
import dev.kuml.ui.UiNode
import dev.kuml.ui.UiNotice
import dev.kuml.ui.UiSection
import dev.kuml.ui.UiState
import dev.kuml.ui.dsl.nodeOf
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldNotContain
import kotlin.test.Test
import kotlin.time.Duration.Companion.seconds
import kotlin.time.measureTime

/** Hostile and large inputs for the UI-A11Y rules: deep trees, many variants, long labels, control characters. */
class ValidatorA11yHostileTest {
    @Test
    fun aVeryDeepTreeOfTitledSectionsDoesNotOverflowTheStack() {
        var node: UiNode = handText(id = "leaf")
        val template = nodeOf<UiSection> { section(title = "T") { } }
        repeat(DEPTH) { node = template.copy(id = "s$it", children = listOf(node)) }
        val model = validModel().mapContent { it + node }
        var result: List<UiDiagnostic> = emptyList()
        val elapsed = measureTime { result = diagnose(model = model) }
        (elapsed < LIMIT.seconds) shouldBe true
        result.count { it.ruleId == "UI-A11Y-014" } shouldBe DEPTH - 2
    }

    @Test
    fun manyVariantsOverManyNodesStayLinear() {
        val notice = nodeOf<UiNotice> { notice(message = "m") }
        val nodes = (0 until NODES).map { notice.copy(id = "n$it") }
        val field = nodeOf<UiField> { field(label = "F") }
        val fields = (0 until NODES).map { field.copy(id = "f$it") }
        val variants =
            (0 until VARIANTS).map { v ->
                ScreenVariant(
                    name = "v$v",
                    screenState = null,
                    patches = listOf(patch(target = "f${v % NODES}", state = UiState.Error(message = "bad"))),
                )
            }
        val model = validModel().mapContent { it + nodes + fields }.mapScreen { it.copy(variants = variants) }
        var result: List<UiDiagnostic> = emptyList()
        val elapsed = measureTime { result = diagnose(model = model) }
        (elapsed < LIMIT.seconds) shouldBe true
        // one failing field per variant, nothing else announces
        result.count { it.ruleId == "UI-A11Y-017" } shouldBe 0
    }

    @Test
    fun manyAssertiveAnnouncementsAreReportedOncePerVariantWithACutList() {
        val notice = nodeOf<UiNotice> { notice(message = "m", severity = dev.kuml.ui.Severity.Error) }
        val nodes = (0 until NODES).map { notice.copy(id = "n$it") }
        val variants = (0 until 50).map { ScreenVariant(name = "v$it", screenState = null, patches = emptyList()) }
        val model = validModel().mapContent { it + nodes }.mapScreen { it.copy(variants = variants) }
        val found = diagnose(model = model).filter { it.ruleId == "UI-A11Y-017" }
        found.size shouldBe 51
        (found.maxOf { it.message.length } < MAX_MESSAGE) shouldBe true
    }

    @Test
    fun aMegabyteLabelRunsThroughThePurposeHeuristic() {
        val field = nodeOf<UiField> { field(label = "L") }
        val label = "x".repeat(ONE_MB) + " Vorname"
        val model = validModel().copy(lang = "de").mapContent { it + field.copy(id = "f", label = label) }
        var result: List<UiDiagnostic> = emptyList()
        val elapsed = measureTime { result = diagnose(model = model) }
        (elapsed < LIMIT.seconds) shouldBe true
        result.count { it.ruleId == "UI-A11Y-020" } shouldBe 1
    }

    @Test
    fun aLabelOfOneBigWordRunsLinear() {
        val field = nodeOf<UiField> { field(label = "L") }
        val label = "ab ".repeat(ONE_MB / 12)
        val model = validModel().copy(lang = "en").mapContent { it + field.copy(id = "f", label = label) }
        val elapsed = measureTime { diagnose(model = model) }
        (elapsed < LIMIT.seconds) shouldBe true
    }

    @Test
    fun tenThousandIdenticalFieldsGiveOneBoundedMessage() {
        val field = nodeOf<UiField> { field(label = "Email", kind = FieldKind.Email) }
        val fields = (0 until MANY).map { field.copy(id = "f$it") }
        val model = validModel().mapContent { it + fields }
        val found = diagnose(model = model).filter { it.ruleId == "UI-A11Y-010" }
        found.size shouldBe 1
        (found.single().message.length < MAX_MESSAGE) shouldBe true
    }

    @Test
    fun controlCharactersInAnIdNeverReachAMessage() {
        val evil = "bad\u0000id\u001b[31m\n"
        val field = nodeOf<UiField> { field(label = "L") }
        val broken = field.copy(id = evil, label = "", a11y = field.a11y.copy(label = ""))
        val notice = nodeOf<UiNotice> { notice(message = "m") }
        val live = notice.copy(id = "$evil-2", a11y = notice.a11y.copy(liveRegion = LiveRegion.Assertive, hidden = true, focusable = true))
        val model = validModel().mapContent { it + broken + live }
        for (d in diagnose(model = model).filter { it.ruleId.startsWith("UI-A11Y") }) {
            d.message shouldNotContain "\u0000"
            d.message shouldNotContain "\u001b"
            d.message shouldNotContain "\n"
        }
    }

    @Test
    fun aLoadedModelWithOddNumbersAndEmptyListsDoesNotThrow() {
        val model = validModel().mapContent { it + handText(id = "t") }
        val json = UiJson.encode(model = model).replace("\"headingLevel\":null", "\"headingLevel\":9")
        val loaded = UiJson.decode(text = json)
        diagnose(model = loaded).none { it.ruleId == "UI-A11Y-014" } shouldBe true
        val bare =
            validModel().mapScreen {
                it.copy(
                    regions =
                        it.regions.map { r ->
                            r.copy(kind = RegionKind.Content, children = emptyList(), a11y = r.a11y.copy(role = A11yRole.Generic))
                        },
                    dialogs = emptyList(),
                    variants = listOf(ScreenVariant(name = "x", screenState = UiState.Error(message = ""), patches = emptyList())),
                )
            }
        diagnose(model = bare).let { it.size shouldBe diagnose(model = bare).size }
    }

    private companion object {
        const val DEPTH = 5_000
        const val NODES = 3_000
        const val VARIANTS = 300
        const val ONE_MB = 1_000_000
        const val MANY = 10_000
        const val LIMIT = 30
        const val MAX_MESSAGE = 600
    }
}
