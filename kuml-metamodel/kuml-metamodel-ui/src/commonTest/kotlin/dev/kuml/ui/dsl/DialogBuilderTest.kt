package dev.kuml.ui.dsl

import dev.kuml.ui.ActionIntent
import dev.kuml.ui.DefaultsContext
import dev.kuml.ui.DialogActions
import dev.kuml.ui.FocusReturn
import dev.kuml.ui.FocusTarget
import dev.kuml.ui.Spacing
import dev.kuml.ui.UiAction
import dev.kuml.ui.UiDefaults
import dev.kuml.ui.UiDialog
import dev.kuml.ui.UiState
import dev.kuml.ui.UiText
import io.kotest.matchers.shouldBe
import kotlin.test.Test

class DialogBuilderTest {
    private val v1 = UiDefaults.forVersion(schemaVersion = 1)

    private fun dialogs(block: ScreenScope.() -> Unit): List<UiDialog> =
        ui(name = "m", lang = "en") { screen(title = "S", block = block) }.screens.single().dialogs

    @Test
    fun defaults() {
        val d = dialogs { dialog(title = "Help", returnFocusTo = FocusTarget.ScreenStart) { } }.single()
        d.title shouldBe "Help"
        d.initialFocus shouldBe v1.dialogInitialFocus
        d.actions shouldBe v1.dialogActions
        d.closeOnEscape shouldBe v1.dialogCloseOnEscape
        d.open shouldBe v1.dialogOpen
        d.spacing shouldBe v1.spacingPadding.getValue(DefaultsContext.Dialog).spacing
        d.padding shouldBe v1.spacingPadding.getValue(DefaultsContext.Dialog).padding
        d.state shouldBe UiState.Default
        d.children shouldBe emptyList()
        d.footer shouldBe emptyList()
    }

    @Test
    fun explicitValues() {
        val d =
            dialogs {
                dialog(
                    title = "T",
                    returnFocusTo = FocusTarget.ScreenStart,
                    initialFocus = elementRef("close"),
                    actions = DialogActions.Stretch,
                    closeOnEscape = false,
                    open = true,
                    spacing = Spacing.S,
                    padding = Spacing.Xl,
                    id = "dlg",
                    state = UiState.Loading,
                ) { action(label = "Close", id = "close") }
            }.single()
        d.initialFocus shouldBe "close"
        d.actions shouldBe DialogActions.Stretch
        d.closeOnEscape shouldBe false
        d.open shouldBe true
        d.spacing shouldBe Spacing.S
        d.padding shouldBe Spacing.Xl
        d.id shouldBe "dlg"
        d.state shouldBe UiState.Loading
    }

    @Test
    fun returnFocusMapping() {
        lateinit var trigger: dev.kuml.ui.ElementRef
        val ds =
            ui(name = "m", lang = "en") {
                screen(title = "S") {
                    region(kind = dev.kuml.ui.RegionKind.Content) {
                        trigger = action(label = "Help", id = "help")
                    }
                    dialog(title = "A", returnFocusTo = trigger) { }
                    dialog(title = "B", returnFocusTo = FocusTarget.ScreenStart) { }
                }
            }.screens.single().dialogs
        ds[0].returnFocusTo shouldBe FocusReturn.Element(id = "help")
        ds[1].returnFocusTo shouldBe FocusReturn.ScreenStart
    }

    @Test
    fun initialFocusMayPointAtAChildDeclaredLater() {
        val d =
            dialogs {
                dialog(title = "T", returnFocusTo = FocusTarget.ScreenStart, initialFocus = elementRef("later")) {
                    text(content = "x")
                    action(label = "Later", id = "later")
                }
            }.single()
        d.initialFocus shouldBe "later"
    }

    @Test
    fun initialFocusOnAnUnknownElementIsRejected() {
        expectRule(ruleId = "UI-ID-003") {
            dialogs { dialog(title = "T", returnFocusTo = FocusTarget.ScreenStart, initialFocus = elementRef("nowhere")) { } }
        }
    }

    @Test
    fun footerChildrenGoToFooter() {
        val d =
            dialogs {
                dialog(title = "T", returnFocusTo = FocusTarget.ScreenStart) {
                    text(content = "body")
                    footer {
                        text(content = "note")
                        action(label = "Close", intent = ActionIntent.Primary, id = "close")
                    }
                }
            }.single()
        d.children.map { (it as UiText).content } shouldBe listOf("body")
        d.footer.size shouldBe 2
        (d.footer[1] as UiAction).id shouldBe "close"
        (d.footer[1] as UiAction).intent shouldBe ActionIntent.Primary
    }

    @Test
    fun footerActionWithTarget() {
        lateinit var target: dev.kuml.ui.ScreenRef
        val model =
            ui(name = "m", lang = "en") {
                target = screen(title = "Next", id = "next") { }
                screen(title = "S") {
                    dialog(title = "T", returnFocusTo = FocusTarget.ScreenStart) {
                        footer { action(label = "Go", target = target) }
                    }
                }
            }
        (
            model.screens[1]
                .dialogs
                .single()
                .footer
                .single() as UiAction
        ).target shouldBe "next"
    }

    @Test
    fun secondFooterIsRejectedWithoutRuleId() {
        val e =
            expectRule(ruleId = null) {
                dialogs {
                    dialog(title = "T", returnFocusTo = FocusTarget.ScreenStart) {
                        footer { }
                        footer { }
                    }
                }
            }
        e.message!!.contains("footer") shouldBe true
    }

    @Test
    fun stateMatrixOnDialog() {
        for (state in listOf(UiState.Loading, UiState.Error(message = "boom"))) {
            dialogs { dialog(title = "T", returnFocusTo = FocusTarget.ScreenStart, state = state) { } }.single().state shouldBe state
        }
        expectRule(ruleId = "UI-STA-001") {
            dialogs { dialog(title = "T", returnFocusTo = FocusTarget.ScreenStart, state = UiState.Selected) { } }
        }
    }
}
