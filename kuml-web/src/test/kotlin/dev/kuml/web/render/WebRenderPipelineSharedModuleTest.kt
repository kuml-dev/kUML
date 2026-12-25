package dev.kuml.web.render

import dev.kuml.render.ExtractedDiagramRenderer
import dev.kuml.render.RenderOutput
import dev.kuml.render.RenderRequest
import dev.kuml.renderer.theme.core.ThemeRegistry
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.kotest.matchers.types.shouldBeInstanceOf

/** Wave B2 - the web pipeline and the shared render module (used by MCP) produce the same SVG: one pipeline, not two. */
class WebRenderPipelineSharedModuleTest :
    FunSpec({
        beforeSpec { EngineRegistration.ensure() }

        val c4Script =
            """
            c4Model(name = "TestSystem") {
                val user = person(name = "User")
                val sys = softwareSystem(name = "System") {
                    container(name = "Web") { technology = "Ktor" }
                }
                relationship(source = user, target = sys) { technology = "HTTPS" }
                containerDiagram(name = "Test Container View") {
                    system = sys
                    showExternalSystems = false
                }
            }
            """.trimIndent()

        test("web SVG equals the shared module's SVG for a C4 diagram") {
            val web = WebRenderPipeline.render(script = c4Script, format = "svg", themeName = null, layoutOverride = null)
            val webSvg = web.shouldBeInstanceOf<WebRenderResult.Svg>().svg

            val extracted = WebScriptEvaluation.extract(evaluator = WebScriptEvaluation.default, script = c4Script)
            val shared =
                ExtractedDiagramRenderer.render(
                    extracted = extracted,
                    request = RenderRequest(theme = checkNotNull(ThemeRegistry.get("kuml"))),
                )
            shared.shouldBeInstanceOf<RenderOutput.Svg>().svg shouldBe webSvg
        }
    })
