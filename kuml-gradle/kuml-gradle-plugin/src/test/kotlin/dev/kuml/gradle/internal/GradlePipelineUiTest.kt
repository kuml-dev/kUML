package dev.kuml.gradle.internal

import dev.kuml.core.script.ExtractedDiagram
import dev.kuml.core.script.ScriptEvaluationException
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.ints.shouldBeGreaterThan
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.types.shouldBeInstanceOf
import java.nio.file.Files
import kotlin.time.Duration.Companion.seconds

/** ADR-0019 wave 1d-2: the Gradle pipeline extracts a UI model; single-image renderers point to renderUi, which writes the images. */
class GradlePipelineUiTest :
    FunSpec({
        val file =
            Files.createTempFile("ui", ".kuml.kts").toFile().apply {
                deleteOnExit()
                writeText(
                    """
                    ui(name = "Shop", lang = "en") {
                        screen(title = "Home") {
                            region(kind = RegionKind.Content) {
                                action(label = "Buy", intent = ActionIntent.Primary)
                            }
                        }
                    }
                    """.trimIndent(),
                )
            }

        test("a UI script is extracted, named, and refused by the renderers with the shared message") {
            val extracted = GradlePipeline.evaluate(file)
            extracted.shouldBeInstanceOf<ExtractedDiagram.Ui>()
            GradlePipeline.diagramName(extracted) shouldBe "Shop"
            val svg =
                shouldThrow<ScriptEvaluationException> {
                    GradlePipeline.renderSvg(
                        extracted = extracted,
                        theme = GradlePipeline.defaultTheme(),
                    )
                }
            svg.message!! shouldContain "renderUi"
            shouldThrow<ScriptEvaluationException> {
                GradlePipeline.renderPng(extracted = extracted, theme = GradlePipeline.defaultTheme(), widthPx = 800)
            }
        }

        test("renderUi yields one svg per image and refuses an invalid model").config(timeout = 90.seconds) {
            val extracted = GradlePipeline.evaluate(file) as ExtractedDiagram.Ui
            val warnings = mutableListOf<String>()
            val files = GradlePipeline.renderUi(model = extracted.model, format = "svg", widthPx = 800, warn = { warnings += it })
            files.size shouldBe 1
            files[0].suffix shouldBe null
            String(files[0].bytes, Charsets.UTF_8) shouldContain "<svg"
            val png = GradlePipeline.renderUi(model = extracted.model, format = "png", widthPx = 300, warn = {})
            png[0].bytes.size shouldBeGreaterThan 100
            shouldThrow<ScriptEvaluationException> {
                GradlePipeline.renderUi(model = extracted.model, format = "latex", widthPx = 300, warn = {})
            }.message!! shouldContain "svg and png"
        }
    })
