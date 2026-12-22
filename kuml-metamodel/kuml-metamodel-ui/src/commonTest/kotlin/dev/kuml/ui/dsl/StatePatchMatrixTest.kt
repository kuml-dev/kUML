package dev.kuml.ui.dsl

import dev.kuml.ui.ElementRef
import dev.kuml.ui.FocusTarget
import dev.kuml.ui.RegionKind
import dev.kuml.ui.UiBlock
import dev.kuml.ui.UiModel
import dev.kuml.ui.UiState
import dev.kuml.ui.UiStateKind
import dev.kuml.ui.UiStateMatrix
import io.kotest.matchers.string.shouldContain
import kotlin.test.Test

/** Every cell of the state matrix (27 blocks x 7 state kinds) through a real patch. */
class StatePatchMatrixTest {
    private val states: Map<UiStateKind, UiState> =
        mapOf(
            UiStateKind.Default to UiState.Default,
            UiStateKind.Disabled to UiState.Disabled,
            UiStateKind.Loading to UiState.Loading,
            UiStateKind.Error to UiState.Error(message = "e"),
            UiStateKind.Focused to UiState.Focused,
            UiStateKind.Selected to UiState.Selected,
            UiStateKind.Empty to UiState.Empty,
        )

    private fun build(
        target: UiBlock,
        state: UiState,
    ): UiModel =
        ui(name = "m", lang = "en") {
            screen(title = "S") {
                val refs = mutableMapOf<UiBlock, ElementRef>()
                refs[UiBlock.Region] =
                    region(kind = RegionKind.Content) {
                        refs[UiBlock.Section] = section { }
                        refs[UiBlock.Divider] = divider()
                        refs[UiBlock.Card] = card { }
                        refs[UiBlock.Text] = text(content = "t")
                        refs[UiBlock.Icon] = icon(name = "i")
                        refs[UiBlock.Spacer] = spacer()
                        refs[UiBlock.Column] = column { }
                        refs[UiBlock.Row] = row { }
                        refs[UiBlock.Box] = box { }
                        refs[UiBlock.Image] = image(alt = null)
                        refs[UiBlock.Placeholder] = placeholder(label = "p")
                        refs[UiBlock.Stat] = stat(label = "l", value = "v")
                        refs[UiBlock.Notice] = notice(message = "m")
                        refs[UiBlock.Detail] = detail { entry(label = "k", value = "v") }
                        refs[UiBlock.Form] =
                            form {
                                refs[UiBlock.Field] = field(label = "f")
                                refs[UiBlock.Action] = action(label = "a")
                            }
                        refs[UiBlock.Collection] =
                            collection {
                                col(header = "H", id = "col1")
                                sampleRow("c", id = "row1")
                            }
                        refs[UiBlock.Col] = elementRef(id = "col1")
                        refs[UiBlock.SampleRow] = elementRef(id = "row1")
                        refs[UiBlock.Tabs] = tabs { refs[UiBlock.Tab] = tab(label = "t") { } }
                        refs[UiBlock.ChipSelectable] = chip(label = "s", selectable = true)
                        refs[UiBlock.ChipPlain] = chip(label = "p", selectable = false)
                    }
                refs[UiBlock.Dialog] = dialog(title = "D", returnFocusTo = FocusTarget.ScreenStart) { }
                variant(name = "v") { patch(target = refs.getValue(target)) { this.state = state } }
            }
        }

    @Test
    fun everyPatchableCellMatchesTheMatrix() {
        var cells = 0
        for (block in UiBlock.entries - setOf(UiBlock.Screen, UiBlock.Col)) {
            for (state in states.values) {
                cells++
                if (UiStateMatrix.isAllowed(block = block, state = state)) {
                    build(target = block, state = state)
                } else {
                    expectRule(ruleId = "UI-STA-001") { build(target = block, state = state) }
                }
            }
        }
        check(cells == 25 * 7)
    }

    @Test
    fun aColumnCannotBePatchedAtAll() {
        for (state in states.values) {
            expectRule(ruleId = "UI-STA-002") { build(target = UiBlock.Col, state = state) }
        }
    }

    @Test
    fun theScreenCellsGoThroughScreenState() {
        for (state in states.values) {
            val build = {
                ui(name = "m", lang = "en") { screen(title = "S") { variant(name = "v", screenState = state) { } } }
            }
            if (UiStateMatrix.isAllowed(block = UiBlock.Screen, state = state)) {
                build()
            } else {
                expectRule(ruleId = "UI-STA-001") { build() }
            }
        }
    }

    @Test
    fun theMessageNamesTheAllowedStatesAndTheTabHint() {
        val e = expectRule(ruleId = "UI-STA-001") { build(target = UiBlock.Tab, state = UiState.Selected) }
        e.message!! shouldContain "selectedTab"
        e.message!! shouldContain "allowed: Default, Disabled, Focused"
    }
}
