package dev.kuml.io.svg.uml

import dev.kuml.core.dsl.classDiagram
import dev.kuml.core.model.KumlDiagram
import dev.kuml.io.svg.KumlSvgRenderer
import dev.kuml.io.svg.SampleOutput
import dev.kuml.layout.bridge.DiagramLayoutSetup
import dev.kuml.layout.elk.ElkLayoutEngine
import dev.kuml.renderer.theme.core.PlainTheme
import dev.kuml.uml.dsl.attribute
import dev.kuml.uml.dsl.dataType
import dev.kuml.uml.dsl.generalization
import dev.kuml.uml.dsl.operation
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.floats.shouldBeGreaterThanOrEqual
import io.kotest.matchers.floats.shouldBeLessThanOrEqual
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.string.shouldNotContain

/** UML-0047: the data type box through the full pipeline (layout, SVG). */
class UmlDataTypeSvgTest :
    FunSpec(body = {
        fun render(
            diagram: KumlDiagram,
            sample: String,
        ): String {
            val layout = DiagramLayoutSetup.derive(diagram = diagram).layout(diagram = diagram, engine = ElkLayoutEngine()).result
            val svg = KumlSvgRenderer.toSvg(diagram = diagram, layoutResult = layout, theme = PlainTheme())
            SampleOutput.write(filename = "uml-datatype/$sample.svg", content = svg)
            return svg
        }

        /** The `y` of the first text with the given content inside the group of [id]. */
        fun textY(
            svg: String,
            id: String,
            content: String,
        ): Float {
            val group = svg.indexOf("<g id=\"$id\" transform=\"translate(")
            check(group >= 0) { "no group $id" }
            val text = Regex("<text[^>]* y=\"([-\\d.]+)\"[^>]*>\\s*${Regex.escape(content)}\\s*</text>").find(svg, group)
            return checkNotNull(text) { "no text '$content' in $id" }.groupValues[1].toFloat()
        }

        fun viewBoxWidth(svg: String) = Regex("viewBox=\"[-\\d.]+ [-\\d.]+ ([\\d.]+) [\\d.]+\"").find(svg)!!.groupValues[1].toFloat()

        test("a plain data type shows the dataType keyword, its own css class and no rounded corner") {
            val svg =
                render(
                    classDiagram(name = "plain") {
                        dataType(name = "Money") {
                            attribute(name = "amount", type = "Int")
                            operation(name = "plus")
                        }
                    },
                    "plain",
                )
            svg shouldContain "«dataType»"
            svg shouldContain "class=\"kuml-interface kuml-datatype\""
            svg shouldNotContain "«interface»"
            val tag = Regex("<rect[^>]*class=\"kuml-interface kuml-datatype\"[^>]*>").find(svg)!!.value
            tag shouldNotContain "rx="
        }

        test("a stereotype line and the keyword line do not overlap, and a template box stays inside the canvas") {
            val svg =
                render(
                    classDiagram(name = "stereo") {
                        dataType(name = "Box") {
                            stereotypes += "value"
                            templateParameter(name = "T")
                            attribute(name = "content", type = "T")
                        }
                    },
                    "stereotype-template",
                )
            val stereotype = textY(svg = svg, id = "Box", content = "«value»")
            val keyword = textY(svg = svg, id = "Box", content = "«dataType»")
            val title = textY(svg = svg, id = "Box", content = "Box")
            (keyword - stereotype) shouldBeGreaterThanOrEqual 12f
            (title - keyword) shouldBeGreaterThanOrEqual 12f
            Regex("stroke-dasharray=\"8 4\"").findAll(svg).count() shouldBe 1
            val group = svg.indexOf("<g id=\"Box\" transform=\"translate(")
            val origin = Regex("translate\\(([-\\d.]+),([-\\d.]+)\\)").find(svg, group)!!
            val box = Regex("<rect x=\"([-\\d.]+)\" y=\"([-\\d.]+)\" width=\"([\\d.]+)\" [^>]*stroke-dasharray=\"8 4\"").find(svg, group)!!
            val left = origin.groupValues[1].toFloat() + box.groupValues[1].toFloat()
            (left + box.groupValues[3].toFloat()) shouldBeLessThanOrEqual viewBoxWidth(svg)
            (origin.groupValues[2].toFloat() + box.groupValues[2].toFloat()) shouldBeGreaterThanOrEqual 0f
        }

        test("a generalization between two data types is drawn") {
            val svg =
                render(
                    classDiagram(name = "gen") {
                        val base = dataType(name = "Quantity") { attribute(name = "value", type = "Int") }
                        val money = dataType(name = "Money") { attribute(name = "currency", type = "String") }
                        generalization(specific = money, general = base)
                    },
                    "generalization",
                )
            Regex("«dataType»").findAll(svg).count() shouldBe 2
            svg shouldContain "Quantity"
            svg shouldContain "Money"
            svg shouldContain "class=\"kuml-edge\""
        }
    })
