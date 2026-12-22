package dev.kuml.ui.validate

import dev.kuml.ui.A11yRole
import dev.kuml.ui.ActionEmphasis
import dev.kuml.ui.ActionIntent
import dev.kuml.ui.ElementRef
import dev.kuml.ui.RegionKind
import dev.kuml.ui.TypeStyle
import dev.kuml.ui.UiAction
import dev.kuml.ui.UiDialog
import dev.kuml.ui.UiModel
import dev.kuml.ui.UiNode
import dev.kuml.ui.UiRegion
import dev.kuml.ui.UiScreen
import dev.kuml.ui.UiSize
import dev.kuml.ui.UiState
import dev.kuml.ui.UiText
import dev.kuml.ui.dsl.ui
import dev.kuml.ui.region
import dev.kuml.ui.testA11y
import io.kotest.matchers.collections.shouldContain
import io.kotest.matchers.collections.shouldNotContain
import io.kotest.matchers.shouldBe

internal fun diagnose(model: UiModel): List<UiDiagnostic> = model.validate()

internal fun ruleIds(model: UiModel): List<String> = diagnose(model = model).map { it.ruleId }

internal fun ruleIdsOf(
    model: UiModel,
    prefix: String,
): List<String> = ruleIds(model = model).filter { it.startsWith(prefix) }

internal fun UiModel.shouldFire(ruleId: String) {
    ruleIds(model = this) shouldContain ruleId
}

internal fun UiModel.shouldNotFire(ruleId: String) {
    ruleIds(model = this) shouldNotContain ruleId
}

internal fun UiModel.shouldFireExactly(vararg ruleIds: String) {
    ruleIds(model = this) shouldBe ruleIds.toList()
}

/** Asserts the findings of one rule family only (a hand-made model may trip rules of other families on the side). */
internal fun UiModel.shouldFireExactlyIn(
    prefix: String,
    vararg ruleIds: String,
) {
    ruleIdsOf(model = this, prefix = prefix) shouldBe ruleIds.toList()
}

/** A builder model that the validator accepts without any finding: one screen, one content action, one dialog. */
internal fun validModel(): UiModel =
    ui(name = "Test", lang = "en") {
        screen(title = "Home", id = "home") {
            lateinit var help: ElementRef
            region(kind = RegionKind.Content) {
                help = action(label = "Help", id = "help")
            }
            dialog(title = "Help", returnFocusTo = help, id = "dlg") {
                text(content = "Some help.", id = "info")
                footer { action(label = "Close", id = "close") }
            }
        }
    }

internal fun UiModel.mapScreen(transform: (UiScreen) -> UiScreen): UiModel = copy(screens = screens.map(transform))

internal fun UiModel.mapDialog(transform: (UiDialog) -> UiDialog): UiModel =
    mapScreen { screen -> screen.copy(dialogs = screen.dialogs.map(transform)) }

internal fun UiModel.mapRegions(transform: (List<UiRegion>) -> List<UiRegion>): UiModel =
    mapScreen {
        it.copy(regions = transform(it.regions))
    }

internal fun UiModel.mapContent(transform: (List<UiNode>) -> List<UiNode>): UiModel =
    mapRegions { regions -> regions.map { if (it.kind == RegionKind.Content) it.copy(children = transform(it.children)) else it } }

internal fun UiModel.firstScreen(): UiScreen = screens.first()

internal fun handText(
    id: String,
    content: String = "x",
): UiText =
    UiText(
        id = id,
        width = UiSize.Hug,
        height = UiSize.Hug,
        state = UiState.Default,
        a11y = testA11y(),
        content = content,
        style = TypeStyle.Body,
    )

internal fun handAction(
    id: String,
    intent: ActionIntent = ActionIntent.Secondary,
    target: String? = null,
    focusable: Boolean = true,
    state: UiState = UiState.Default,
): UiAction =
    UiAction(
        id = id,
        width = UiSize.Hug,
        height = UiSize.Hug,
        state = state,
        a11y = testA11y(role = A11yRole.Button).copy(focusable = focusable, label = id),
        label = id,
        intent = intent,
        emphasis = ActionEmphasis.Button,
        target = target,
        icon = null,
    )

/** A hand-made region with a valid id (the shared fixture helper builds ids with capital letters). */
internal fun handRegion(
    id: String,
    kind: RegionKind,
    label: String? = null,
    children: List<UiNode> = emptyList(),
): UiRegion = region(kind = kind, children = children).copy(id = id, label = label)
