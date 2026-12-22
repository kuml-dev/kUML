package dev.kuml.ui.validate

import dev.kuml.ui.CollectionSlots
import dev.kuml.ui.UiState
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import kotlin.test.Test

class StateRulesTest {
    private val error = UiState.Error(message = "bad")

    // UI-STA-001

    @Test
    fun aStateThatTheBlockDoesNotAllowIsAnError() {
        val finding = content(handText(id = "t").copy(state = UiState.Loading)).findings(prefix = "UI-STA-001").single()
        finding.elementId shouldBe "t"
        finding.message shouldContain "Text"
        finding.message shouldContain "allowed: Default"
        content(handText(id = "t")).shouldNotFire("UI-STA-001")
        content(hField(id = "f", state = UiState.Focused)).shouldNotFire("UI-STA-001")
    }

    @Test
    fun theHintForAPlainChipAndATabIsPartOfTheMessage() {
        content(hChip(id = "c", icon = null).copy(state = UiState.Selected)).findings(prefix = "UI-STA-001").single().message shouldContain
            "only selectable chips"
        content(hChip(id = "c", icon = null).copy(selectable = true, state = UiState.Selected)).shouldNotFire("UI-STA-001")
    }

    @Test
    fun regionsDialogsTabsAndSampleRowsAreChecked() {
        validModel().mapRegions { r -> r.map { it.copy(state = UiState.Selected) } }.shouldFire("UI-STA-001")
        validModel().mapDialog { it.copy(state = UiState.Empty) }.shouldFire("UI-STA-001")
        validModel().mapDialog { it.copy(state = UiState.Loading) }.shouldNotFire("UI-STA-001")
        val tab = hTab(id = "a", selected = true).copy(state = UiState.Selected)
        content(hTabs(id = "t", tab)).findings(prefix = "UI-STA-001").single().message shouldContain "selectedTab"
        val row = hSampleRow(id = "r", cells = listOf("x"), state = UiState.Loading)
        content(hCollection(id = "c", rows = listOf(row))).findings(prefix = "UI-STA-001").single().elementId shouldBe "r"
        val slotNode = handText(id = "slot").copy(state = UiState.Loading)
        val slots = CollectionSlots(empty = listOf(slotNode), loading = null, error = null)
        content(hCollection(id = "c", slots = slots)).findings(prefix = "UI-STA-001").single().elementId shouldBe "slot"
    }

    @Test
    fun theScreenStateIsChecked() {
        validModel()
            .mapScreen { it.copy(state = UiState.Disabled) }
            .findings(prefix = "UI-STA-001")
            .single()
            .elementId shouldBe null
        validModel().mapScreen { it.copy(state = UiState.Loading) }.shouldNotFire("UI-STA-001")
    }

    // UI-STA-003

    @Test
    fun anErrorWithABlankMessageIsAnError() {
        content(hField(id = "f", state = UiState.Error(message = ""))).findings(prefix = "UI-STA-003").single().elementId shouldBe "f"
        content(hField(id = "f", state = UiState.Error(message = "  \t"))).shouldFire("UI-STA-003")
        content(hField(id = "f", state = error)).shouldNotFire("UI-STA-003")
        validModel().mapScreen { it.copy(state = UiState.Error(message = "")) }.shouldFire("UI-STA-003")
        validModel().mapScreen { it.copy(state = error) }.shouldNotFire("UI-STA-003")
    }

    // UI-STA-005

    @Test
    fun aCollectionInASituationStateNeedsItsSlot() {
        val none = CollectionSlots(empty = null, loading = null, error = null)
        content(hCollection(id = "c", slots = none, state = UiState.Empty)).findings(prefix = "UI-STA-005").single().elementId shouldBe "c"
        content(hCollection(id = "c", slots = none, state = UiState.Loading)).shouldFire("UI-STA-005")
        content(hCollection(id = "c", slots = none, state = error)).shouldFire("UI-STA-005")
        content(hCollection(id = "c", slots = none, state = UiState.Disabled)).shouldNotFire("UI-STA-005")
        content(hCollection(id = "c", slots = none)).shouldNotFire("UI-STA-005")
    }

    @Test
    fun aPresentSlotMeansNoFindingEvenWhenTheListIsEmpty() {
        val empty = CollectionSlots(empty = emptyList(), loading = null, error = null)
        content(hCollection(id = "c", slots = empty, state = UiState.Empty)).shouldNotFire("UI-STA-005")
        content(hCollection(id = "c", slots = empty, state = UiState.Loading)).shouldFire("UI-STA-005")
    }

    // UI-STA-006

    @Test
    fun focusInTheBaseModelIsAHintForEveryBlockThatAllowsIt() {
        content(hField(id = "f", state = UiState.Focused)).findings(prefix = "UI-STA-006").single().elementId shouldBe "f"
        content(handAction(id = "a", state = UiState.Focused)).shouldFire("UI-STA-006")
        content(hChip(id = "c", icon = null).copy(selectable = true, state = UiState.Focused)).shouldFire("UI-STA-006")
        content(hTabs(id = "t", hTab(id = "a", selected = true).copy(state = UiState.Focused))).shouldFire("UI-STA-006")
        content(hField(id = "f")).shouldNotFire("UI-STA-006")
    }

    @Test
    fun focusOnABlockThatForbidsItIsOnlyStaOne() {
        val model = content(handText(id = "t").copy(state = UiState.Focused))
        model.shouldFire("UI-STA-001")
        model.shouldNotFire("UI-STA-006")
    }

    @Test
    fun focusInAVariantPatchIsNeverAHint() {
        val model = content(hField(id = "f")).withVariants(variant(name = "focus", patch(target = "f", state = UiState.Focused)))
        model.shouldNotFire("UI-STA-006")
        model.shouldNotFire("UI-STA-001")
    }
}
