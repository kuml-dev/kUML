package dev.kuml.ui.validate

import dev.kuml.ui.FieldKind
import dev.kuml.ui.SectionLayout
import dev.kuml.ui.UiSize
import dev.kuml.ui.UiState
import io.kotest.matchers.collections.shouldContainExactlyInAnyOrder
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.string.shouldNotContain
import kotlin.test.Test

class VocabularyRulesTest {
    private fun only(
        model: dev.kuml.ui.UiModel,
        id: String,
    ) = model.findings(prefix = id).map { it.ruleId }

    // UI-VOC-001

    @Test
    fun aCollectionWithoutColumnsIsAnError() {
        only(model = content(hCollection(id = "c", cols = emptyList())), id = "UI-VOC-001") shouldBe listOf("UI-VOC-001")
        content(hCollection(id = "c")).shouldNotFire("UI-VOC-001")
    }

    // UI-VOC-003

    @Test
    fun aSampleRowWithTheWrongCellCountIsAnErrorOnTheRow() {
        val model =
            content(
                hCollection(
                    id = "c",
                    cols = listOf(hCol(id = "a"), hCol(id = "b")),
                    rows = listOf(hSampleRow(id = "r1", cells = listOf("1"))),
                ),
            )
        val finding = model.findings(prefix = "UI-VOC-003").single()
        finding.elementId shouldBe "r1"
        finding.message shouldContain "1 cells"
        finding.message shouldContain "2 columns"
        val ok =
            content(
                hCollection(
                    id = "c",
                    cols = listOf(hCol(id = "a"), hCol(id = "b")),
                    rows = listOf(hSampleRow(id = "r1", cells = listOf("1", "2"))),
                ),
            )
        ok.shouldNotFire("UI-VOC-003")
    }

    @Test
    fun aCollectionWithoutColumnsDoesNotCascadeIntoRowFindings() {
        val model = content(hCollection(id = "c", cols = emptyList(), rows = listOf(hSampleRow(id = "r1", cells = listOf("1")))))
        model.shouldFire("UI-VOC-001")
        model.shouldNotFire("UI-VOC-003")
    }

    // UI-VOC-004

    @Test
    fun tabsNeedExactlyOneSelectedTab() {
        content(hTabs(id = "t")).shouldFire("UI-VOC-004")
        content(hTabs(id = "t", hTab(id = "a"), hTab(id = "b"))).findings(prefix = "UI-VOC-004").single().message shouldContain "0 selected"
        content(
            hTabs(id = "t", hTab(id = "a", selected = true), hTab(id = "b", selected = true)),
        ).findings(prefix = "UI-VOC-004").single().message shouldContain
            "2 selected"
        content(hTabs(id = "t", hTab(id = "a"), hTab(id = "b", selected = true))).shouldNotFire("UI-VOC-004")
    }

    // UI-VOC-005, UI-VOC-008 and the border to UI-ID-003

    @Test
    fun aTargetThatIsAnElementIsVocFiveAndNotIdThree() {
        val model = content(handAction(id = "go", target = "help"))
        model.findings(prefix = "UI-VOC-005").single().elementId shouldBe "go"
        model.shouldNotFire("UI-ID-003")
    }

    @Test
    fun anUnknownTargetIsIdThreeAndNotVocFive() {
        val model = content(handAction(id = "go", target = "nowhere"))
        model.shouldFire("UI-ID-003")
        model.shouldNotFire("UI-VOC-005")
        model.shouldNotFire("UI-VOC-008")
    }

    @Test
    fun aTargetThatIsAScreenIsFineAndTheOwnScreenIsOnlyAHint() {
        val other = validModel().firstScreen().copy(id = "other", title = "Other", dialogs = emptyList())
        val two = content(handAction(id = "go", target = "other")).let { it.copy(screens = it.screens + other) }
        two.shouldNotFire("UI-VOC-005")
        two.shouldNotFire("UI-VOC-008")
        val self = content(handAction(id = "go", target = "home"))
        self.findings(prefix = "UI-VOC-008").single().elementId shouldBe "go"
        self.shouldNotFire("UI-VOC-005")
    }

    @Test
    fun theRowTargetFollowsTheSameBorder() {
        content(hCollection(id = "c", rowTarget = "help")).shouldFire("UI-VOC-005")
        content(hCollection(id = "c", rowTarget = "nowhere")).shouldNotFire("UI-VOC-005")
        content(hCollection(id = "c", rowTarget = "home")).shouldFire("UI-VOC-008")
    }

    @Test
    fun noModelFiresIdThreeAndVocFiveForTheSameReference() {
        for (target in listOf("help", "nowhere", "home", "dlg", "close")) {
            val ids = ruleIds(model = content(handAction(id = "go", target = target)))
            (("UI-ID-003" in ids) && ("UI-VOC-005" in ids)) shouldBe false
        }
    }

    // UI-VOC-006

    @Test
    fun aGridWithoutAColumnIsAnError() {
        content(hSection(id = "s", layout = SectionLayout.Grid(columns = 0))).shouldFire("UI-VOC-006")
        content(hSection(id = "s", layout = SectionLayout.Grid(columns = Int.MIN_VALUE))).shouldFire("UI-VOC-006")
        content(hSection(id = "s", layout = SectionLayout.Grid(columns = 1))).shouldNotFire("UI-VOC-006")
        content(hSection(id = "s", layout = SectionLayout.Stack)).shouldNotFire("UI-VOC-006")
    }

    // UI-VOC-009

    @Test
    fun iconNamesAreCheckedForTheirForm() {
        for (bad in listOf("", " ", "Arrow", "a b", "-a", "a\nb", " a", "/", "a/b")) {
            content(hIcon(id = "i", name = bad)).shouldFire("UI-VOC-009")
        }
        for (good in listOf("trash", "arrow-left", "a.b_c", "9x", "/error", "/empty")) {
            content(hIcon(id = "i", name = good)).shouldNotFire("UI-VOC-009")
        }
    }

    @Test
    fun iconsOnActionsChipsAndTabsAreChecked() {
        content(handAction(id = "a").copy(icon = "BAD")).findings(prefix = "UI-VOC-009").single().elementId shouldBe "a"
        content(handAction(id = "a").copy(icon = null)).shouldNotFire("UI-VOC-009")
        content(hChip(id = "ch", icon = "BAD")).findings(prefix = "UI-VOC-009").single().elementId shouldBe "ch"
        content(hChip(id = "ch", icon = "ok")).shouldNotFire("UI-VOC-009")
        content(hTabs(id = "t", hTab(id = "a", selected = true, icon = "BAD"))).findings(prefix = "UI-VOC-009").single().elementId shouldBe
            "a"
        content(hTabs(id = "t", hTab(id = "a", selected = true, icon = "ok"))).shouldNotFire("UI-VOC-009")
    }

    // UI-VOC-010

    @Test
    fun aChoiceFieldIsCheckedForOptionsAndSelection() {
        val clean = FieldKind.Choice(options = listOf("a", "b"), selected = listOf("a"))
        content(hField(id = "f", kind = clean)).shouldNotFire("UI-VOC-010")
        content(
            hField(id = "f", kind = FieldKind.Choice(options = emptyList())),
        ).findings(prefix = "UI-VOC-010").single().message shouldContain
            "no options"
        content(
            hField(id = "f", kind = FieldKind.Choice(options = listOf("a", "a", "b"))),
        ).findings(prefix = "UI-VOC-010").single().message shouldContain
            "duplicate"
        content(hField(id = "f", kind = FieldKind.Choice(options = listOf("a"), selected = listOf("z"))))
            .findings(prefix = "UI-VOC-010")
            .single()
            .message shouldContain "selected"
        content(hField(id = "f", kind = clean, value = "a")).findings(prefix = "UI-VOC-010").single().message shouldContain "value"
    }

    @Test
    fun aToggleMustNotCarryAValue() {
        content(hField(id = "f", kind = FieldKind.Toggle(on = true))).shouldNotFire("UI-VOC-010")
        content(hField(id = "f", kind = FieldKind.Toggle(), value = "")).shouldFire("UI-VOC-010")
        content(hField(id = "f", kind = FieldKind.Text, value = "x")).shouldNotFire("UI-VOC-010")
    }

    @Test
    fun severalProblemsOfOneFieldAreSeparateFindings() {
        val kind = FieldKind.Choice(options = listOf("a", "a"), selected = listOf("z"))
        content(hField(id = "f", kind = kind, value = "x")).findings(prefix = "UI-VOC-010").size shouldBe 3
    }

    // UI-VOC-014

    @Test
    fun fixedDpIsAHintPerElementAndAxis() {
        val node = handText(id = "t").copy(width = UiSize.FixedDp(dp = 10), height = UiSize.FixedDp(dp = 20))
        content(node).findings(prefix = "UI-VOC-014").map {
            it.message.substringAfter("The ").substringBefore(" of")
        } shouldContainExactlyInAnyOrder
            listOf("width", "height")
        content(handText(id = "t").copy(width = UiSize.FixedToken(token = dev.kuml.ui.Dimension.M), height = UiSize.Fill(weight = 1)))
            .shouldNotFire("UI-VOC-014")
    }

    @Test
    fun regionsAndColumnWidthsAreIncluded() {
        validModel().mapRegions { r -> r.map { it.copy(width = UiSize.FixedDp(dp = 5)) } }.shouldFire("UI-VOC-014")
        val col = hCol(id = "col1", width = UiSize.FixedDp(dp = 80))
        content(hCollection(id = "c", cols = listOf(col))).findings(prefix = "UI-VOC-014").single().elementId shouldBe "col1"
        content(
            hCollection(id = "c", cols = listOf(hCol(id = "col1", width = UiSize.FixedToken(dev.kuml.ui.Dimension.S)))),
        ).shouldNotFire("UI-VOC-014")
    }

    @Test
    fun theMessagesNeverCarryRawControlCharacters() {
        val model = content(hIcon(id = "i", name = "bad\nname" + "x".repeat(500)))
        model.findings(prefix = "UI-VOC-009").single().message shouldNotContain "\n"
        (
            model
                .findings(prefix = "UI-VOC-009")
                .single()
                .message.length < 300
        ) shouldBe true
    }

    @Test
    fun theErrorStateMessageOfAFieldIsNotAVocRule() {
        content(hField(id = "f", state = UiState.Error(message = "bad"))).shouldNotFire("UI-VOC-010")
    }
}
