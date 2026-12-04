package dev.kuml.cli

import dev.kuml.markdown.MarkdownOutputMode
import dev.kuml.markdown.MarkdownProcessor
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import java.nio.file.Files

/** UML-0024: `kuml markdown` draws the same picture as `kuml render` (nodes, routes and theme). */
class RenderPathParityTest :
    FunSpec({

        fun assertSameSvg(script: String) {
            val file = Files.createTempFile("kuml-parity", ".kuml.kts").toFile()
            try {
                file.writeText(script)
                val rendered = RenderPipeline.renderToSvg(input = file, themeName = null).svg
                val markdown = MarkdownProcessor().process(input = "```kuml\n$script\n```", mode = MarkdownOutputMode.InlineSvg).output
                markdown.trim() shouldBe rendered.trim()
            } finally {
                file.delete()
            }
        }

        test("merged generalizations") {
            assertSameSvg(
                """
                classDiagram(name = "m") {
                    mergeEdges = true
                    val base = classOf(name = "Base")
                    val one = classOf(name = "One")
                    val two = classOf(name = "Two")
                    val three = classOf(name = "Three")
                    generalization(specific = one, general = base)
                    generalization(specific = two, general = base)
                    generalization(specific = three, general = base)
                }
                """.trimIndent(),
            )
        }

        test("left to right state machine") {
            assertSameSvg(
                """
                stateDiagram(name = "m") {
                    orientation = dev.kuml.core.model.StateDiagramOrientation.LEFT_RIGHT
                    val start = initialState()
                    val idle = state(name = "Idle")
                    val busy = state(name = "Busy")
                    val done = state(name = "Done")
                    transition(source = start, target = idle)
                    transition(source = idle, target = busy)
                    transition(source = busy, target = done)
                }
                """.trimIndent(),
            )
        }

        test("layout block with a flow direction") {
            assertSameSvg(
                """
                classDiagram(name = "m") {
                    val a = classOf(name = "A")
                    val b = classOf(name = "B")
                    association(source = a, target = b)
                    layout { direction = Right }
                }
                """.trimIndent(),
            )
        }
    })
