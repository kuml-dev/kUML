package dev.kuml.desktop.render

import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.floats.shouldBeLessThan
import io.kotest.matchers.shouldNotBe
import io.kotest.matchers.types.shouldBeInstanceOf

/** UML-0024: this render path honours `mergeEdges` and puts the general class on top, like `kuml render`. */
class DesktopLayoutParityTest :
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

        fun render(mergeEdges: Boolean): String =
            DesktopRenderPipeline.render(script = script(mergeEdges), themeName = "plain").shouldBeInstanceOf<DesktopRenderResult.Svg>().svg

        test("generalizations are merged and the general class is on top") {
            val merged = render(true)
            merged shouldNotBe render(false)
            top(merged, "Base") shouldBeLessThan top(merged, "One")
        }
    })
