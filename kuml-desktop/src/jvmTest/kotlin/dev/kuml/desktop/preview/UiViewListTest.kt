package dev.kuml.desktop.preview

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.assertWidthIsAtLeast
import androidx.compose.ui.test.assertWidthIsEqualTo
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.runComposeUiTest
import androidx.compose.ui.unit.dp
import dev.kuml.desktop.i18n.Strings
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.doubles.shouldBeGreaterThanOrEqual
import io.kotest.matchers.floats.shouldBeGreaterThanOrEqual
import io.kotest.matchers.shouldBe

private fun contrast(
    a: Color,
    b: Color,
): Double {
    val x = a.luminance() + 0.05
    val y = b.luminance() + 0.05
    return (maxOf(x, y) / minOf(x, y)).toDouble()
}

@OptIn(ExperimentalTestApi::class, ExperimentalComposeUiApi::class)
class UiViewListTest :
    FunSpec({
        val strings = Strings.forLanguage("en").previewView.uiViews

        test("rows are at least 32 dp high, the chosen one is selected and arrow keys, Home and End choose") {
            runComposeUiTest {
                var wanted by mutableStateOf<String?>(null)
                var focus by mutableStateOf(0)
                setContent {
                    MaterialTheme {
                        Box(Modifier.size(200.dp, 400.dp)) {
                            UiViewList(
                                model = uiViewModel(view = uiState(), wantedKey = wanted, hasError = false),
                                strings = strings,
                                focusSerial = focus,
                                onChoose = { wanted = it },
                                onKeep = {},
                            )
                        }
                    }
                }
                onNodeWithContentDescription("home").assertIsSelected().assertHeightIsAtLeast(32.dp)
                onNodeWithText("Views · 1 of 3").assertExists()
                focus = 1
                waitForIdle()
                val list = onNodeWithContentDescription("Views")
                list.assertIsFocused()
                list.performKeyInput { pressKey(Key.DirectionDown) }
                waitForIdle()
                wanted shouldBe "orders"
                onNodeWithContentDescription("orders").assertIsSelected()
                list.performKeyInput { pressKey(Key.MoveEnd) }
                waitForIdle()
                wanted shouldBe "orders+empty"
                list.performKeyInput { pressKey(Key.MoveHome) }
                waitForIdle()
                wanted shouldBe "home"
                onNodeWithContentDescription("orders").performClick()
                waitForIdle()
                wanted shouldBe "orders"
                list.assertIsFocused()
            }
        }

        test("the fallback has a keep button of at least 24 by 24 dp") {
            runComposeUiTest {
                var kept = 0
                setContent {
                    MaterialTheme {
                        Box(Modifier.size(200.dp, 400.dp)) {
                            UiViewList(
                                model =
                                    uiViewModel(
                                        view = uiState(answered = "gone"),
                                        wantedKey = "gone",
                                        hasError = false,
                                    ),
                                strings = strings,
                                focusSerial = 0,
                                onChoose = {},
                                onKeep = { kept++ },
                            )
                        }
                    }
                }
                onNodeWithText("The selected view is no longer in the model. Showing home.").assertExists()
                onNodeWithText("Keep this view").assertWidthIsAtLeast(24.dp).assertHeightIsAtLeast(24.dp).performClick()
                waitForIdle()
                kept shouldBe 1
            }
        }

        test("a low list keeps its rows and the keep button visible below notes") {
            runComposeUiTest {
                val german = Strings.forLanguage("de").previewView.uiViews
                val model =
                    uiViewModel(view = uiState(answered = "gone"), wantedKey = "gone", hasError = false)
                        .copy(total = 600, duplicateKey = true)
                setContent {
                    MaterialTheme {
                        Box(Modifier.size(380.dp, UI_VIEW_LIST_TOP_HEIGHT)) {
                            UiViewList(model = model, strings = german, focusSerial = 0, onChoose = {}, onKeep = {})
                        }
                    }
                }
                // boundsInRoot is clipped to what is really visible.
                val rows = onNodeWithContentDescription(german.listLabel).fetchSemanticsNode().boundsInRoot
                rows.height shouldBeGreaterThanOrEqual with(density) { 32.dp.toPx() } - 0.5f
                val keep = onNodeWithText(german.keep).fetchSemanticsNode().boundsInRoot
                keep.height shouldBeGreaterThanOrEqual with(density) { 24.dp.toPx() } - 0.5f
            }
        }

        test("the list sits beside a wide diagram and above a narrow one") {
            runComposeUiTest {
                var width by mutableStateOf(600.dp)
                var visible by mutableStateOf(true)
                setContent {
                    Box(Modifier.size(900.dp, 500.dp)) {
                        ViewListLayout(
                            listVisible = visible,
                            modifier = Modifier.size(width, 500.dp),
                            list = { Box(Modifier.size(200.dp, 300.dp)) },
                        ) { Box(Modifier.fillMaxSize()) }
                    }
                }
                onNodeWithTag(UI_VIEW_CONTENT_TAG).assertWidthIsEqualTo(400.dp)
                width = 480.dp
                waitForIdle()
                onNodeWithTag(UI_VIEW_CONTENT_TAG).assertWidthIsEqualTo(480.dp).assertHeightIsAtLeast(360.dp)
                visible = false
                width = 600.dp
                waitForIdle()
                onNodeWithTag(UI_VIEW_CONTENT_TAG).assertWidthIsEqualTo(600.dp)
            }
        }

        test("text and focus frame of the list have enough contrast in the theme of the app") {
            val colors = lightColorScheme()
            contrast(a = colors.onSurface, b = colors.surface) shouldBeGreaterThanOrEqual 4.5
            contrast(a = colors.onSurfaceVariant, b = colors.surface) shouldBeGreaterThanOrEqual 4.5
            contrast(a = colors.onSecondaryContainer, b = colors.secondaryContainer) shouldBeGreaterThanOrEqual 4.5
            contrast(a = colors.error, b = colors.surface) shouldBeGreaterThanOrEqual 4.5
            contrast(a = colors.primary, b = colors.surface) shouldBeGreaterThanOrEqual 3.0
            contrast(a = colors.primary, b = colors.secondaryContainer) shouldBeGreaterThanOrEqual 3.0
        }
    })
