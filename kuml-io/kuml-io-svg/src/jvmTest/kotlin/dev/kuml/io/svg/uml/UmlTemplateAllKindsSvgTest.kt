package dev.kuml.io.svg.uml

import dev.kuml.core.dsl.classDiagram
import dev.kuml.core.dsl.componentDiagram
import dev.kuml.core.model.KumlDiagram
import dev.kuml.io.svg.KumlSvgRenderer
import dev.kuml.io.svg.SampleOutput
import dev.kuml.layout.bridge.DiagramLayoutSetup
import dev.kuml.layout.elk.ElkLayoutEngine
import dev.kuml.renderer.theme.core.PlainTheme
import dev.kuml.uml.dsl.associationClass
import dev.kuml.uml.dsl.attribute
import dev.kuml.uml.dsl.classOf
import dev.kuml.uml.dsl.component
import dev.kuml.uml.dsl.enumOf
import dev.kuml.uml.dsl.interfaceOf
import dev.kuml.uml.dsl.literal
import dev.kuml.uml.dsl.operation
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.floats.shouldBeGreaterThanOrEqual
import io.kotest.matchers.floats.shouldBeLessThanOrEqual
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.string.shouldNotContain

/** UML-0040 and UML-0049: the template parameter box on every classifier, and `<T>` on an operation, through the full pipeline. */
class UmlTemplateAllKindsSvgTest :
    FunSpec(body = {
        fun render(
            diagram: KumlDiagram,
            sample: String,
        ): String {
            val layout = DiagramLayoutSetup.derive(diagram = diagram).layout(diagram = diagram, engine = ElkLayoutEngine()).result
            val svg = KumlSvgRenderer.toSvg(diagram = diagram, layoutResult = layout, theme = PlainTheme())
            SampleOutput.write(filename = "uml-template-all-kinds/$sample.svg", content = svg)
            return svg
        }

        class Box(
            val left: Float,
            val top: Float,
            val right: Float,
        )

        val boxPattern =
            Regex(
                "<rect x=\"([-\\d.]+)\" y=\"([-\\d.]+)\" width=\"([\\d.]+)\" height=\"([\\d.]+)\" class=\"kuml-class\" stroke-dasharray=\"8 4\"",
            )

        /** Absolute position of the dashed box inside the group of [id]. */
        fun boxOf(
            svg: String,
            id: String,
        ): Box {
            val start = svg.indexOf("<g id=\"$id\" transform=\"translate(")
            check(start >= 0) { "no group $id" }
            val origin = Regex("translate\\(([-\\d.]+),([-\\d.]+)\\)").find(svg, start)!!
            val box = checkNotNull(boxPattern.find(svg, start)) { "no template box in $id" }
            val (x, y, w) = box.destructured
            val ox = origin.groupValues[1].toFloat()
            val oy = origin.groupValues[2].toFloat()
            return Box(left = ox + x.toFloat(), top = oy + y.toFloat(), right = ox + x.toFloat() + w.toFloat())
        }

        fun viewBoxWidth(svg: String) = Regex("viewBox=\"[-\\d.]+ [-\\d.]+ ([\\d.]+) [\\d.]+\"").find(svg)!!.groupValues[1].toFloat()

        fun dashedBoxes(svg: String) = boxPattern.findAll(svg).count()

        test("a single template interface and a single template enumeration keep their box inside the canvas") {
            val iface =
                render(
                    classDiagram(name = "i") { interfaceOf(name = "Repo") { templateParameter(name = "T", type = "Entity") } },
                    "interface",
                )
            dashedBoxes(iface) shouldBe 1
            boxOf(iface, "Repo").right shouldBeLessThanOrEqual viewBoxWidth(iface)
            boxOf(iface, "Repo").top shouldBeGreaterThanOrEqual 0f
            iface shouldContain "T &gt; Entity"

            val enum =
                render(
                    classDiagram(name = "e") {
                        enumOf(name = "Level") {
                            literal(name = "LOW")
                            templateParameter(name = "N", parameterType = "Integer")
                        }
                    },
                    "enumeration",
                )
            dashedBoxes(enum) shouldBe 1
            boxOf(enum, "Level").right shouldBeLessThanOrEqual viewBoxWidth(enum)
            boxOf(enum, "Level").top shouldBeGreaterThanOrEqual 0f
        }

        test("class, interface, enumeration and association class each draw one box, on a diagram with edges") {
            val svg =
                render(
                    classDiagram(name = "all") {
                        val a = classOf(name = "A") { templateParameter(name = "T") }
                        val b = interfaceOf(name = "B") { templateParameter(name = "U") }
                        enumOf(name = "C") {
                            literal(name = "X")
                            templateParameter(name = "V")
                        }
                        associationClass(name = "Link", sourceId = a.id, targetId = b.id) {
                            templateParameter(name = "W")
                            attribute(name = "since", type = "Int")
                        }
                    },
                    "all",
                )
            dashedBoxes(svg) shouldBe 4
            for (id in listOf("A", "B", "C", "Link")) boxOf(svg, id).right shouldBeLessThanOrEqual viewBoxWidth(svg)
        }

        test("a template component moves its symbol left of the box and keeps the title clear of both") {
            val svg =
                render(
                    componentDiagram(
                        name = "c",
                    ) { component(name = "LongComponentTitle") { templateParameter(name = "Key", type = "Comparable") } },
                    "component",
                )
            dashedBoxes(svg) shouldBe 1
            val box = boxOf(svg, "LongComponentTitle")
            val group = svg.substring(svg.indexOf("<g id=\"LongComponentTitle\""))
            val origin = Regex("translate\\(([-\\d.]+),([-\\d.]+)\\)").find(group)!!.groupValues[1].toFloat()
            val symbol = Regex("<rect x=\"([-\\d.]+)\" y=\"6\" width=\"12\" height=\"6\"").find(group)!!.groupValues[1].toFloat()
            // Right edge of the symbol is at least 6 px left of the box.
            (origin + symbol + 12f) shouldBeLessThanOrEqual box.left - 6f + 0.01f
            // The title is centred at (w - 20) / 2 and ends before the symbol.
            val width = Regex("<rect width=\"([\\d.]+)\"").find(group)!!.groupValues[1].toFloat()
            val titleRight = (width - 20f) / 2f + "LongComponentTitle".length * 7.5f / 2f
            titleRight shouldBeLessThanOrEqual symbol
            box.right shouldBeLessThanOrEqual viewBoxWidth(svg)
        }

        test("a component without parameters keeps the symbol where it was") {
            val svg = render(componentDiagram(name = "c") { component(name = "Plain") }, "component-plain")
            dashedBoxes(svg) shouldBe 0
            val group = svg.substring(svg.indexOf("<g id=\"Plain\""))
            val width = Regex("<rect width=\"([\\d.]+)\"").find(group)!!.groupValues[1].toFloat()
            Regex("<rect x=\"([-\\d.]+)\" y=\"6\" width=\"12\"").find(group)!!.groupValues[1].toFloat() shouldBe (width - 20f)
        }

        test("an operation with template parameters shows <T > Comparable> in its line, escaped once, and draws no box") {
            val svg =
                render(
                    classDiagram(name = "o") {
                        classOf(name = "Util") {
                            operation(name = "max") {
                                templateParameter(name = "T", type = "Comparable")
                                templateParameter(name = "U")
                            }
                        }
                    },
                    "operation",
                )
            dashedBoxes(svg) shouldBe 0
            svg shouldContain "max&lt;T &gt; Comparable, U&gt;()"
            svg shouldNotContain "&amp;lt;"
            svg shouldNotContain "&amp;gt;"
        }
    })
