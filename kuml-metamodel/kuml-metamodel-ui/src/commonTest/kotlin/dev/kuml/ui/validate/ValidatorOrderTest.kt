package dev.kuml.ui.validate

import dev.kuml.ui.UiState
import dev.kuml.ui.dsl.print.allPrintFixtures
import dev.kuml.ui.dsl.print.loginExample
import io.kotest.matchers.shouldBe
import kotlin.test.Test

class ValidatorOrderTest {
    private fun noisy() =
        validModel()
            .copy(lang = "")
            .mapScreen { it.copy(title = "") }
            .mapContent { it + handText(id = "t") + handText(id = "t") + handAction(id = "go", target = "nowhere") }
            .mapDialog { it.copy(closeOnEscape = false, title = "") }

    @Test
    fun validatingTwiceGivesTheSameFindings() {
        diagnose(model = noisy()) shouldBe diagnose(model = noisy())
        diagnose(model = loginExample()) shouldBe diagnose(model = loginExample())
        for ((_, make) in allPrintFixtures()) {
            diagnose(model = make()) shouldBe diagnose(model = make())
        }
    }

    @Test
    fun theModelLevelComesFirstAndScreensFollowInListOrder() {
        val base = noisy()
        val second = base.firstScreen().copy(id = "zzz", title = "Z")
        val first = base.firstScreen().copy(id = "aaa", title = "A")
        val model = base.copy(screens = listOf(second, first))
        diagnose(model = model).map { it.screenId }.distinct() shouldBe listOf(null, "zzz", "aaa")
    }

    @Test
    fun withinAScreenTheBaseModelComesBeforeVariantsThenByRuleElementAndMessage() {
        val model =
            noisy().mapScreen { screen ->
                screen.copy(
                    variants =
                        listOf(
                            dev.kuml.ui.ScreenVariant(
                                name = "v",
                                screenState = null,
                                patches = listOf(dev.kuml.ui.Patch(targetId = "ghost", state = null, open = true, selectedTabId = null)),
                            ),
                        ),
                )
            }
        val screenFindings = diagnose(model = model).filter { it.screenId == "home" }
        screenFindings.indexOfFirst { it.variant != null } shouldBe screenFindings.size - 1
        val base = screenFindings.filter { it.variant == null }
        base.map { it.ruleId } shouldBe base.map { it.ruleId }.sorted()
    }

    @Test
    fun theOrderDoesNotDependOnTheInputOrderOfSiblings() {
        val a = validModel().mapContent { it + handText(id = "a") + handText(id = "a") + handText(id = "b") + handText(id = "b") }
        val b = validModel().mapContent { it + handText(id = "b") + handText(id = "b") + handText(id = "a") + handText(id = "a") }
        diagnose(model = a).map { it.elementId } shouldBe diagnose(model = b).map { it.elementId }
    }

    @Test
    fun vocAndStaFindingsAreOrderedByVariantRuleElementAndRepeatable() {
        val model =
            content(hCollection(id = "c", cols = emptyList()), hForm(id = "fo", hField(id = "f")), primary("p1"), primary("p2"))
                .withVariants(
                    variant(name = "error"),
                    variant(name = "v", patch(target = "f", open = true), patch(target = "f", state = UiState.Loading)),
                )
        val first = diagnose(model = model)
        first shouldBe diagnose(model = model)
        first.map { it.variant }.let { variants -> variants shouldBe variants.sortedBy { it != null } }
        val base = first.filter { it.variant == null }
        base.map { it.ruleId to it.elementId.orEmpty() } shouldBe
            base.map { it.ruleId to it.elementId.orEmpty() }.sortedWith(
                compareBy({ it.first }, { it.second }),
            )
        first.map { it.ruleId }.toSet().containsAll(setOf("UI-VOC-001", "UI-VOC-012", "UI-VOC-013", "UI-STA-004", "UI-STA-007")) shouldBe
            true
    }

    @Test
    fun theLocationOfAModelLevelFindingIsTheModel() {
        diagnose(model = validModel().copy(lang = "")).single().location shouldBe "model"
    }
}
