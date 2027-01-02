package dev.kuml.web.render

import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.ints.shouldBeGreaterThan
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.types.shouldBeInstanceOf
import kotlin.time.Duration.Companion.seconds

/** ADR-0019 wave 1d-2: the web renderer renders UI wireframe models (rendering since wave 1d-3a). */
class WebRenderPipelineUiTest :
    FunSpec({
        beforeSpec { EngineRegistration.ensure() }

        val script =
            """
            ui(name = "Shop", lang = "en") {
                screen(title = "Home") {
                    region(kind = RegionKind.Content) {
                        action(label = "Buy", intent = ActionIntent.Primary)
                    }
                }
            }
            """.trimIndent()

        val twoScreens =
            """
            ui(name = "Shop", lang = "en") {
                screen(title = "Home", id = "home") {
                    region(kind = RegionKind.Content) { action(label = "Buy", intent = ActionIntent.Primary) }
                }
                screen(title = "Cart", id = "cart") {
                    region(kind = RegionKind.Content) { action(label = "Pay", intent = ActionIntent.Primary) }
                }
            }
            """.trimIndent()

        test("svg shows the first screen, lists all views and refuses LaTeX in advance").config(timeout = 60.seconds) {
            val result =
                WebRenderPipeline
                    .render(script = twoScreens, format = "svg", themeName = null, layoutOverride = null)
                    .shouldBeInstanceOf<WebRenderResult.Svg>()
            result.svg shouldContain "<svg"
            result.notes shouldBe emptyList()
            val ui = checkNotNull(result.ui)
            ui.catalog.entries.map { it.key } shouldBe listOf("home", "cart")
            ui.shown?.key shouldBe "home"
            result.latexSupported shouldBe false
            result.latexUnsupportedReason shouldContain "not available for UI diagrams"
        }

        test("the wanted view is shown, an unknown one falls back") {
            fun svg(key: String?) =
                WebRenderPipeline
                    .render(script = twoScreens, format = "svg", themeName = null, layoutOverride = null, uiArtefact = key)
                    .shouldBeInstanceOf<WebRenderResult.Svg>()
            svg("cart").svg shouldContain "Pay"
            svg("cart").ui?.shown?.key shouldBe "cart"
            svg("gone").ui?.shown?.key shouldBe "home"
        }

        test("the theme hint stays in the notes") {
            val result =
                WebRenderPipeline
                    .render(script = twoScreens, format = "svg", themeName = "plain", layoutOverride = null)
                    .shouldBeInstanceOf<WebRenderResult.Svg>()
            result.notes.single() shouldContain "does not apply to UI diagrams"
        }

        test("png renders") {
            val result = WebRenderPipeline.render(script = script, format = "png", themeName = null, layoutOverride = null, widthPx = 400)
            result.shouldBeInstanceOf<WebRenderResult.Png>().pngBytes.size shouldBeGreaterThan 100
        }

        test("tex is refused with a clear message") {
            val result = WebRenderPipeline.render(script = script, format = "tex", themeName = null, layoutOverride = null)
            result.shouldBeInstanceOf<WebRenderResult.Error>().message shouldContain "svg and png"
        }

        test("a model with a validation error is an error, not a picture") {
            val broken =
                """
                ui(name = "Broken", lang = "en") {
                    screen(title = "Tickets") {
                        region(kind = RegionKind.Content) { collection(title = "Tickets", presentation = CollectionView.Table) { } }
                    }
                }
                """.trimIndent()
            val result = WebRenderPipeline.render(script = broken, format = "svg", themeName = null, layoutOverride = null)
            result.shouldBeInstanceOf<WebRenderResult.Error>().message shouldContain "UI-VOC-001"
        }
    })
