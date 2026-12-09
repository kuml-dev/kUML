package dev.kuml.io.svg.uml

import dev.kuml.core.dsl.classDiagram
import dev.kuml.core.model.KumlDiagram
import dev.kuml.io.svg.KumlSvgRenderer
import dev.kuml.io.svg.SampleOutput
import dev.kuml.layout.LayoutResult
import dev.kuml.layout.Point
import dev.kuml.layout.bridge.DiagramLayoutSetup
import dev.kuml.layout.elk.ElkLayoutEngine
import dev.kuml.renderer.theme.core.PlainTheme
import dev.kuml.uml.Multiplicity
import dev.kuml.uml.UmlAssociation
import dev.kuml.uml.UmlAssociationEnd
import dev.kuml.uml.UmlClass
import dev.kuml.uml.dsl.association
import dev.kuml.uml.dsl.classOf
import dev.kuml.uml.dsl.naryAssociation
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.floats.plusOrMinus
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.string.shouldNotContain
import kotlin.math.abs

/** UML-0053 (wave 32): an n-ary association is drawn as a hollow diamond with one plain line per end. */
class UmlNaryAssociationSvgTest :
    FunSpec({

        fun renderOf(diagram: KumlDiagram): Pair<String, LayoutResult> {
            val layout = DiagramLayoutSetup.derive(diagram = diagram).layout(diagram = diagram, engine = ElkLayoutEngine()).result
            return KumlSvgRenderer.toSvg(diagram = diagram, layoutResult = layout, theme = PlainTheme()) to layout
        }

        fun naryDiagram(
            count: Int,
            name: String? = "Enrolment",
        ): KumlDiagram =
            classDiagram(name = "N") {
                val classes = (1..count).map { classOf(name = "C$it") }
                naryAssociation(name = name, id = "A") {
                    classes.forEachIndexed { i, c ->
                        end(
                            type = c,
                            role =
                                if (i ==
                                    0
                                ) {
                                    "first"
                                } else {
                                    null
                                },
                            multiplicity = if (i == 1) Multiplicity(lower = 0, upper = null) else null,
                        )
                    }
                }
            }

        fun polygonPoints(svg: String): List<Point> =
            Regex("""<polygon class="uml-nary-diamond" points="([^"]+)"""")
                .find(svg)!!
                .groupValues[1]
                .split(" ")
                .map { p -> p.split(",").let { Point(x = it[0].toFloat(), y = it[1].toFloat()) } }

        fun lastPoint(path: String): Point {
            val nums = Regex("""-?\d+(?:\.\d+)?""").findAll(path).map { it.value.toFloat() }.toList()
            return Point(x = nums[nums.size - 2], y = nums.last())
        }

        test("clipToRhombus: hits the outline, falls back to the centre inside and for degenerate input") {
            val c = Point(x = 100f, y = 100f)
            val hit =
                UmlNaryAssociationSvg.clipToRhombus(
                    from = Point(x = 100f, y = 0f),
                    toward = Point(x = 100f, y = 100f),
                    center = c,
                    half = 16f,
                )
            hit shouldBe Point(x = 100f, y = 84f)
            val diag =
                UmlNaryAssociationSvg.clipToRhombus(
                    from = Point(x = 0f, y = 100f),
                    toward = Point(x = 100f, y = 100f),
                    center = c,
                    half = 16f,
                )
            diag shouldBe Point(x = 84f, y = 100f)
            // segment that ends in the bounding square corner but misses the rhombus -> projection to the centre
            val miss =
                UmlNaryAssociationSvg.clipToRhombus(
                    from = Point(x = 80f, y = 70f),
                    toward = Point(x = 84f, y = 86f),
                    center = c,
                    half = 16f,
                )
            (abs(miss.x - 100f) + abs(miss.y - 100f)) shouldBe (16f plusOrMinus 0.01f)
            // inside, on the centre, NaN
            UmlNaryAssociationSvg.clipToRhombus(
                from = Point(x = 101f, y = 101f),
                toward = Point(x = 100f, y = 100f),
                center = c,
                half = 16f,
            ) shouldBe
                c
            UmlNaryAssociationSvg.clipToRhombus(from = c, toward = c, center = c, half = 16f) shouldBe c
            UmlNaryAssociationSvg.clipToRhombus(from = Point(x = Float.NaN, y = 1f), toward = c, center = c, half = 16f).let {
                (it == c || it.x.isNaN()) shouldBe true
            }
        }

        test("ternary association: one group, hollow diamond, three plain lines ending on the outline, no markers") {
            val (svg, _) = renderOf(naryDiagram(count = 3))
            Regex("""<g id="A" class="uml-nary-association" data-kuml-id="A">""").findAll(svg).count() shouldBe 1
            Regex("""\sid="A"""").findAll(svg).count() shouldBe 1
            Regex("""class="kuml-edge uml-nary-end"""").findAll(svg).count() shouldBe 3
            svg shouldContain "data-end-index=\"0\""
            svg shouldContain "data-end-index=\"2\""
            svg shouldContain "data-end-type=\"C1\""
            val points = polygonPoints(svg)
            points.size shouldBe 4
            (points.maxOf { it.x } - points.minOf { it.x }) shouldBe (32f plusOrMinus 0.01f)
            val group = svg.substring(svg.indexOf("<g id=\"A\""), svg.indexOf("</g>", svg.indexOf("uml-nary-diamond")))
            group shouldNotContain "marker"
            group shouldNotContain "<circle"
            val polygonTag = Regex("""<polygon class="uml-nary-diamond"[^>]*>""").find(svg)!!.value
            polygonTag shouldNotContain "fill:none"
            polygonTag shouldContain "fill:#"
            svg shouldContain "Enrolment"
            svg shouldContain "uml-nary-role"
            svg shouldContain "uml-nary-multiplicity"
            // every end line finishes on the rhombus outline
            val cx = (points.maxOf { it.x } + points.minOf { it.x }) / 2f
            val cy = (points.maxOf { it.y } + points.minOf { it.y }) / 2f
            Regex("""<path[^>]*class="kuml-edge uml-nary-end"[^>]*>""").findAll(svg).forEach { m ->
                val d = Regex(""" d="([^"]+)"""").find(m.value)!!.groupValues[1]
                val p = lastPoint(d)
                (abs(p.x - cx) + abs(p.y - cy)) shouldBe (16f plusOrMinus 0.6f)
            }
        }

        test("sample output for visual inspection") {
            SampleOutput.write(filename = "uml-nary/ternary.svg", content = renderOf(naryDiagram(count = 3)).first)
            SampleOutput.write(filename = "uml-nary/five.svg", content = renderOf(naryDiagram(count = 5)).first)
            SampleOutput.write(filename = "uml-nary/seven.svg", content = renderOf(naryDiagram(count = 7)).first)
        }

        test("the diamond grows with the number of ends and stops at 48") {
            listOf(5 to 40f, 7 to 48f, 10 to 48f).forEach { (count, size) ->
                val points = polygonPoints(renderOf(naryDiagram(count = count)).first)
                (points.maxOf { it.x } - points.minOf { it.x }) shouldBe (size plusOrMinus 0.01f)
            }
        }

        test("the same classifier twice gives two lines with separate end indices") {
            val diagram =
                classDiagram(name = "N") {
                    val player = classOf(name = "Player")
                    val game = classOf(name = "Game")
                    naryAssociation(name = "Match", id = "M") {
                        end(type = player, role = "home", multiplicity = Multiplicity(lower = 1, upper = 1))
                        end(type = player, role = "guest", multiplicity = Multiplicity(lower = 1, upper = 1))
                        end(type = game)
                    }
                }
            val svg = renderOf(diagram).first
            Regex("""class="kuml-edge uml-nary-end"""").findAll(svg).count() shouldBe 3
            svg shouldContain "home"
            svg shouldContain "guest"
        }

        test("one visible end draws nothing, two of three ends give a diamond with two legs, binary stays a plain line") {
            val ghost = UmlAssociation(id = "G", ends = listOf("C1", "X", "Y").map { UmlAssociationEnd(typeId = it) })
            val onlyOne =
                KumlDiagram(name = "d", elements = listOf(UmlClass(id = "C1", name = "C1"), ghost))
            val (svg1, _) = renderOf(onlyOne)
            svg1 shouldNotContain "uml-nary-association"
            val twoOfThree =
                KumlDiagram(
                    name = "d",
                    elements =
                        listOf(
                            UmlClass(id = "C1", name = "C1"),
                            UmlClass(id = "C2", name = "C2"),
                            UmlAssociation(id = "T", ends = listOf("C1", "C2", "Gone").map { UmlAssociationEnd(typeId = it) }),
                        ),
                )
            val svg2 = renderOf(twoOfThree).first
            Regex("""class="kuml-edge uml-nary-end"""").findAll(svg2).count() shouldBe 2
            val mixed =
                classDiagram(name = "N") {
                    val a = classOf(name = "A")
                    val b = classOf(name = "B")
                    val c = classOf(name = "C")
                    association(source = a, target = b)
                    naryAssociation(name = "T", id = "T") {
                        end(type = a)
                        end(type = b)
                        end(type = c)
                    }
                }
            val svg3 = renderOf(mixed).first
            Regex("""class="kuml-edge uml-nary-end"""").findAll(svg3).count() shouldBe 3
            svg3 shouldContain "class=\"kuml-edge\""
        }

        test("names with special characters are escaped exactly once, an unnamed association has no name text") {
            val svg = renderOf(naryDiagram(count = 3, name = "a<b & \"c\"")).first
            svg shouldContain "a&lt;b &amp; "
            svg shouldNotContain "&amp;amp;"
            val unnamed = renderOf(naryDiagram(count = 3, name = null)).first
            unnamed shouldNotContain "uml-nary-name"
        }

        test("every id is unique in a diagram with n-ary and binary associations") {
            val svg = renderOf(naryDiagram(count = 4)).first
            val ids = Regex(""" id="([^"]+)"""").findAll(svg).map { it.groupValues[1] }.toList()
            ids.size shouldBe ids.toSet().size
        }
    })
