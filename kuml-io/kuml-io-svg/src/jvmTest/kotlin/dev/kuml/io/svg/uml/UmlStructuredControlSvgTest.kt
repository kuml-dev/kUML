package dev.kuml.io.svg.uml

import dev.kuml.core.dsl.activityDiagram
import dev.kuml.core.model.ActivityDiagramConfig
import dev.kuml.core.model.ActivityOrientation
import dev.kuml.core.model.KumlDiagram
import dev.kuml.io.svg.KumlSvgRenderer
import dev.kuml.io.svg.SampleOutput
import dev.kuml.layout.LayoutDirection
import dev.kuml.layout.LayoutHints
import dev.kuml.layout.bridge.UmlContentSizeProvider
import dev.kuml.layout.bridge.UmlLayoutBridge
import dev.kuml.layout.bridge.uml.UmlStructuredControlGeometry
import dev.kuml.layout.elk.ElkLayoutEngine
import dev.kuml.renderer.theme.core.PlainTheme
import dev.kuml.uml.UmlActivityNode
import io.kotest.assertions.withClue
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.comparables.shouldBeGreaterThanOrEqualTo
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.string.shouldNotContain
import javax.xml.parsers.DocumentBuilderFactory
import kotlin.math.pow

/** Wave D7: conditional, loop and sequence nodes in SVG through DSL, layout bridge, ELK and renderer (structure and measurements). */
class UmlStructuredControlSvgTest :
    FunSpec({
        data class Built(
            val diagram: KumlDiagram,
            val sequence: UmlActivityNode,
        )

        fun build(clauses: Int = 2): Built {
            lateinit var seq: UmlActivityNode
            val d =
                activityDiagram(name = "Control") {
                    lateinit var start: UmlActivityNode
                    activity(name = "Fulfil") {
                        start = initial()
                        seq =
                            sequence(name = "Steps") {
                                conditional(name = "Choose", assured = true) {
                                    var previous: dev.kuml.uml.UmlClause? = null
                                    repeat(clauses) { i ->
                                        clause {
                                            var t: UmlActivityNode? = null
                                            test { t = action(name = "Check $i") { outputPin(name = "ok", type = "Boolean") } }
                                            body { action("Do $i") }
                                            decider(t!!.pins.single())
                                        }
                                    }
                                }
                                loop(name = "Repeat", testedFirst = true) {
                                    loopVariable(name = "n", type = "Integer")
                                    var t: UmlActivityNode? = null
                                    test { t = action(name = "More?") { outputPin(name = "ok", type = "Boolean") } }
                                    body { action("Step") }
                                    decider(t!!.pins.single())
                                }
                                action("Done")
                            }
                    }
                    edge(from = start, to = seq)
                }
            return Built(d, seq)
        }

        fun render(
            source: KumlDiagram,
            direction: LayoutDirection = LayoutDirection.TopToBottom,
        ): String {
            val d =
                if (direction == LayoutDirection.LeftToRight) {
                    source.copy(config = ActivityDiagramConfig(orientation = ActivityOrientation.LEFT_RIGHT))
                } else {
                    source
                }
            val graph = UmlLayoutBridge.toLayoutGraph(diagram = d, sizeProvider = UmlContentSizeProvider(diagram = d))
            val layout =
                ElkLayoutEngine().layout(
                    graph = graph,
                    hints = LayoutHints.DEFAULT.copy(direction = UmlLayoutBridge.expansionFlowOf(d)),
                )
            return KumlSvgRenderer.toSvg(diagram = d, layoutResult = layout, theme = PlainTheme())
        }

        fun luminance(hex: String): Double {
            fun ch(i: Int): Double {
                val v = hex.substring(1 + 2 * i, 3 + 2 * i).toInt(16) / 255.0
                return if (v <= 0.03928) v / 12.92 else ((v + 0.055) / 1.055).pow(2.4)
            }
            return 0.2126 * ch(0) + 0.7152 * ch(1) + 0.0722 * ch(2)
        }

        fun frameWidth(
            svg: String,
            name: String,
        ): Double {
            val start = svg.indexOf("<g id=\"umlStructuredNode:$name\"")
            check(start >= 0) { "no frame for $name" }
            val rect = Regex("<rect x=\"[^\"]+\" y=\"[^\"]+\" width=\"([0-9.]+)\"").find(svg, start)!!
            return rect.groupValues[1].toDouble()
        }

        test("the frames carry their keyword and flags, and the SVG is well-formed XML") {
            val svg = render(build().diagram)
            svg shouldContain "«sequence»"
            svg shouldContain "«conditional» {assured}"
            svg shouldContain "«loop» {test first}"
            svg shouldNotContain "«structured»"
            DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(svg.byteInputStream())
            SampleOutput.write(filename = "uml-structured-control/structured-control-tb.svg", content = svg)
        }

        test("section labels are #555555 italics with a title, and the contrast on white is at least 4.5") {
            val svg = render(build().diagram)
            svg shouldContain "[1] test"
            svg shouldContain "[2] body"
            svg shouldContain "Clause 1, test"
            Regex("kuml-control-section-label\" fill=\"#555555\"").findAll(svg).count() shouldBeGreaterThanOrEqualTo 4
            val ratio = (luminance("#FFFFFF") + 0.05) / (luminance("#555555") + 0.05)
            withClue("contrast $ratio") { (ratio >= 4.5) shouldBe true }
        }

        test("section and clause dividers are solid hairlines: no stroke-dasharray outside the style sheet") {
            val svg = render(build().diagram)
            val body = svg.substring(svg.indexOf("</defs>"))
            body shouldNotContain "stroke-dasharray"
            Regex("<line class=\"kuml-control-section-divider\"").findAll(body).count() shouldBeGreaterThanOrEqualTo 3
        }

        test("the badges follow executableNodeIds") {
            val built = build()
            val svg = render(built.diagram)
            val names =
                built.diagram.elements
                    .filterIsInstance<UmlActivityNode>()
                    .associate { it.id to it.name }
            val expected = built.sequence.executableNodeIds.mapIndexed { i, id -> (i + 1) to names.getValue(id) }
            val found =
                Regex("data-kuml-child=\"([^\"]*)\" data-kuml-ordinal=\"(\\d+)\"")
                    .findAll(svg)
                    .map { it.groupValues[2].toInt() to it.groupValues[1] }
                    .toList()
            found shouldBe expected
            svg shouldContain "Step 1 of 3"
        }

        test("a decider pin is a diamond and a loop variable output pin is not drawn") {
            val svg = render(build().diagram)
            svg shouldContain "kuml-decider-pin"
            svg shouldNotContain "n.var"
        }

        test("left to right with three clauses: vertical dividers, a header line of at most 480 and one column per section") {
            val built = build(clauses = 3)
            val svg = render(built.diagram, LayoutDirection.LeftToRight)
            SampleOutput.write(filename = "uml-structured-control/structured-control-lr.svg", content = svg)
            val choose =
                built.diagram.elements
                    .filterIsInstance<UmlActivityNode>()
                    .first { it.name == "Choose" }
            val headerWidth = UmlStructuredControlGeometry.headerKeyword(choose).length * 6.5
            withClue("header line width $headerWidth") { (headerWidth <= 480.0) shouldBe true }
            // Five dividers between the six sections of the three clauses; vertical means x1 == x2.
            val vertical =
                Regex("<line class=\"kuml-control-section-divider\" x1=\"([0-9.]+)\" y1=\"[0-9.]+\" x2=\"([0-9.]+)\"")
                    .findAll(svg)
                    .count { it.groupValues[1] == it.groupValues[2] }
            vertical shouldBeGreaterThanOrEqualTo 5
            svg shouldContain "[3] test"
            frameWidth(svg, "Choose") shouldBeGreaterThanOrEqualTo 480.0
        }

        test("no two section labels sit at the same position") {
            val svg = render(build(clauses = 3).diagram)
            val positions =
                Regex("kuml-control-section-label\" fill=\"#555555\" x=\"([0-9.]+)\" y=\"([0-9.]+)\"")
                    .findAll(svg)
                    .map { it.groupValues[1] to it.groupValues[2] }
                    .toList()
            positions.size shouldBeGreaterThanOrEqualTo 6
            positions.toSet().size shouldBe positions.size
        }
    })
