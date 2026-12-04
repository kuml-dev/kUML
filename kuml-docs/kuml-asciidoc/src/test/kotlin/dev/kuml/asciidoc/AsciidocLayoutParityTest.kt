package dev.kuml.asciidoc

import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.floats.shouldBeLessThan
import io.kotest.matchers.shouldNotBe
import io.kotest.matchers.string.shouldContain

/** UML-0024: this render path honours `mergeEdges` and puts the general class on top, like `kuml render`. */
class AsciidocLayoutParityTest :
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
            AsciidocRenderPipeline.renderSvg(
                extracted = AsciidocRenderPipeline.evaluate(source = script(mergeEdges), virtualName = "m.kuml.kts"),
            )

        test("generalizations are merged and the general class is on top") {
            val merged = render(true)
            merged shouldNotBe render(false)
            top(merged, "Base") shouldBeLessThan top(merged, "One")
        }

        test("the default theme is kuml and plain can still be chosen") {
            render(false) shouldContain "theme: kUML"
            val extracted = AsciidocRenderPipeline.evaluate(source = script(false), virtualName = "m.kuml.kts")
            AsciidocRenderPipeline.renderSvg(extracted = extracted, theme = AsciidocRenderPipeline.resolveTheme("plain")) shouldContain
                "theme: Plain"
        }
    })
