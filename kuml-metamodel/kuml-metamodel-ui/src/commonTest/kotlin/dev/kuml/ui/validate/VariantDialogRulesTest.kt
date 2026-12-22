package dev.kuml.ui.validate

import dev.kuml.ui.FocusReturn
import dev.kuml.ui.Patch
import dev.kuml.ui.ScreenVariant
import dev.kuml.ui.UiDialog
import dev.kuml.ui.UiModel
import dev.kuml.ui.applyVariant
import io.kotest.matchers.collections.shouldContainExactly
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import kotlin.test.Test

class VariantDialogRulesTest {
    private fun twoDialogs(
        baseOpen: Boolean = false,
        vararg variants: ScreenVariant,
    ): UiModel =
        validModel().mapScreen { screen ->
            val first = screen.dialogs.single().copy(returnFocusTo = FocusReturn.ScreenStart, open = baseOpen)
            screen.copy(dialogs = listOf(first, sibling(first = first, id = "dlg2")), variants = variants.toList())
        }

    private fun sibling(
        first: UiDialog,
        id: String,
    ) = first.copy(id = id, children = listOf(handText(id = "info-$id")), footer = listOf(handAction(id = "close-$id")))

    private fun open(vararg ids: String) = ids.map { Patch(targetId = it, state = null, open = true, selectedTabId = null) }

    private fun variant(
        name: String,
        patches: List<Patch>,
    ) = ScreenVariant(name = name, screenState = null, patches = patches)

    @Test
    fun aVariantThatOpensTwoDialogsIsAnErrorNamingTheVariant() {
        val model = twoDialogs(variants = arrayOf(variant(name = "both", patches = open("dlg", "dlg2"))))
        val finding = diagnose(model = model).single()
        finding.ruleId shouldBe "UI-DLG-007"
        finding.variant shouldBe "both"
        finding.elementId shouldBe "dlg2"
        finding.message shouldContain "\"dlg\""
        finding.location shouldBe "screens[home]/elements[dlg2]@variant:both"
    }

    @Test
    fun aVariantThatOpensOneDialogIsFine() {
        twoDialogs(variants = arrayOf(variant(name = "one", patches = open("dlg2")))).shouldNotFire("UI-DLG-007")
        twoDialogs(variants = arrayOf(variant(name = "none", patches = emptyList()))).shouldNotFire("UI-DLG-007")
    }

    @Test
    fun aVariantCanCloseTheOpenDialogAndOpenAnother() {
        val close = Patch(targetId = "dlg", state = null, open = false, selectedTabId = null)
        val model = twoDialogs(baseOpen = false, variants = arrayOf(variant(name = "swap", patches = open("dlg2") + close)))
        model.shouldNotFire("UI-DLG-007")
    }

    @Test
    fun theBaseModelWithTwoOpenDialogsIsAnErrorWithoutAVariant() {
        val model = twoDialogs(baseOpen = true)
        val finding = diagnose(model = model).single()
        finding.ruleId shouldBe "UI-DLG-007"
        finding.variant shouldBe null
        val closing = Patch(targetId = "dlg", state = null, open = false, selectedTabId = null)
        twoDialogs(baseOpen = true, variants = arrayOf(variant(name = "fix", patches = listOf(closing)))).let {
            diagnose(model = it).map { d -> d.variant } shouldBe listOf(null)
        }
    }

    @Test
    fun aDialogOpenedByAVariantMayReturnToAnElement() {
        val model =
            twoDialogs(variants = arrayOf(variant(name = "one", patches = open("dlg")))).mapDialog {
                it.copy(returnFocusTo = FocusReturn.Element(id = "help"))
            }
        model.shouldNotFire("UI-DLG-012")
    }

    @Test
    fun anUnknownPatchTargetGivesIdThreeAndNoDialogFinding() {
        val model = twoDialogs(variants = arrayOf(variant(name = "bad", patches = open("dlg", "dlg2") + open("ghost"))))
        model.shouldFireExactly("UI-ID-003")
    }

    @Test
    fun duplicateVariantNamesAndScreenIdsDoNotCrash() {
        val v1 = variant(name = "same", patches = open("dlg", "dlg2"))
        val v2 = variant(name = "same", patches = open("dlg"))
        val model = twoDialogs(variants = arrayOf(v1, v2))
        val doubled = model.copy(screens = model.screens + model.screens)
        ruleIds(model = doubled).count { it == "UI-DLG-007" } shouldBe 2
        ruleIds(model = model).count { it == "UI-DLG-007" } shouldBe 1
    }

    @Test
    fun theProjectionAgreesWithApplyVariant() {
        val variants =
            listOf(
                variant(name = "none", patches = emptyList()),
                variant(name = "one", patches = open("dlg")),
                variant(name = "both", patches = open("dlg", "dlg2")),
                variant(name = "swap", patches = open("dlg2") + Patch(targetId = "dlg", state = null, open = false, selectedTabId = null)),
            )
        for (baseOpen in listOf(false, true)) {
            val model = twoDialogs(baseOpen = baseOpen, variants = variants.toTypedArray())
            val findings = diagnose(model = model)
            for (v in variants) {
                val applied = model.applyVariant(screenId = "home", variantName = v.name).screens.single()
                val openCount = applied.dialogs.count { it.open }
                val reported = findings.any { it.ruleId == "UI-DLG-007" && it.variant == v.name }
                reported shouldBe (openCount >= 2)
            }
        }
    }

    @Test
    fun theOpenDialogsAreListedAtMostFive() {
        val model =
            validModel().mapScreen { screen ->
                val base = screen.dialogs.single().copy(returnFocusTo = FocusReturn.ScreenStart, open = true)
                screen.copy(dialogs = (1..8).map { sibling(first = base, id = "d$it") })
            }
        val finding = diagnose(model = model).single()
        finding.message shouldContain "8 dialogs"
        finding.message shouldContain "..."
        finding.elementId shouldBe "d2"
        listOf(finding.variant) shouldContainExactly listOf(null)
    }
}
