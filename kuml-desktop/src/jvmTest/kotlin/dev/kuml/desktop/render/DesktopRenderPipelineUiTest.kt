package dev.kuml.desktop.render

import dev.kuml.desktop.preview.isLatexCapable
import dev.kuml.desktop.simulation.isSimulatable
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.types.shouldBeInstanceOf

/** ADR-0019 wave 1d-2: a UI wireframe model is refused with a clear message (rendering follows in wave 1d-3). */
class DesktopRenderPipelineUiTest :
    FunSpec({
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

        test("a UI model yields a clear error, not a blank preview") {
            val result = DesktopRenderPipeline.render(script = script, themeName = "kuml")
            val error = result.shouldBeInstanceOf<DesktopRenderResult.Error>()
            error.message shouldContain "not yet supported"
            error.message shouldContain "kuml validate"
        }

        test("a UI model is neither simulatable nor LaTeX-capable") {
            val extracted =
                dev.kuml.core.script.DiagramExtractor.extractAny(
                    returnValue =
                        (
                            dev.kuml.core.script.KumlScriptHost.eval(
                                code = script,
                            ) as kotlin.script.experimental.api.ResultWithDiagnostics.Success
                        ).value.returnValue,
                    input = java.io.File("ui.kuml.kts"),
                )
            isSimulatable(extracted) shouldBe false
            isLatexCapable(extracted) shouldBe false
        }
    })
