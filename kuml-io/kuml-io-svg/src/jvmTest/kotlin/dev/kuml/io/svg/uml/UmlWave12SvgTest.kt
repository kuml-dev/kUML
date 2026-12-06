package dev.kuml.io.svg.uml

import dev.kuml.core.dsl.classDiagram
import dev.kuml.core.model.KumlDiagram
import dev.kuml.io.svg.KumlSvgRenderer
import dev.kuml.io.svg.SampleOutput
import dev.kuml.layout.bridge.DiagramLayoutSetup
import dev.kuml.layout.elk.ElkLayoutEngine
import dev.kuml.renderer.theme.core.PlainTheme
import dev.kuml.uml.Multiplicity
import dev.kuml.uml.Visibility
import dev.kuml.uml.dsl.association
import dev.kuml.uml.dsl.attribute
import dev.kuml.uml.dsl.classOf
import dev.kuml.uml.dsl.operation
import dev.kuml.uml.dsl.part
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.string.shouldNotContain
import io.kotest.matchers.collections.shouldContain as listShouldContain

/** UML-0026 and UML-0032 through DSL, layout bridge, ELK and the SVG renderer. */
class UmlWave12SvgTest :
    FunSpec(body = {
        fun render(
            diagram: KumlDiagram,
            sample: String,
        ): String {
            val layout = DiagramLayoutSetup.derive(diagram = diagram).layout(diagram = diagram, engine = ElkLayoutEngine()).result
            val svg = KumlSvgRenderer.toSvg(diagram = diagram, layoutResult = layout, theme = PlainTheme())
            SampleOutput.write(filename = "uml-wave12/$sample.svg", content = svg)
            return svg
        }

        /** The text content of every `<text>` element, trimmed. */
        fun texts(svg: String): List<String> = Regex("<text[^>]*>([^<]*)</text>").findAll(svg).map { it.groupValues[1].trim() }.toList()

        test("an unspecified visibility draws no mark and no leading space") {
            val svg =
                render(
                    diagram =
                        classDiagram(name = "d") {
                            classOf(name = "Thing") {
                                attribute(name = "a", type = "Int", visibility = Visibility.PUBLIC)
                                attribute(name = "b", type = "Int", visibility = Visibility.UNSPECIFIED)
                                attribute(name = "c", type = "Int")
                                operation(name = "op") { visibility = Visibility.UNSPECIFIED }
                                operation(name = "pub") { visibility = Visibility.PUBLIC }
                            }
                        },
                    sample = "visibility",
                )
            val t = texts(svg)
            t listShouldContain "+ a: Int"
            t listShouldContain "b: Int"
            t listShouldContain "- c: Int"
            t listShouldContain "op()"
            t listShouldContain "+ pub()"
            t.none { it == " b: Int" || it.startsWith(" ") } shouldBe true
        }

        test("a symbolic multiplicity is drawn at a part and at an association end") {
            val svg =
                render(
                    diagram =
                        classDiagram(name = "d") {
                            val item = classOf(name = "Item")
                            val bag =
                                classOf(name = "Bag") {
                                    templateParameter(name = "k")
                                    part(name = "items", type = "Item", multiplicity = "0..k")
                                }
                            association(source = bag, target = item) {
                                source { multiplicity("n+1") }
                                target { multiplicity("k..*") }
                            }
                        },
                    sample = "multiplicity",
                )
            val t = texts(svg)
            t listShouldContain "items : Item [0..k]"
            t listShouldContain "n+1"
            t listShouldContain "k..*"
        }

        test("symbols with markup characters are escaped exactly once") {
            val svg =
                render(
                    diagram =
                        classDiagram(name = "d") {
                            classOf(name = "A") {
                                attribute(
                                    name = "x",
                                    type = "Int",
                                    multiplicity = Multiplicity(lower = 0, upper = null, upperSymbol = "a<b&c_%"),
                                )
                            }
                        },
                    sample = "escaping",
                )
            svg shouldContain "[0..a&lt;b&amp;c_%]"
            svg shouldNotContain "&amp;lt;"
            svg shouldNotContain "a<b"
        }
    })
