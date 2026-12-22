package dev.kuml.ui.validate

import dev.kuml.ui.A11yRole
import dev.kuml.ui.ActionIntent
import dev.kuml.ui.DialogActions
import dev.kuml.ui.FocusReturn
import dev.kuml.ui.UiDialog
import dev.kuml.ui.UiModel
import dev.kuml.ui.UiState
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import kotlin.test.Test

class DialogRulesTest {
    private fun UiDialog.alert(): UiDialog = copy(a11y = a11y.copy(role = A11yRole.AlertDialog))

    private fun dialogModel(transform: (UiDialog) -> UiDialog): UiModel = validModel().mapDialog(transform = transform)

    private fun plain() = validModel().mapContent { it + handText(id = "plain") }

    // UI-DLG-001

    @Test
    fun noAccessibleNameIsAnError() {
        dialogModel { it.copy(title = "", a11y = it.a11y.copy(label = null)) }.shouldFireExactly("UI-DLG-001")
        dialogModel { it.copy(title = "  ", a11y = it.a11y.copy(label = " ")) }.shouldFireExactly("UI-DLG-001")
        dialogModel { it.copy(title = "", a11y = it.a11y.copy(label = "Help")) }.shouldNotFire("UI-DLG-001")
        dialogModel { it.copy(title = "Help", a11y = it.a11y.copy(label = null)) }.shouldNotFire("UI-DLG-001")
    }

    // UI-DLG-002

    @Test
    fun returnFocusCausesAreReportedOnceEach() {
        dialogModel { it.copy(returnFocusTo = FocusReturn.Element(id = "info")) }.shouldFireExactly("UI-DLG-002")
        dialogModel { it.copy(returnFocusTo = FocusReturn.Element(id = "close")) }.shouldFireExactly("UI-DLG-002")
        dialogModel { it.copy(returnFocusTo = FocusReturn.Element(id = "dlg")) }.shouldFireExactly("UI-DLG-002")
        plain().mapDialog { it.copy(returnFocusTo = FocusReturn.Element(id = "plain")) }.shouldFireExactly("UI-DLG-002")
        dialogModel { it.copy(returnFocusTo = FocusReturn.Element(id = "nope")) }.shouldFireExactly("UI-DLG-002", "UI-ID-003")
    }

    @Test
    fun aFocusableTargetOutsideTheDialogAndScreenStartAreFine() {
        validModel().shouldNotFire("UI-DLG-002")
        dialogModel { it.copy(returnFocusTo = FocusReturn.ScreenStart) }.shouldNotFire("UI-DLG-002")
    }

    // UI-DLG-003

    @Test
    fun initialFocusCausesAreReportedOnceEach() {
        dialogModel { it.copy(initialFocus = "help") }.shouldFireExactly("UI-DLG-003")
        dialogModel { it.copy(initialFocus = "info") }.shouldFireExactly("UI-DLG-003")
        dialogModel { it.copy(initialFocus = "nope") }.shouldFireExactly("UI-DLG-003", "UI-ID-003")
        dialogModel { it.copy(initialFocus = "close", footer = listOf(handAction(id = "close", state = UiState.Disabled))) }
            .shouldFireExactly("UI-DLG-003")
    }

    @Test
    fun aFocusableEnabledElementInsideIsAValidInitialFocus() {
        dialogModel { it.copy(initialFocus = "close") }.shouldNotFire("UI-DLG-003")
        dialogModel { it.copy(initialFocus = null) }.shouldNotFire("UI-DLG-003")
    }

    // UI-DLG-004

    @Test
    fun noFocusableElementIsAnError() {
        dialogModel { it.copy(footer = emptyList()) }.shouldFireExactly("UI-DLG-004")
        dialogModel { it.copy(footer = listOf(handAction(id = "close", focusable = false))) }.shouldFireExactly("UI-DLG-004")
        val hidden = handAction(id = "close").let { it.copy(a11y = it.a11y.copy(hidden = true)) }
        dialogModel { it.copy(footer = listOf(hidden)) }.shouldFireExactlyIn(prefix = "UI-DLG", "UI-DLG-004")
        validModel().shouldNotFire("UI-DLG-004")
    }

    // UI-DLG-005 / 008

    @Test
    fun escapeAndRole() {
        dialogModel { it.copy(closeOnEscape = false) }.shouldFireExactly("UI-DLG-005")
        dialogModel { it.copy(closeOnEscape = true) }.shouldNotFire("UI-DLG-005")
        dialogModel { it.copy(a11y = it.a11y.copy(role = A11yRole.Generic)) }.shouldFireExactly("UI-DLG-008")
        dialogModel { it.alert() }.shouldNotFire("UI-DLG-008")
    }

    // UI-DLG-006 / 009

    @Test
    fun aDestructiveFirstFocusIsAWarningAndTheRoleAHint() {
        dialogModel { it.copy(footer = listOf(handAction(id = "del", intent = ActionIntent.Destructive))) }
            .shouldFireExactly("UI-DLG-006", "UI-DLG-009")
        dialogModel { it.copy(footer = listOf(handAction(id = "keep"), handAction(id = "del", intent = ActionIntent.Destructive))) }
            .shouldFireExactly("UI-DLG-009")
        dialogModel {
            it.copy(
                initialFocus = "del",
                footer = listOf(handAction(id = "keep"), handAction(id = "del", intent = ActionIntent.Destructive)),
            )
        }.shouldFireExactly("UI-DLG-006", "UI-DLG-009")
    }

    @Test
    fun anAlertDialogWithACancelAndADestructiveActionIsClean() {
        dialogModel { it.alert().copy(footer = listOf(handAction(id = "keep"), handAction(id = "del", intent = ActionIntent.Destructive))) }
            .shouldFireExactly()
    }

    @Test
    fun anUnknownInitialFocusGivesNoDestructiveWarning() {
        dialogModel { it.copy(initialFocus = "nope", footer = listOf(handAction(id = "del", intent = ActionIntent.Destructive))) }
            .shouldNotFire("UI-DLG-006")
    }

    // UI-DLG-010 / 011

    private fun footerModel(
        vararg actions: dev.kuml.ui.UiAction,
        placement: DialogActions = DialogActions.End,
    ) = dialogModel { it.alert().copy(footer = actions.toList(), actions = placement) }

    @Test
    fun twoActionsNeedACancelWay() {
        footerModel(handAction(id = "ok", intent = ActionIntent.Primary), handAction(id = "no")).shouldNotFire("UI-DLG-010")
        footerModel(handAction(id = "no"), handAction(id = "ok", intent = ActionIntent.Primary)).shouldFireExactly()
        footerModel(handAction(id = "ok", intent = ActionIntent.Primary), handAction(id = "go", target = "home"))
            .shouldFireExactlyIn(prefix = "UI-DLG", "UI-DLG-010", "UI-DLG-011")
        footerModel(handAction(id = "ok", intent = ActionIntent.Primary), handAction(id = "del", intent = ActionIntent.Destructive))
            .shouldFireExactly("UI-DLG-010", "UI-DLG-011")
    }

    @Test
    fun aSingleActionNeverTriggersTheCancelRule() {
        footerModel(handAction(id = "ok", intent = ActionIntent.Primary)).shouldFireExactly()
        footerModel(handAction(id = "ok", intent = ActionIntent.Destructive, target = "home")).shouldNotFire("UI-DLG-010")
    }

    @Test
    fun primaryShouldComeLastWhenActionsAreAtTheEnd() {
        footerModel(handAction(id = "ok", intent = ActionIntent.Primary), handAction(id = "no")).shouldFireExactly("UI-DLG-011")
        footerModel(handAction(id = "ok", intent = ActionIntent.Primary), handAction(id = "no"), placement = DialogActions.Stretch)
            .shouldFireExactly()
        footerModel(handAction(id = "no"), handAction(id = "ok", intent = ActionIntent.Primary)).shouldNotFire("UI-DLG-011")
    }

    @Test
    fun theLastActionCountsEvenWhenTextFollowsInTheFooter() {
        dialogModel {
            it.alert().copy(
                footer = listOf(handAction(id = "no"), handAction(id = "ok", intent = ActionIntent.Primary), handText(id = "note")),
            )
        }.shouldNotFire("UI-DLG-011")
    }

    // UI-DLG-012

    @Test
    fun anOpenDialogInTheBaseModelMustReturnToTheScreenStart() {
        dialogModel { it.copy(open = true) }.shouldFireExactly("UI-DLG-012")
        dialogModel { it.copy(open = true, returnFocusTo = FocusReturn.ScreenStart) }.shouldFireExactly()
        dialogModel { it.copy(open = false) }.shouldNotFire("UI-DLG-012")
    }

    // UI-DLG-013

    @Test
    fun anAlertDialogNeedsADescriptionOrText() {
        dialogModel { it.alert().copy(a11y = it.a11y.copy(role = A11yRole.AlertDialog, description = null), children = emptyList()) }
            .shouldFireExactly("UI-DLG-013")
        dialogModel { it.alert().copy(a11y = it.a11y.copy(role = A11yRole.AlertDialog, description = " "), children = emptyList()) }
            .shouldFireExactly("UI-DLG-013")
        dialogModel { it.alert().copy(a11y = it.a11y.copy(role = A11yRole.AlertDialog, description = null)) }.shouldNotFire("UI-DLG-013")
        dialogModel { it.alert().copy(a11y = it.a11y.copy(role = A11yRole.AlertDialog, description = "Why"), children = emptyList()) }
            .shouldNotFire("UI-DLG-013")
        dialogModel { it.copy(a11y = it.a11y.copy(description = null), children = emptyList()) }.shouldNotFire("UI-DLG-013")
    }

    @Test
    fun theFindingsNameTheDialogAndTheCause() {
        val finding = diagnose(model = dialogModel { it.copy(initialFocus = "help") }).single()
        finding.elementId shouldBe "dlg"
        finding.screenId shouldBe "home"
        finding.message shouldContain "outside the dialog"
        finding.location shouldBe "screens[home]/elements[dlg]"
    }
}
