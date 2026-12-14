package dev.kuml.io.svg.uml

import dev.kuml.core.dsl.activityDiagram
import dev.kuml.core.model.ActivityOrientation
import dev.kuml.core.model.DiagramType
import dev.kuml.core.model.KumlDiagram
import dev.kuml.core.model.KumlElement
import dev.kuml.core.model.layout.LayoutCodes
import dev.kuml.io.svg.KumlSvgRenderer
import dev.kuml.layout.bridge.UmlContentSizeProvider
import dev.kuml.layout.bridge.UmlLayoutBridge
import dev.kuml.layout.bridge.uml.UmlActivityFrameGeometry
import dev.kuml.layout.elk.ElkLayoutEngine
import dev.kuml.renderer.theme.core.PlainTheme
import dev.kuml.uml.UmlActivity
import dev.kuml.uml.UmlActivityEdge
import dev.kuml.uml.UmlActivityNode
import dev.kuml.uml.UmlActivityNodeKind
import dev.kuml.uml.UmlExpansionKind
import dev.kuml.uml.UmlExpansionNode
import dev.kuml.uml.UmlPinDirection
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.collections.shouldContain
import io.kotest.matchers.floats.plusOrMinus
import io.kotest.matchers.ints.shouldBeGreaterThan
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.string.shouldNotContain

/** UML 2.5.1 16.12: the expansion region frame, its expansion nodes and the edges on them. */
class UmlExpansionRegionSvgTest :
    FunSpec({
        fun diagram(
            mode: UmlExpansionKind,
            orientation: ActivityOrientation,
            name: String = "Check order lines",
        ): KumlDiagram =
            activityDiagram(name = "Check") {
                this.orientation = orientation
                lateinit var start: UmlActivityNode
                lateinit var region: UmlActivityNode
                lateinit var one: UmlActivityNode
                lateinit var two: UmlActivityNode
                lateinit var end: UmlActivityNode
                activity(name = "Check") {
                    start = initial()
                    region =
                        expansion(name = name, mode = mode, inputs = listOf("lines"), outputs = listOf("checked")) {
                            one = action("Check line")
                            two = action("Price line")
                        }
                    end = activityFinal()
                }
                edge(from = start, to = region, toPin = "lines")
                edge(from = region, to = one, fromPin = "lines")
                edge(from = one, to = two)
                edge(from = two, to = region, toPin = "checked")
                edge(from = region, to = end, fromPin = "checked")
            }

        fun render(d: KumlDiagram): String {
            val graph =
                UmlLayoutBridge.toLayoutGraph(
                    diagram = d,
                    sizeProvider = UmlContentSizeProvider(diagram = d, layoutDirection = UmlLayoutBridge.expansionFlowOf(d)),
                )
            val hints =
                dev.kuml.layout.LayoutHints.DEFAULT
                    .copy(direction = UmlLayoutBridge.expansionFlowOf(d))
            val layout = ElkLayoutEngine().layout(graph = graph, hints = hints)
            return KumlSvgRenderer.toSvg(diagram = d, layoutResult = layout, theme = PlainTheme())
        }

        fun rects(
            svg: String,
            cssClass: String,
        ): List<List<Float>> =
            svg.split("class=\"$cssClass\"").drop(1).map { part ->
                val r = Regex("""<rect x="([-\d.]+)" y="([-\d.]+)" width="([\d.]+)" height="([\d.]+)"""").find(part)!!
                r.groupValues.drop(1).map { it.toFloat() }
            }

        fun frame(svg: String): List<Float> {
            val tag = Regex("""<rect [^>]*class="kuml-expansion-region-box"""").find(svg)!!.value
            return listOf("x", "y", "width", "height").map {
                Regex(""" $it="([-\d.]+)"""").find(tag)!!.groupValues[1].toFloat()
            }
        }

        test("top to bottom: dashed frame, keyword, name and one cell row above and below") {
            val svg = render(diagram(mode = UmlExpansionKind.PARALLEL, orientation = ActivityOrientation.TOP_DOWN))
            svg shouldContain "class=\"kuml-expansion-region\""
            svg shouldContain "stroke-dasharray=\"6 4\""
            svg shouldContain "Check order lines"
            svg shouldContain "parallel"
            val f = frame(svg)
            val cells = rects(svg, "kuml-expansion-node")
            cells.size shouldBe 2
            for (c in cells) {
                c[2] shouldBe 30f
                c[3] shouldBe 10f
            }
            (cells.minOf { it[1] } + 5f) shouldBe (f[1] plusOrMinus 0.6f)
            (cells.maxOf { it[1] } + 5f) shouldBe ((f[1] + f[3]) plusOrMinus 0.6f)
            svg.indexOf("kuml-expansion-node") shouldBeGreaterThan svg.indexOf("kuml-structured-node-header")
        }

        test("left to right: the cell rows are upright on the left and right side") {
            val svg = render(diagram(mode = UmlExpansionKind.STREAM, orientation = ActivityOrientation.LEFT_RIGHT))
            svg shouldContain "stream"
            val f = frame(svg)
            val cells = rects(svg, "kuml-expansion-node")
            cells.size shouldBe 2
            for (c in cells) {
                c[2] shouldBe 10f
                c[3] shouldBe 30f
            }
            (cells.minOf { it[0] } + 5f) shouldBe (f[0] plusOrMinus 0.6f)
            (cells.maxOf { it[0] } + 5f) shouldBe ((f[0] + f[2]) plusOrMinus 0.6f)
        }

        test("the edges end at the cells, outside and inside the frame line") {
            val svg = render(diagram(mode = UmlExpansionKind.ITERATIVE, orientation = ActivityOrientation.TOP_DOWN))
            svg shouldContain "iterative"
            val f = frame(svg)
            val cells = rects(svg, "kuml-expansion-node").sortedBy { it[1] }
            val ys = mutableListOf<String>()
            val inX = cells[0][0] + 15f
            val outX = cells[1][0] + 15f
            // Each of the four anchor points (outside and inside for input and output) occurs in an edge path.
            for ((x, y) in listOf(inX to f[1] - 5f, inX to f[1] + 5f, outX to f[1] + f[3] - 5f, outX to f[1] + f[3] + 5f)) {
                val found =
                    Regex("""(?:[ML] ?|x[12]=")?([-\d.]+)[ ,]([-\d.]+)""").findAll(svg).any {
                        kotlin.math.abs(it.groupValues[1].toFloat() - x) < 0.6f && kotlin.math.abs(it.groupValues[2].toFloat() - y) < 0.6f
                    }
                if (!found) ys += "$x,$y"
            }
            ys shouldBe emptyList()
        }

        test("nested regions and a region without children have their frames and cells") {
            val d =
                activityDiagram(name = "N") {
                    activity(name = "N") {
                        expansion(name = "Outer", inputs = listOf("a")) {
                            expansion(name = "Inner", inputs = listOf("b")) { action("c") }
                        }
                        expansion(name = "Empty", inputs = listOf("x"), outputs = listOf("y")) {}
                    }
                }
            val svg = render(d)
            Regex("class=\"kuml-expansion-region-box\"").findAll(svg).count() shouldBe 3
            rects(svg, "kuml-expansion-node").size shouldBe 4
        }

        test("a region drawn flat because of depth reports the edge that cannot be snapped") {
            val depth = UmlActivityFrameGeometry.MAX_STRUCT_DEPTH + 1
            val regions =
                (1..depth).map { i ->
                    UmlActivityNode(
                        id = "r$i",
                        name = "r$i",
                        kind = UmlActivityNodeKind.ACTION,
                        isStructured = true,
                        parentNodeId = if (i == 1) null else "r${i - 1}",
                        expansionMode = UmlExpansionKind.PARALLEL,
                        expansionNodes = listOf(UmlExpansionNode(id = "r$i.in", name = "in", direction = UmlPinDirection.IN)),
                    )
                }
            val start = UmlActivityNode(id = "s", name = "s", kind = UmlActivityNodeKind.INITIAL)
            val edge = UmlActivityEdge(id = "e", sourceId = "s", targetId = "r$depth", targetPinId = "r$depth.in")
            val d =
                KumlDiagram(
                    name = "D",
                    type = DiagramType.ACTIVITY,
                    elements = listOf<KumlElement>(UmlActivity(id = "A", name = "A"), start, edge) + regions,
                )
            val graph = UmlLayoutBridge.toLayoutGraph(diagram = d, sizeProvider = UmlContentSizeProvider(diagram = d))
            val layout = ElkLayoutEngine().layout(graph = graph, hints = dev.kuml.layout.LayoutHints.DEFAULT)
            val fit =
                UmlActivityFrameGeometry.fitAuto(
                    layout = layout,
                    elements = d.elements,
                    padding = 0f,
                    frameInsetPx = 0f,
                    expansionSnapFlow = UmlLayoutBridge.expansionFlowOf(d),
                )
            fit!!.layout.warnings.map { it.code } shouldContain LayoutCodes.ACTIVITY_EXPANSION_EDGE_NOT_SNAPPED
        }

        test("a name with markup is escaped") {
            val svg = render(diagram(mode = UmlExpansionKind.PARALLEL, orientation = ActivityOrientation.TOP_DOWN, name = "a<b&c"))
            svg shouldContain "a&lt;b&amp;c"
            svg shouldNotContain "a<b&c"
        }
    })
