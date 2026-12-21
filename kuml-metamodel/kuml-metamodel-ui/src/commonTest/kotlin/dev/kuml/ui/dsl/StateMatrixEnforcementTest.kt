package dev.kuml.ui.dsl

import dev.kuml.ui.FocusTarget
import dev.kuml.ui.RegionKind
import dev.kuml.ui.UiBlock
import dev.kuml.ui.UiState
import dev.kuml.ui.UiStateKind
import dev.kuml.ui.UiStateMatrix
import io.kotest.matchers.shouldBe
import kotlin.test.Test

class StateMatrixEnforcementTest {
    private fun inContent(block: ContentScope.() -> Unit) {
        contentModel(block = block)
    }

    /** One builder call per building block that has a `state` parameter. */
    private val builders: Map<UiBlock, (UiState) -> Unit> =
        mapOf(
            UiBlock.Region to { s ->
                ui(name = "m", lang = "en") {
                    screen(title = "S") { region(kind = RegionKind.Content, state = s) { } }
                }
                Unit
            },
            UiBlock.Dialog to { s ->
                ui(name = "m", lang = "en") {
                    screen(title = "S") { dialog(title = "D", returnFocusTo = FocusTarget.ScreenStart, state = s) { } }
                }
                Unit
            },
            UiBlock.Section to { s -> inContent { section(state = s) { } } },
            UiBlock.Card to { s -> inContent { card(state = s) { } } },
            UiBlock.Text to { s -> inContent { text(content = "t", state = s) } },
            UiBlock.Icon to { s -> inContent { icon(name = "i", state = s) } },
            UiBlock.Column to { s -> inContent { column(state = s) { } } },
            UiBlock.Row to { s -> inContent { row(state = s) { } } },
            UiBlock.Box to { s -> inContent { box(state = s) { } } },
            UiBlock.Image to { s -> inContent { image(alt = null, state = s) } },
            UiBlock.Placeholder to { s -> inContent { placeholder(label = "p", state = s) } },
            UiBlock.Stat to { s -> inContent { stat(label = "l", value = "v", state = s) } },
            UiBlock.Notice to { s -> inContent { notice(message = "m", state = s) } },
            UiBlock.Detail to { s -> inContent { detail(state = s) { } } },
            UiBlock.Form to { s -> inContent { form(state = s) { } } },
            UiBlock.Field to { s -> inContent { field(label = "f", state = s) } },
            UiBlock.Action to { s -> inContent { action(label = "a", state = s) } },
            UiBlock.Collection to { s -> inContent { collection(state = s) { } } },
            UiBlock.SampleRow to { s -> inContent { collection { sampleRow("c", state = s) } } },
            UiBlock.Tabs to { s -> inContent { tabs(state = s) { } } },
            UiBlock.Tab to { s -> inContent { tabs { tab(label = "t", state = s) { } } } },
            UiBlock.ChipSelectable to { s -> inContent { chip(label = "c", selectable = true, state = s) } },
            UiBlock.ChipPlain to { s -> inContent { chip(label = "c", selectable = false, state = s) } },
        )

    private val states: Map<UiStateKind, UiState> =
        mapOf(
            UiStateKind.Default to UiState.Default,
            UiStateKind.Disabled to UiState.Disabled,
            UiStateKind.Loading to UiState.Loading,
            UiStateKind.Error to UiState.Error(message = "boom"),
            UiStateKind.Focused to UiState.Focused,
            UiStateKind.Selected to UiState.Selected,
            UiStateKind.Empty to UiState.Empty,
        )

    @Test
    fun everyBlockWithAStateParameterIsCovered() {
        // Screen, Divider, Spacer and Col have no state parameter.
        val expected = UiBlock.entries.toSet() - setOf(UiBlock.Screen, UiBlock.Divider, UiBlock.Spacer, UiBlock.Col)
        builders.keys shouldBe expected
        states.keys shouldBe UiStateKind.entries.toSet()
    }

    @Test
    fun builderFailsExactlyWhenTheMatrixForbidsTheState() {
        for ((block, build) in builders) {
            for (state in states.values) {
                val allowed = UiStateMatrix.isAllowed(block = block, state = state)
                if (allowed) {
                    build(state)
                } else {
                    val e = expectRule(ruleId = "UI-STA-001") { build(state) }
                    e.message!!.startsWith("UI-STA-001: ") shouldBe true
                }
            }
        }
    }

    @Test
    fun errorWithEmptyMessageIsNotABuilderError() {
        contentModel { field(label = "f", state = UiState.Error(message = "")) }
    }
}
