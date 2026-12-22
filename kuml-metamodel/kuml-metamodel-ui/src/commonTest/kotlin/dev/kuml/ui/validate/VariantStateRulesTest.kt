package dev.kuml.ui.validate

import dev.kuml.ui.CollectionSlots
import dev.kuml.ui.UiState
import dev.kuml.ui.applyVariant
import io.kotest.matchers.collections.shouldContainExactly
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import kotlin.test.Test

class VariantStateRulesTest {
    private val error = UiState.Error(message = "bad")
    private val tabs = hTabs(id = "tb", hTab(id = "ta", selected = true), hTab(id = "tc"))
    private val base get() = content(hField(id = "f"), tabs, hCollection(id = "col"), hRow(id = "rw"))

    private fun ids(
        model: dev.kuml.ui.UiModel,
        prefix: String,
        variant: String,
    ) = model.findings(prefix = prefix, variant = variant).map { it.ruleId }

    // UI-STA-002

    @Test
    fun aVariantNameDeclaredTwiceIsReportedOnTheSecond() {
        val model = base.withVariants(variant(name = "same"), variant(name = "same"), variant(name = "other"))
        val findings = model.findings(prefix = "UI-STA-002", variant = "same")
        findings.size shouldBe 1
        findings.single().elementId shouldBe null
        base.withVariants(variant(name = "a"), variant(name = "b")).shouldNotFire("UI-STA-002")
    }

    @Test
    fun aTargetPatchedTwiceInOneVariantIsReported() {
        val model =
            base.withVariants(
                variant(name = "v", patch(target = "f", state = UiState.Disabled), patch(target = "f", state = UiState.Default)),
            )
        model.findings(prefix = "UI-STA-002", variant = "v").single().elementId shouldBe "f"
        base
            .withVariants(
                variant(name = "v", patch(target = "f", state = UiState.Disabled)),
                variant(name = "w", patch(target = "f", state = UiState.Disabled)),
            ).shouldNotFire("UI-STA-002")
    }

    @Test
    fun anEmptyPatchIsReported() {
        base
            .withVariants(variant(name = "v", patch(target = "f")))
            .findings(prefix = "UI-STA-002", variant = "v")
            .single()
            .message shouldContain "nothing"
        base.withVariants(variant(name = "v", patch(target = "f", open = null, state = UiState.Disabled))).shouldNotFire("UI-STA-002")
    }

    @Test
    fun aColumnOrAnEntryCannotBePatched() {
        val col = base.withVariants(variant(name = "v", patch(target = "col-c", state = UiState.Disabled)))
        col.findings(prefix = "UI-STA-002", variant = "v").single().elementId shouldBe "col-c"
        col.shouldNotFire("UI-ID-003")
        col.shouldNotFire("UI-STA-001")
        val entry = dev.kuml.ui.DetailEntry(id = "en", label = "L", value = "V")
        content(hDetail("d").copy(entries = listOf(entry)))
            .withVariants(variant(name = "v", patch(target = "en", state = UiState.Disabled)))
            .findings(prefix = "UI-STA-002", variant = "v")
            .single()
            .elementId shouldBe "en"
        base.withVariants(variant(name = "v", patch(target = "rw", state = UiState.Default))).shouldNotFire("UI-STA-002")
    }

    @Test
    fun anUnknownTargetIsOnlyIdThree() {
        val model = base.withVariants(variant(name = "v", patch(target = "ghost", state = UiState.Disabled)))
        model.shouldFire("UI-ID-003")
        model.findings(prefix = "UI-STA", variant = "v") shouldBe emptyList()
    }

    // UI-STA-001 and 003 in variants

    @Test
    fun aPatchedStateIsCheckedAgainstTheBlockOfTheTarget() {
        val bad = base.withVariants(variant(name = "v", patch(target = "tb", state = UiState.Loading)))
        bad.findings(prefix = "UI-STA-001", variant = "v").single().elementId shouldBe "tb"
        base.shouldNotFire("UI-STA-001")
        base.withVariants(variant(name = "v", patch(target = "tb", state = UiState.Disabled))).shouldNotFire("UI-STA-001")
        base
            .withVariants(variant(name = "v", patch(target = "ta", state = UiState.Selected)))
            .findings(prefix = "UI-STA-001", variant = "v")
            .single()
            .message shouldContain "selectedTab"
        base
            .withVariants(variant(name = "v", patch(target = "rw", state = UiState.Selected)))
            .findings(prefix = "UI-STA-001", variant = "v")
            .single()
            .elementId shouldBe "rw"
    }

    @Test
    fun aPatchedErrorNeedsAMessageAndTheScreenStateIsChecked() {
        base
            .withVariants(
                variant(name = "v", patch(target = "f", state = UiState.Error(message = ""))),
            ).findings(prefix = "UI-STA-003", variant = "v")
            .size shouldBe
            1
        base.withVariants(variant(name = "v", patch(target = "f", state = error))).shouldNotFire("UI-STA-003")
        base
            .withVariants(variant(name = "v", screenState = UiState.Disabled))
            .findings(prefix = "UI-STA-001", variant = "v")
            .single()
            .elementId shouldBe
            null
        base.withVariants(variant(name = "v", screenState = UiState.Error(message = " "))).shouldFire("UI-STA-003")
        base.withVariants(variant(name = "v", screenState = UiState.Loading)).shouldNotFire("UI-STA-001")
    }

    // UI-STA-004

    @Test
    fun theVariantNamedErrorNeedsAnErrorScreenState() {
        base.withVariants(variant(name = "error")).findings(prefix = "UI-STA-004", variant = "error").size shouldBe 1
        base.withVariants(variant(name = "error", screenState = UiState.Loading)).shouldFire("UI-STA-004")
        base.withVariants(variant(name = "error", screenState = error)).shouldNotFire("UI-STA-004")
        base.withVariants(variant(name = "Error")).shouldNotFire("UI-STA-004")
        base.withVariants(variant(name = "other")).shouldNotFire("UI-STA-004")
    }

    // UI-STA-005 in variants

    @Test
    fun aPatchedSituationStateOnACollectionNeedsItsSlot() {
        val none = CollectionSlots(empty = null, loading = emptyList(), error = null)
        val model =
            content(hCollection(id = "col", slots = none)).withVariants(
                variant(name = "e", patch(target = "col", state = UiState.Empty)),
                variant(name = "l", patch(target = "col", state = UiState.Loading)),
            )
        model.findings(prefix = "UI-STA-005", variant = "e").single().elementId shouldBe "col"
        model.findings(prefix = "UI-STA-005", variant = "l") shouldBe emptyList()
        model.findings(prefix = "UI-STA-005", variant = null) shouldBe emptyList()
    }

    // UI-STA-007

    @Test
    fun openCanOnlyBePatchedOnADialog() {
        base
            .withVariants(variant(name = "v", patch(target = "f", open = true)))
            .findings(prefix = "UI-STA-007", variant = "v")
            .single()
            .elementId shouldBe "f"
        base.withVariants(variant(name = "v", patch(target = "dlg", open = true))).shouldNotFire("UI-STA-007")
        base.withVariants(variant(name = "v", patch(target = "col-c", open = true))).shouldNotFire("UI-STA-007")
    }

    // UI-STA-008

    @Test
    fun selectedTabNeedsATabsTargetAndATabOfIt() {
        base.withVariants(variant(name = "v", patch(target = "tb", tab = "tc"))).shouldNotFire("UI-STA-008")
        base
            .withVariants(variant(name = "v", patch(target = "f", tab = "tc")))
            .findings(prefix = "UI-STA-008", variant = "v")
            .single()
            .elementId shouldBe "f"
        val other = hTabs(id = "tb2", hTab(id = "x", selected = true))
        val model = content(tabs, other).withVariants(variant(name = "v", patch(target = "tb", tab = "x")))
        model.findings(prefix = "UI-STA-008", variant = "v").single().message shouldContain "not a tab"
        model.shouldNotFire("UI-ID-003")
    }

    @Test
    fun anUnknownTabIsOnlyIdThree() {
        val model = base.withVariants(variant(name = "v", patch(target = "tb", tab = "ghost")))
        model.shouldFire("UI-ID-003")
        model.shouldNotFire("UI-STA-008")
    }

    @Test
    fun everyRuleOfAPatchIsCheckedOnItsOwn() {
        val model = base.withVariants(variant(name = "v", patch(target = "f", state = UiState.Loading, open = true, tab = "tc")))
        model.findings(prefix = "UI-STA", variant = "v").map { it.ruleId } shouldContainExactly
            listOf("UI-STA-001", "UI-STA-007", "UI-STA-008")
    }

    // isolation

    @Test
    fun aBrokenVariantDoesNotDisturbAnother() {
        val good = variant(name = "good", patch(target = "f", state = UiState.Disabled))
        val broken =
            variant(
                name = "broken",
                patch(target = "col-c", state = UiState.Disabled),
                patch(target = "ghost", open = true),
                patch(target = "f", tab = "x"),
            )
        val model = base.withVariants(broken, good)
        ids(model = model, prefix = "UI-STA", variant = "good") shouldBe emptyList()
        (ids(model = model, prefix = "UI-STA", variant = "broken").isNotEmpty()) shouldBe true
        model.copy().findings(prefix = "UI-STA", variant = "good") shouldBe emptyList()
    }

    @Test
    fun theValidatorNeverAppliesTheVariants() {
        val model =
            base.withVariants(
                variant(name = "v", patch(target = "ghost", state = UiState.Disabled), patch(target = "col-c", open = true)),
            )
        diagnose(model = model).isNotEmpty() shouldBe true
        // applyVariant would throw on this model; the validator must not
        runCatching { model.applyVariant(screenId = "home", variantName = "v") }.isFailure shouldBe true
    }

    @Test
    fun aVariantFindingNamesItsVariantInTheLocation() {
        val model = base.withVariants(variant(name = "v", patch(target = "f", open = true)))
        model.findings(prefix = "UI-STA-007", variant = "v").single().location shouldBe "screens[home]/elements[f]@variant:v"
    }
}
