package dev.kuml.io.svg.uml

import dev.kuml.core.model.DiagramType
import dev.kuml.core.model.KumlDiagram
import dev.kuml.core.model.KumlElement
import dev.kuml.io.svg.KumlSvgRenderer
import dev.kuml.layout.EdgeId
import dev.kuml.layout.EdgeRoute
import dev.kuml.layout.LayoutEngineId
import dev.kuml.layout.LayoutHints
import dev.kuml.layout.LayoutResult
import dev.kuml.layout.NodeId
import dev.kuml.layout.NodeLayout
import dev.kuml.layout.Point
import dev.kuml.layout.Rect
import dev.kuml.layout.Size
import dev.kuml.layout.bridge.UmlContentSizeProvider
import dev.kuml.layout.bridge.UmlLayoutBridge
import dev.kuml.layout.elk.ElkLayoutEngine
import dev.kuml.renderer.theme.core.PlainTheme
import dev.kuml.uml.UmlActivity
import dev.kuml.uml.UmlActivityEdge
import dev.kuml.uml.UmlActivityNode
import dev.kuml.uml.UmlActivityNodeKind
import dev.kuml.uml.UmlInterruptibleRegion
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.string.shouldNotContain
import kotlin.math.abs

/** UML-0093: interruptible regions, structured nodes and the interrupting-edge bolt in the SVG output. */
class UmlActivityRegionSvgTest :
    FunSpec({
        fun node(
            id: String,
            parent: String? = null,
            structured: Boolean = false,
            regions: List<String> = emptyList(),
            name: String = id,
        ) = UmlActivityNode(
            id = id,
            name = name,
            kind = UmlActivityNodeKind.ACTION,
            isStructured = structured,
            parentNodeId = parent,
            regionIds = regions,
        )

        fun edge(
            a: String,
            b: String,
        ) = UmlActivityEdge(id = "$a-$b", sourceId = a, targetId = b)

        fun svg(elements: List<KumlElement>): String {
            val d = KumlDiagram(name = "D", type = DiagramType.ACTIVITY, elements = elements)
            val graph = UmlLayoutBridge.toLayoutGraph(diagram = d, sizeProvider = UmlContentSizeProvider(diagram = d))
            val layout = ElkLayoutEngine().layout(graph = graph, hints = LayoutHints.DEFAULT)
            return KumlSvgRenderer.toSvg(diagram = d, layoutResult = layout, theme = PlainTheme())
        }

        fun rectOf(
            svg: String,
            groupId: String,
        ): List<Float> {
            val g = svg.substringAfter("id=\"$groupId\"")
            val rect = Regex("""<rect x="([-\d.]+)" y="([-\d.]+)" width="([\d.]+)" height="([\d.]+)"""").find(g)!!
            return rect.groupValues.drop(1).map { it.toFloat() }
        }

        fun nodeRect(
            svg: String,
            id: String,
        ): List<Float> {
            val m = Regex("""<g id="$id" transform="translate\(([-\d.]+),([-\d.]+)\)"""").find(svg)!!
            val x = m.groupValues[1].toFloat()
            val y = m.groupValues[2].toFloat()
            // action boxes are 160 wide at least; take the rect inside the group
            val inner = svg.substring(m.range.last).substringBefore("</g>")
            val r = Regex("""<rect[^>]* width="([\d.]+)" height="([\d.]+)"""").find(inner)!!
            return listOf(x, y, r.groupValues[1].toFloat(), r.groupValues[2].toFloat())
        }

        fun inside(
            inner: List<Float>,
            outer: List<Float>,
        ) = inner[0] >= outer[0] - 0.5f &&
            inner[1] >= outer[1] - 0.5f &&
            inner[0] + inner[2] <= outer[0] + outer[2] + 0.5f &&
            inner[1] + inner[3] <= outer[1] + outer[3] + 0.5f

        val region = UmlInterruptibleRegion(id = "A.region.R", name = "Interruptible R", interruptingEdgeIds = listOf("c2-out"))
        val fig =
            listOf<KumlElement>(
                UmlActivity(id = "A", name = "A", regions = listOf(region)),
                node("s", structured = true, name = "Process order"),
                node("c1", parent = "s"),
                node("c2", parent = "s", regions = listOf("A.region.R")),
                node("c3", parent = "s", regions = listOf("A.region.R")),
                node("out"),
                edge("c1", "c2"),
                edge("c2", "c3"),
                edge("c2", "out"),
                edge("c3", "c1").copy(id = "c3-out", targetId = "out"),
            ).let { it }

        test("the region is a dashed rounded rectangle with its name, the structured node a frame with header") {
            val out = svg(fig)
            out shouldContain "class=\"kuml-activity-region\""
            out shouldContain "stroke-dasharray=\"6 4\""
            out shouldContain "rx=\"10\""
            out shouldContain "Interruptible R"
            out shouldContain "class=\"kuml-structured-node\""
            out shouldContain "«structured»"
            out shouldContain "Process order"
            // the structured node is not drawn a second time as an action
            out shouldNotContain "<g id=\"s\" transform="
        }

        test("the children lie inside the frame of the structured node, the region inside it as well") {
            val out = svg(fig)
            val frame = rectOf(out, "umlStructuredNode:s")
            inside(nodeRect(out, "c1"), frame) shouldBe true
            inside(nodeRect(out, "c2"), frame) shouldBe true
            val reg = rectOf(out, "umlActivityRegion:A.region.R")
            inside(nodeRect(out, "c2"), reg) shouldBe true
            inside(nodeRect(out, "c3"), reg) shouldBe true
            inside(reg, frame) shouldBe true
        }

        test("the bolt is not rotated and sits on the region border") {
            val out = svg(fig)
            out shouldContain "class=\"kuml-interrupt-bolt\""
            val g = out.substringAfter("id=\"umlInterruptBolt:c2-out\"")
            val m = Regex("""transform="translate\(([-\d.]+),([-\d.]+)\)"""").find(g)!!
            val cx = m.groupValues[1].toFloat() + 5f
            val cy = m.groupValues[2].toFloat() + 8f
            g.substringBefore("</g>") shouldNotContain "rotate"
            val reg = rectOf(out, "umlActivityRegion:A.region.R")
            val onV = (abs(cx - reg[0]) < 1.5f || abs(cx - (reg[0] + reg[2])) < 1.5f) && cy >= reg[1] - 1.5f && cy <= reg[1] + reg[3] + 1.5f
            val onH = (abs(cy - reg[1]) < 1.5f || abs(cy - (reg[1] + reg[3])) < 1.5f) && cx >= reg[0] - 1.5f && cx <= reg[0] + reg[2] + 1.5f
            (onV || onH) shouldBe true
        }

        /** A region around `c`, with vertical edges at the given x positions through its name band. */
        fun regionSvg(vararg edgeX: Float): String {
            val elements =
                listOf<KumlElement>(
                    UmlActivity(id = "A", name = "A", regions = listOf(UmlInterruptibleRegion(id = "A.region.R", name = "Guarded"))),
                    node("a"),
                    node("c", regions = listOf("A.region.R")),
                ) + edgeX.indices.map { UmlActivityEdge(id = "e$it", sourceId = "a", targetId = "c") }

            fun box(y: Float) = NodeLayout(bounds = Rect(origin = Point(x = 40f, y = y), size = Size(width = 160f, height = 60f)))
            val layout =
                LayoutResult(
                    engineId = LayoutEngineId("test"),
                    seed = 1L,
                    canvas = Size(width = 300f, height = 500f),
                    nodes = mapOf(NodeId("a") to box(40f), NodeId("c") to box(320f)),
                    edges =
                        edgeX.withIndex().associate { (i, x) ->
                            EdgeId("e$i") to EdgeRoute.Direct(source = Point(x = x, y = 100f), target = Point(x = x, y = 320f))
                        },
                    groups = emptyMap(),
                )
            val d = KumlDiagram(name = "D", type = DiagramType.ACTIVITY, elements = elements)
            return KumlSvgRenderer.toSvg(diagram = d, layoutResult = layout, theme = PlainTheme())
        }

        fun nameGroup(svg: String) = svg.substringAfter("id=\"umlActivityRegionName:A.region.R\"").substringBefore("</g>")

        test("the region name stays left and carries no new markup while no edge crosses it") {
            val out = nameGroup(regionSvg(120f))
            out shouldNotContain "text-anchor"
            out shouldNotContain "kuml-activity-region-name-bg"
        }

        test("the region name moves to the right end when an edge crosses it on the left") {
            val out = nameGroup(regionSvg(60f))
            out shouldContain "text-anchor=\"end\""
            out shouldNotContain "kuml-activity-region-name-bg"
        }

        test("the region name gets a filled box when edges cross both ends") {
            val out = nameGroup(regionSvg(60f, 180f))
            out shouldContain "kuml-activity-region-name-bg"
            out shouldNotContain "text-anchor"
        }

        test("names with markup characters are escaped once") {
            val out =
                svg(
                    listOf(
                        UmlActivity(id = "A", name = "A", regions = listOf(UmlInterruptibleRegion(id = "A.region.X", name = "<b>&\"'"))),
                        node("s", structured = true, name = "<script>x</script>"),
                        node("c", parent = "s", regions = listOf("A.region.X")),
                    ),
                )
            out shouldContain "&lt;b&gt;&amp;"
            out shouldContain "&lt;script&gt;"
            out shouldNotContain "<script>"
            out shouldNotContain "&amp;amp;"
            out shouldNotContain "&amp;lt;"
        }

        test("a diagram without regions and structured nodes carries none of the new markup") {
            val out = svg(listOf(UmlActivity(id = "A", name = "A"), node("a"), node("b"), edge("a", "b")))
            for (marker in listOf(
                "kuml-activity-region",
                "kuml-structured-node",
                "kuml-interrupt-bolt",
                "umlStructuredNode",
                "umlActivityRegion",
            )) {
                out shouldNotContain marker
            }
        }

        test("fields that name nothing real change nothing (parent that is not structured, unknown region)") {
            val plain = listOf(UmlActivity(id = "A", name = "A"), node("a"), node("b"), edge("a", "b"))
            val inert =
                listOf(
                    UmlActivity(id = "A", name = "A"),
                    node("a", regions = listOf("A.region.nowhere")),
                    node("b", parent = "a"),
                    edge("a", "b"),
                )
            svg(inert) shouldBe svg(plain)
        }
    })
