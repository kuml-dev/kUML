package dev.kuml.gradle.internal

import dev.kuml.core.script.ExtractedDiagram
import dev.kuml.core.script.ScriptEvaluationException
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.types.shouldBeInstanceOf
import java.nio.file.Files

/** ADR-0019 wave 1d-2: the Gradle pipeline extracts a UI model but refuses to render it with a clear message. */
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
            svg.message!! shouldContain "not yet supported"
            svg.message!! shouldContain "kuml validate"
            shouldThrow<ScriptEvaluationException> {
                GradlePipeline.renderPng(extracted = extracted, theme = GradlePipeline.defaultTheme(), widthPx = 800)
            }
        }
    })
