package dev.kuml.desktop.plugins

import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asSkiaBitmap
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.hasRequestFocusAction
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.requestFocus
import androidx.compose.ui.test.runComposeUiTest
import androidx.compose.ui.unit.dp
import dev.kuml.desktop.i18n.Strings
import dev.kuml.plugin.api.core.PluginVersion
import dev.kuml.plugin.loader.registry.PluginRegistryEntry
import dev.kuml.plugin.loader.registry.PluginRegistryIndex
import dev.kuml.plugin.loader.registry.PluginRelease
import io.kotest.core.annotation.Tags
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.floats.shouldBeLessThanOrEqual
import io.kotest.matchers.shouldBe
import org.jetbrains.skia.EncodedImageFormat
import org.jetbrains.skia.Image
import java.io.File
import java.time.LocalDate

private fun entry(
    number: Int,
    id: String = "dev.example.p$number",
) = PluginRegistryEntry(
    id = id,
    category = "theme",
    name = "Plugin $number",
    version = "1.0.0",
    manifest = "m",
    downloads = "d",
    releases =
        listOf(
            PluginRelease(version = "1.0.0", pluginApiVersion = "7.0", url = "u", sha256 = "0", size = 1, permissions = emptyList()),
        ),
)

private fun state(vararg entries: PluginRegistryEntry): RegistryTabState.Loaded =
    registryTabState(
        index = PluginRegistryIndex(schemaVersion = 1, plugins = entries.toList()),
        runtimeVersion = PluginVersion(major = 1, minor = 0, patch = 0),
        today = LocalDate.of(2027, 1, 1),
    )

@OptIn(ExperimentalTestApi::class)
@Tags("compose-ui")
class PluginManagerContentTest :
    FunSpec({
        test("a duplicate id appears once and carries the warning") {
            val loaded = state(entry(number = 1), entry(number = 2, id = "dev.example.p1"))

            loaded.items.map { it.entry.name } shouldBe listOf("Plugin 1")
            loaded.items
                .single()
                .assessment.warnings
                .map { it.code.name }
                .contains("REGISTRY_DUPLICATE_ID") shouldBe true
        }

        test("the list names unreadable entries and an unchecked version range, and an unloaded registry is unknown") {
            val strings = Strings.EN
            val ranged = entry(number = 1).let { it.copy(releases = it.releases.map { r -> r.copy(kumlVersionRange = ">=1.0.0") }) }
            val unchecked =
                registryTabState(
                    index = PluginRegistryIndex(schemaVersion = 1, plugins = listOf(ranged)),
                    runtimeVersion = null,
                    today = LocalDate.of(2027, 1, 1),
                )
            var shown by mutableStateOf<RegistryTabState>(RegistryTabState.Loaded(items = unchecked.items, skippedCount = 2))
            runComposeUiTest {
                setContent {
                    MaterialTheme {
                        PluginManagerContent(strings = strings, updateBadge = null, registry = shown, initialTab = 3, onClose = {})
                    }
                }
                onNodeWithText(strings.pluginWarnings.disclaimer).assertIsDisplayed()
                onNodeWithText(strings.pluginWarnings.skipped.format(2)).assertIsDisplayed()
                onNodeWithText(strings.pluginWarnings.rangeNotChecked).assertIsDisplayed()
                shown = RegistryTabState.Unavailable
                waitForIdle()
                onNodeWithText(strings.pluginManagerRegistryUnreachable).assertIsDisplayed()
                onNodeWithText(strings.pluginWarnings.unavailableNote).assertIsDisplayed()
            }
        }

        for ((language, strings) in listOf("de" to Strings.DE, "en" to Strings.EN)) {
            test("a long registry list leaves the close button in the window and can be scrolled by keys ($language)") {
                // Each entry is listed twice, so that every card carries three warnings.
                val loaded = state(*Array(10) { entry(number = it % 5, id = "dev.example.p${it % 5}") })
                loaded.items.map { it.assessment.warnings.size } shouldBe List(5) { 3 }
                runComposeUiTest {
                    setContent {
                        MaterialTheme {
                            Surface(Modifier.width(700.dp).height(500.dp).testTag("host")) {
                                PluginManagerContent(
                                    strings = strings,
                                    updateBadge = null,
                                    registry = loaded,
                                    initialTab = 3,
                                    onClose = {},
                                )
                            }
                        }
                    }
                    waitForIdle()
                    val close = onNodeWithText(strings.dialogClose)
                    close.assertIsDisplayed().assertHeightIsAtLeast(20.dp)
                    val host = onNodeWithTag("host").fetchSemanticsNode().boundsInRoot
                    close.fetchSemanticsNode().boundsInRoot.bottom shouldBeLessThanOrEqual host.bottom
                    onNode(
                        hasRequestFocusAction().and(
                            androidx.compose.ui.test
                                .hasTestTag(REGISTRY_LIST_TAG),
                        ),
                    ).assertExists()
                    val list = onNodeWithTag(REGISTRY_LIST_TAG)
                    list.requestFocus().assertIsFocused()
                    onNodeWithText("Plugin 4").assertDoesNotExist()
                    screenshot(name = "registry-$language", image = onNodeWithTag("host").captureToImage().asSkiaBitmap())
                    repeat(6) {
                        list.performKeyInput { pressKey(Key.PageDown) }
                        waitForIdle()
                    }
                    onNodeWithText("Plugin 4").assertIsDisplayed()
                }
            }
        }
    })

/** Written to the build directory for the visual review. */
private fun screenshot(
    name: String,
    image: org.jetbrains.skia.Bitmap,
) {
    val dir = File("build/sample-output/plugin-manager").apply { mkdirs() }
    File(dir, "$name.png").writeBytes(Image.makeFromBitmap(image).encodeToData(EncodedImageFormat.PNG)!!.bytes)
}
