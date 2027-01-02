package dev.kuml.render

import dev.kuml.core.script.ExtractedDiagram
import dev.kuml.renderer.theme.core.ThemeRegistry
import dev.kuml.ui.dsl.ui
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.types.shouldBeInstanceOf

class ExtractedDiagramRendererUiViewTest :
    FunSpec({
        ExtractedDiagramRenderer.ensureRegistries()
        val theme = checkNotNull(ThemeRegistry.get("kuml"))
        val two =
            ExtractedDiagram.Ui(
                model =
                    ui(name = "Shop", lang = "en") {
                        screen(title = "Home", id = "home") { text(content = "Welcome home") }
                        screen(title = "Cart", id = "cart") { text(content = "Your cart") }
                    },
            )

        test("the wanted view is rendered as svg with the catalog") {
            val view =
                ExtractedDiagramRenderer.renderUiView(extracted = two, wantedKey = "cart", request = RenderRequest(theme = theme))
            view.output.shouldBeInstanceOf<RenderOutput.Svg>().svg shouldContain "Your cart"
            view.catalog.entries.map { it.key } shouldBe listOf("home", "cart")
            view.shown?.key shouldBe "cart"
            view.output.notes shouldBe emptyList()
        }

        test("an unknown key falls back to the first view and png works") {
            val view =
                ExtractedDiagramRenderer.renderUiView(
                    extracted = two,
                    wantedKey = "gone",
                    request = RenderRequest(theme = theme, format = RenderFormat.PNG, widthPx = 300),
                )
            view.shown?.key shouldBe "home"
            view.output
                .shouldBeInstanceOf<RenderOutput.Png>()
                .bytes
                .take(2) shouldBe listOf(0x89.toByte(), 0x50.toByte())
        }

        test("latex is refused and an empty model keeps the old message") {
            shouldThrow<RenderUnsupportedException> {
                ExtractedDiagramRenderer.renderUiView(
                    extracted = two,
                    wantedKey = null,
                    request = RenderRequest(theme = theme, format = RenderFormat.LATEX),
                )
            }.code shouldBe RenderUnsupportedException.CODE_FORMAT_UNSUPPORTED
            val empty = ExtractedDiagram.Ui(model = two.model.copy(screens = emptyList()))
            shouldThrow<RenderUnsupportedException> {
                ExtractedDiagramRenderer.renderUiView(extracted = empty, wantedKey = null, request = RenderRequest(theme = theme))
            }.message.orEmpty() shouldContain "screen"
        }

        test("a model with validation errors is not drawn") {
            val broken = two.model.copy(screens = listOf(two.model.screens[0], two.model.screens[0]))
            shouldThrow<RenderUnsupportedException> {
                ExtractedDiagramRenderer.renderUiView(
                    extracted = ExtractedDiagram.Ui(model = broken),
                    wantedKey = null,
                    request = RenderRequest(theme = theme),
                )
            }.code shouldBe RenderUnsupportedException.CODE_RENDER_FAILED
        }
    })
