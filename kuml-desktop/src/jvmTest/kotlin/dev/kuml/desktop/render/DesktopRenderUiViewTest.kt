package dev.kuml.desktop.render

import dev.kuml.desktop.AppState
import dev.kuml.desktop.preview.ImageFormat
import dev.kuml.desktop.preview.exportTarget
import dev.kuml.desktop.preview.uiViewModel
import dev.kuml.desktop.renderDelayFor
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.kotest.matchers.shouldNotBe
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.types.shouldBeInstanceOf
import kotlinx.coroutines.runBlocking
import java.io.File
import kotlin.time.Duration.Companion.seconds

private val TWO_SCREENS =
    """
    ui(name = "Shop", lang = "en") {
        screen(title = "Home") {
            region(kind = RegionKind.Content) { action(label = "Buy", intent = ActionIntent.Primary) }
        }
        screen(title = "Orders") {
            region(kind = RegionKind.Content) { action(label = "Refresh", intent = ActionIntent.Primary) }
        }
    }
    """.trimIndent()

class DesktopRenderUiViewTest :
    FunSpec({

        test("the pipeline renders the chosen view and lists all views").config(timeout = 120.seconds) {
            val first =
                DesktopRenderPipeline
                    .render(script = TWO_SCREENS, themeName = "kuml")
                    .shouldBeInstanceOf<DesktopRenderResult.Svg>()
            val ui = first.ui!!
            ui.catalog.total shouldBe 2
            ui.shownKey shouldBe
                ui.catalog.entries
                    .first()
                    .key
            val other =
                ui.catalog.entries
                    .last()
                    .key
            val second =
                DesktopRenderPipeline
                    .render(script = TWO_SCREENS, themeName = "kuml", uiArtefact = other)
                    .shouldBeInstanceOf<DesktopRenderResult.Svg>()
            second.svg shouldContain "Refresh"
            second.svg shouldNotBe first.svg
            second.ui!!.fileSuffix shouldBe other
            exportTarget(format = ImageFormat.PNG, svg = second.svg, baseName = "shop", suffix = second.ui!!.fileSuffix)!!
                .suggestedFileName shouldBe "shop.$other.png"
        }

        test("a non-UI diagram has no view list").config(timeout = 120.seconds) {
            DesktopRenderPipeline
                .render(script = "classDiagram(name = \"T\") { }", themeName = "kuml")
                .shouldBeInstanceOf<DesktopRenderResult.Svg>()
                .ui shouldBe null
        }

        test("an error keeps image, view list and suffix; another diagram drops the list").config(timeout = 180.seconds) {
            runBlocking {
                val state = AppState()
                val controller = DesktopRenderController(state = state, scope = this)

                fun inputs(script: String) =
                    RenderInputs(
                        script = script,
                        themeName = "kuml",
                        watermark = false,
                        uiArtefact = state.uiWantedKey,
                        uiDocumentSerial = state.uiDocumentSerial,
                    )
                controller.renderNow(inputs(TWO_SCREENS)).await()
                state.uiWantedKey =
                    state.uiView!!
                        .info.catalog.entries
                        .last()
                        .key
                controller.renderNow(inputs(TWO_SCREENS)).await()
                val svg = state.lastSvg
                val view = state.uiView!!
                view.answeredKey shouldBe state.uiWantedKey
                controller.renderNow(inputs("ui(name = ")).await()
                state.lastError shouldNotBe null
                state.lastSvg shouldBe svg
                state.uiView shouldBe view
                controller.renderNow(inputs("classDiagram(name = \"T\") { }")).await()
                state.uiView shouldBe null
            }
        }

        test("a reload of the same file keeps the choice, another file and New reset it") {
            val state = AppState()
            state.loadFrom(file = File("a.kuml.kts"), content = "1")
            state.uiWantedKey = "orders"
            val serial = state.uiDocumentSerial
            state.loadFrom(file = File("./a.kuml.kts"), content = "2")
            state.uiWantedKey shouldBe "orders"
            state.uiDocumentSerial shouldBe serial
            state.markSaved(File("b.kuml.kts"))
            state.uiWantedKey shouldBe "orders"
            state.loadFrom(file = File("c.kuml.kts"), content = "3")
            state.uiWantedKey shouldBe null
            state.uiDocumentSerial shouldBe serial + 1
            state.uiWantedKey = "x"
            state.newScript()
            state.newScript()
            state.uiWantedKey shouldBe null
            state.uiDocumentSerial shouldBe serial + 3
            uiViewModel(view = null, wantedKey = state.uiWantedKey, hasError = false).visible shouldBe false
        }

        test("another view of the same document renders sooner than an edit") {
            val inputs = RenderInputs(script = "s", themeName = "kuml", watermark = false, uiArtefact = "b", uiDocumentSerial = 1)
            renderDelayFor(previousScript = "s", inputs = inputs, previousArtefact = "a", previousSerial = 1) shouldBe
                UI_VIEW_RENDER_DELAY_MS
            renderDelayFor(previousScript = "s", inputs = inputs, previousArtefact = "a", previousSerial = 0) shouldBe 0L
            renderDelayFor(previousScript = "t", inputs = inputs, previousArtefact = "a", previousSerial = 1) shouldBe
                DesktopRenderController.DEFAULT_DEBOUNCE_MS
        }
    })
