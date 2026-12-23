package dev.kuml.desktop.render

import dev.kuml.desktop.preview.isLatexCapable
import dev.kuml.desktop.simulation.isSimulatable
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.types.shouldBeInstanceOf
import kotlin.time.Duration.Companion.seconds

/** ADR-0019 wave 1d-2: a UI wireframe model is rendered (since wave 1d-3a), never simulated and without LaTeX. */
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

        test("a UI model renders to svg without simulation or LaTeX").config(timeout = 60.seconds) {
            val result = DesktopRenderPipeline.render(script = script, themeName = "kuml")
            val svg = result.shouldBeInstanceOf<DesktopRenderResult.Svg>()
            svg.svg shouldContain "<svg"
            svg.simulatable shouldBe false
            svg.latexCapable shouldBe false
        }

        test("a model with a validation error is an error result") {
            val broken =
                """
                ui(name = "Broken", lang = "en") {
                    screen(title = "Tickets") {
                        region(kind = RegionKind.Content) { collection(title = "Tickets", presentation = CollectionView.Table) { } }
                    }
                }
                """.trimIndent()
            DesktopRenderPipeline
                .render(script = broken, themeName = "kuml")
                .shouldBeInstanceOf<DesktopRenderResult.Error>()
                .message shouldContain "UI-VOC-001"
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
