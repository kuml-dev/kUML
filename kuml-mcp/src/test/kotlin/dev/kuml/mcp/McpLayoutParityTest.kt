package dev.kuml.mcp

import dev.kuml.core.script.DiagramExtractor
import dev.kuml.core.script.KumlScriptHost
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.floats.shouldBeLessThan
import io.kotest.matchers.shouldNotBe
import java.io.File
import kotlin.script.experimental.api.valueOrThrow

/** UML-0024: this render path honours `mergeEdges` and puts the general class on top, like `kuml render`. */
class McpLayoutParityTest :
    FunSpec({

        fun script(mergeEdges: Boolean) =
            """
            classDiagram(name = "m") {
                mergeEdges = $mergeEdges
                val base = classOf(name = "Base")
                val one = classOf(name = "One")
                val two = classOf(name = "Two")
                generalization(specific = one, general = base)
                generalization(specific = two, general = base)
            }
            """.trimIndent()

        fun top(
            svg: String,
            id: String,
        ): Float = Regex("<g id=\"$id\" transform=\"translate\\(([0-9.]+),([0-9.]+)\\)\"").find(svg)!!.groupValues[2].toFloat()

        fun render(mergeEdges: Boolean): String {
            val value = KumlScriptHost.eval(code = script(mergeEdges), fileName = "m.kuml.kts").valueOrThrow().returnValue
            val diagram = DiagramExtractor.extract(returnValue = value, input = File("m.kuml.kts"))
            return (
                McpRenderPipeline.render(
                    extracted =
                        dev.kuml.core.script.ExtractedDiagram
                            .Uml(diagram = diagram),
                    format = "svg",
                ) as dev.kuml.render.RenderOutput.Svg
            ).svg
        }

        test("generalizations are merged and the general class is on top") {
            val merged = render(true)
            merged shouldNotBe render(false)
            top(merged, "Base") shouldBeLessThan top(merged, "One")
        }
    })
