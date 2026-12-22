package dev.kuml.ui.validate

import dev.kuml.ui.CollectionCol
import dev.kuml.ui.CollectionRow
import dev.kuml.ui.CollectionSlots
import dev.kuml.ui.DetailEntry
import dev.kuml.ui.FocusReturn
import dev.kuml.ui.HAlign
import dev.kuml.ui.Patch
import dev.kuml.ui.ScreenVariant
import dev.kuml.ui.UiCollection
import dev.kuml.ui.UiDetail
import dev.kuml.ui.UiSize
import dev.kuml.ui.UiState
import dev.kuml.ui.UiTab
import dev.kuml.ui.UiTabs
import dev.kuml.ui.dsl.nodeOf
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.string.shouldNotContain
import kotlin.test.Test

class IdentityRulesTest {
    private fun withContent(vararg nodes: dev.kuml.ui.UiNode) = validModel().mapContent { it + nodes.toList() }

    private fun withVariant(vararg patches: Patch) =
        validModel().mapScreen { it.copy(variants = listOf(ScreenVariant(name = "v", screenState = null, patches = patches.toList()))) }

    private fun patch(
        target: String,
        tab: String? = null,
    ) = Patch(targetId = target, state = UiState.Disabled, open = null, selectedTabId = tab)

    // UI-ID-001

    @Test
    fun twoElementsWithTheSameIdAreAnError() {
        val model = withContent(handText(id = "t"), handText(id = "t"))
        model.shouldFireExactly("UI-ID-001")
        diagnose(model = model).single().message shouldContain "2 times"
    }

    @Test
    fun theIdIsUsedAcrossAllElementKinds() {
        val tabs =
            nodeOf<UiTabs> { tabs { } }.copy(
                id = "ts",
                tabs =
                    listOf(
                        UiTab(id = "dup", label = "T", selected = true, icon = null, state = UiState.Default, children = emptyList()),
                    ),
            )
        withContent(tabs, handText(id = "dup")).shouldFireExactlyIn(prefix = "UI-ID", "UI-ID-001")
    }

    @Test
    fun anElementIdEqualToTheScreenIdIsAnError() {
        val model = withContent(handText(id = "home"))
        model.shouldFireExactly("UI-ID-001")
        diagnose(model = model).single().message shouldContain "screen id"
    }

    @Test
    fun theSameIdInTwoScreensIsFine() {
        val model = validModel().let { it.copy(screens = it.screens + it.firstScreen().copy(id = "other", title = "Other")) }
        model.shouldNotFire("UI-ID-001")
    }

    // UI-ID-002

    @Test
    fun aNumberedDerivedIdNextToItsBaseIsAWarning() {
        val model = withContent(handText(id = "p.label"), handText(id = "p.label-2"))
        model.shouldFireExactly("UI-ID-002")
        diagnose(model = model).single().elementId shouldBe "p.label-2"
    }

    @Test
    fun numberedIdsWithoutABaseOrWithAnotherSuffixAreFine() {
        withContent(handText(id = "p.label-2")).shouldNotFire("UI-ID-002")
        withContent(handText(id = "p.label"), handText(id = "p.label-1")).shouldNotFire("UI-ID-002")
        withContent(handText(id = "p.label"), handText(id = "p.label-02")).shouldNotFire("UI-ID-002")
        withContent(handText(id = "p.label"), handText(id = "p.label-x")).shouldNotFire("UI-ID-002")
        withContent(handText(id = "label"), handText(id = "label-2")).shouldNotFire("UI-ID-002")
        withContent(handText(id = "p.a"), handText(id = "q.a-2")).shouldNotFire("UI-ID-002")
    }

    // UI-ID-003

    @Test
    fun anActionTargetThatIsNoScreenIsAnErrorWithASuggestion() {
        val model = withContent(handAction(id = "go", target = "hom"))
        model.shouldFireExactly("UI-ID-003")
        diagnose(model = model).single().message shouldContain "did you mean `home`?"
    }

    @Test
    fun aTargetThatIsAnElementIsLeftToTheVocabularyRule() {
        withContent(handAction(id = "go", target = "help")).shouldNotFire("UI-ID-003")
        withContent(handAction(id = "go", target = "home")).shouldNotFire("UI-ID-003")
    }

    @Test
    fun anEmptyTargetIsUnknown() {
        withContent(handAction(id = "go", target = "")).shouldFire("UI-ID-003")
    }

    @Test
    fun aRowTargetThatIsNoScreenIsAnError() {
        val collection =
            nodeOf<UiCollection> { collection { } }.copy(
                id = "list",
                rowTarget = "nowhere",
                slots = CollectionSlots(empty = null, loading = null, error = null),
            )
        withContent(collection).shouldFireExactlyIn(prefix = "UI-ID", "UI-ID-003")
        withContent(collection.copy(rowTarget = "home")).shouldNotFire("UI-ID-003")
    }

    @Test
    fun anUnknownReturnFocusTargetIsReportedTwice() {
        val model = validModel().mapDialog { it.copy(returnFocusTo = FocusReturn.Element(id = "nope")) }
        model.shouldFireExactly("UI-DLG-002", "UI-ID-003")
    }

    @Test
    fun anUnknownInitialFocusIsReportedTwice() {
        val model = validModel().mapDialog { it.copy(initialFocus = "closs") }
        model.shouldFireExactly("UI-DLG-003", "UI-ID-003")
        diagnose(model = model).last().message shouldContain "did you mean `close`?"
    }

    @Test
    fun anUnknownPatchTargetAndSelectedTabAreErrors() {
        val model = withVariant(patch(target = "ghost"), patch(target = "help", tab = "ghost-tab"))
        // the selected tab on a non-tabs element is also a UI-STA-008; only the UI-ID family is pinned here
        val findings = diagnose(model = model).filter { it.ruleId.startsWith("UI-ID") }
        findings.map { it.ruleId } shouldBe listOf("UI-ID-003", "UI-ID-003")
        findings.map { it.variant } shouldBe listOf("v", "v")
        withVariant(patch(target = "help")).shouldNotFire("UI-ID-003")
    }

    @Test
    fun theSuggestionIsCutAndStripsControlCharacters() {
        val raw = "bad\nline" + "x".repeat(200)
        val finding = diagnose(model = withContent(handAction(id = "go", target = raw))).single()
        finding.message shouldNotContain "\n"
        (finding.message.length < 300) shouldBe true
    }

    // UI-ID-004

    @Test
    fun aReferenceToADerivedIdIsAWarning() {
        val derived = handAction(id = "grp.btn")
        val model = withContent(derived).mapDialog { it.copy(returnFocusTo = FocusReturn.Element(id = "grp.btn")) }
        model.shouldFireExactly("UI-ID-004")
        withContent(derived).mapDialog { it.copy(initialFocus = null) }.shouldNotFire("UI-ID-004")
    }

    @Test
    fun patchReferencesToDerivedIdsAreWarnedPerVariant() {
        val model =
            withContent(handAction(id = "grp.btn")).mapScreen {
                it.copy(variants = listOf(ScreenVariant(name = "v", screenState = null, patches = listOf(patch(target = "grp.btn")))))
            }
        val finding = diagnose(model = model).single()
        finding.ruleId shouldBe "UI-ID-004"
        finding.variant shouldBe "v"
    }

    @Test
    fun anUnknownReferenceIsNotAlsoADerivedOne() {
        val model = validModel().mapDialog { it.copy(returnFocusTo = FocusReturn.Element(id = "no.pe")) }
        ruleIds(model = model).count { it == "UI-ID-004" } shouldBe 0
    }

    // UI-ID-005

    @Test
    fun invalidIds() {
        for (id in listOf("A", "a b", "a/b", "", "a..b", ".a", "a.", "ä", "a:b", "-a", "_a")) {
            withContent(handText(id = id)).shouldFire("UI-ID-005")
        }
    }

    @Test
    fun validIds() {
        for (id in listOf("a", "a_b-1", "0", "a.b.c", "a-2.b_3", "p.label-2")) {
            withContent(handText(id = id)).shouldNotFire("UI-ID-005")
        }
    }

    @Test
    fun theCharacterRuleCoversEveryElementKind() {
        val tabs =
            nodeOf<UiTabs> { tabs { } }.copy(
                id = "ts",
                tabs =
                    listOf(
                        UiTab(id = "Bad Tab", label = "T", selected = true, icon = null, state = UiState.Default, children = emptyList()),
                    ),
            )
        val collection =
            nodeOf<UiCollection> { collection { } }.copy(
                id = "list",
                cols = listOf(CollectionCol(id = "Bad Col", header = "H", width = UiSize.Hug, align = HAlign.Start)),
                rows = listOf(CollectionRow(id = "Bad Row", cells = listOf("x"), state = UiState.Default)),
            )
        val detail =
            nodeOf<UiDetail> { detail { } }.copy(
                id = "det",
                entries = listOf(DetailEntry(id = "Bad Entry", label = "L", value = "V")),
            )
        val bad = diagnose(model = withContent(tabs, collection, detail)).filter { it.ruleId == "UI-ID-005" }.map { it.elementId }
        bad shouldBe listOf("Bad Col", "Bad Entry", "Bad Row", "Bad Tab")
        diagnose(
            model =
                validModel().mapRegions { r ->
                    r.map { it.copy(id = "Bad Region") }
                },
        ).filter { it.ruleId == "UI-ID-005" }.size shouldBe
            1
        diagnose(model = validModel().mapDialog { it.copy(id = "Bad Dialog") }).filter { it.ruleId == "UI-ID-005" }.size shouldBe 1
        diagnose(model = validModel().mapScreen { it.copy(id = "Bad Screen") }).filter { it.ruleId == "UI-ID-005" }.size shouldBe 1
    }
}
