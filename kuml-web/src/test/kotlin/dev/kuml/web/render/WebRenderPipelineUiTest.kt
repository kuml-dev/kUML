package dev.kuml.web.render

import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.types.shouldBeInstanceOf

/** ADR-0019 wave 1d-2: the web renderer refuses a UI wireframe model with a clear message (rendering is wave 1d-3). */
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

        test("a UI model yields a clear error for svg, png and tex") {
            for (format in listOf("svg", "png", "tex")) {
                val result = WebRenderPipeline.render(script = script, format = format, themeName = null, layoutOverride = null)
                val error = result.shouldBeInstanceOf<WebRenderResult.Error>()
                error.message shouldContain "not yet supported"
                error.message shouldContain "kuml validate"
            }
        }
    })
