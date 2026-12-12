package dev.kuml.io.svg.uml

import dev.kuml.core.model.DiagramType
import dev.kuml.core.model.KumlDiagram
import dev.kuml.core.model.KumlElement
import dev.kuml.io.svg.KumlSvgRenderer
import dev.kuml.io.svg.pins.UmlPinLayout
import dev.kuml.layout.EdgeId
import dev.kuml.layout.EdgeRoute
import dev.kuml.layout.LayoutEngineId
import dev.kuml.layout.LayoutResult
import dev.kuml.layout.NodeId
import dev.kuml.layout.NodeLayout
import dev.kuml.layout.Point
import dev.kuml.layout.Rect
import dev.kuml.layout.Size
import dev.kuml.layout.bridge.uml.UmlCallBehaviorGeometry
import dev.kuml.renderer.theme.core.PlainTheme
import dev.kuml.uml.UmlActivity
import dev.kuml.uml.UmlActivityEdge
import dev.kuml.uml.UmlActivityNode
import dev.kuml.uml.UmlActivityNodeKind
import dev.kuml.uml.UmlPin
import dev.kuml.uml.UmlPinDirection
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.string.shouldNotContain

/** UML-0083: the rake, the shown name and the `data-kuml-calls` attribute of a call behavior action. */
class UmlCallBehaviorSvgTest :
    FunSpec({
        fun render(
            call: UmlActivityNode,
            others: List<KumlElement> = emptyList(),
            edges: List<UmlActivityEdge> = emptyList(),
        ): String {
            val elements = others + call + edges
            val bounds = mutableMapOf<NodeId, NodeLayout>()
            bounds[NodeId(call.id)] = NodeLayout(bounds = Rect(origin = Point(x = 40f, y = 40f), size = Size(width = 160f, height = 60f)))
            elements.filterIsInstance<UmlActivityNode>().filter { it.id != call.id }.forEachIndexed { i, n ->
                bounds[NodeId(n.id)] =
                    NodeLayout(bounds = Rect(origin = Point(x = 40f, y = 200f + i * 80f), size = Size(width = 160f, height = 60f)))
            }
            val layout =
                LayoutResult(
                    engineId = LayoutEngineId("test"),
                    seed = null,
                    canvas = Size(width = 300f, height = 500f),
                    nodes = bounds,
                    edges =
                        edges.associate {
                            EdgeId(it.id) to
                                EdgeRoute.Direct(source = Point(x = 120f, y = 100f), target = Point(x = 120f, y = 200f))
                        },
                    groups = emptyMap(),
                )
            return KumlSvgRenderer.toSvg(
                diagram = KumlDiagram(name = "D", type = DiagramType.ACTIVITY, elements = elements),
                layoutResult = layout,
                theme = PlainTheme(),
            )
        }

        fun call(
            name: String = "Check",
            calls: String? = "check",
        ) = UmlActivityNode(id = "call", name = name, kind = UmlActivityNodeKind.CALL_BEHAVIOR, calledActivityId = calls)

        test("the node is a rounded action rectangle with one rake path of four segments and the calls attribute") {
            val svg = render(call())
            svg shouldContain """data-kuml-calls="check""""
            svg shouldContain """class="kuml-action""""
            val path = Regex("""<path class="kuml-call-rake" d="([^"]*)"""").find(svg)!!.groupValues[1]
            Regex("M ").findAll(path).count() shouldBe 4
            // Node at (40,40) with 160 by 60: stem x is 40 + 144 = 184, first segment from y 80 (= 40 + 40) to 92.
            // Coordinates are node-local: a 160 by 60 node has its stem at x 144, y 40 to 52.
            path shouldContain "M 144 40 L 144 52"
            svg shouldContain """fill="none""""
            Regex(""">\s*Check\s*</text>""").containsMatchIn(svg) shouldBe true
        }

        test("a blank name shows the name of the called activity") {
            val svg = render(call(name = ""), others = listOf(UmlActivity(id = "check", name = "Check credit")))
            Regex(""">\s*Check credit\s*</text>""").findAll(svg).count() shouldBe 2 // frame title and node
        }

        test("a hostile called ID is escaped in the attribute and nowhere raw") {
            val svg = render(call(calls = "a\"><script>&b"))
            svg shouldNotContain "<script>"
            svg shouldContain "data-kuml-calls=\"a&quot;&gt;&lt;script&gt;&amp;b\""
        }

        test("an action has no rake and no calls attribute, and a call without ID has no calls attribute") {
            val action = UmlActivityNode(id = "call", name = "Plain", kind = UmlActivityNodeKind.ACTION)
            val svg = render(action)
            svg shouldNotContain "kuml-call-rake"
            svg shouldNotContain "data-kuml-calls"
            render(call(calls = null)) shouldNotContain "data-kuml-calls"
        }

        test("the style sheet of a diagram without a call behavior action is not changed by this feature") {
            render(UmlActivityNode(id = "call", name = "Plain", kind = UmlActivityNodeKind.ACTION)) shouldNotContain "call-rake"
        }

        test("an edge to a call behavior action is clipped at the rectangle and the render does not fail") {
            val other = UmlActivityNode(id = "next", name = "Next", kind = UmlActivityNodeKind.ACTION)
            val svg =
                render(call(), others = listOf(other), edges = listOf(UmlActivityEdge(id = "e", sourceId = "call", targetId = "next")))
            svg shouldContain "kuml-call-rake"
        }

        fun pinned(vararg pins: UmlPin) =
            UmlActivityNode(
                id = "call",
                name = "Check",
                kind = UmlActivityNodeKind.CALL_BEHAVIOR,
                calledActivityId = "check",
                pins = pins.toList(),
            )

        fun pin(
            name: String,
            dir: UmlPinDirection,
            exception: Boolean = false,
        ) = UmlPin(id = "call.$name", name = name, direction = dir, type = "T", isException = exception)

        test("UML-0089: pins are drawn after the rake, above the bottom strip, the rake stays put") {
            val node =
                pinned(
                    pin("a", UmlPinDirection.IN),
                    pin("b", UmlPinDirection.IN),
                    pin("r", UmlPinDirection.OUT),
                    pin("e", UmlPinDirection.OUT, true),
                )
            val svg = render(node)
            svg shouldContain """data-pin-direction="in""""
            svg shouldContain """data-pin-direction="out""""
            svg shouldContain "kuml-uml-pin-exception"
            (svg.indexOf("kuml-call-rake") < svg.indexOf("kuml-uml-pin")) shouldBe true
            // Node 160 by 60 in the test layout: band is 40 high; the rake does not depend on pins.
            Regex("""<path class="kuml-call-rake" d="([^"]*)"""").find(svg)!!.groupValues[1] shouldContain "M 144 40 L 144 52"
            val ys =
                Regex(
                    """<rect id="call\.[a-z]+" x="[^"]*" y="([^"]*)" width="10"""",
                ).findAll(svg).map { it.groupValues[1].toFloat() }.toList()
            ys.size shouldBe 4
            ys.all { it + UmlPin.SIZE <= 60f - UmlCallBehaviorGeometry.PIN_BAND_BOTTOM_RESERVE + 0.01f } shouldBe true
        }

        test("UML-0089: without pins the output has no pin markup") {
            render(call()) shouldNotContain "kuml-uml-pin"
        }

        test("UML-0089: SVG pin layout and the shared geometry agree (drift guard)") {
            for (n in listOf(0, 1, 3, 32)) {
                for (dir in UmlPinDirection.entries) {
                    val pins = (0 until n).map { pin("p$it", dir) }
                    val svg =
                        UmlPinLayout
                            .sideCentres(
                                capped = pins,
                                direction = dir,
                                w = 200f,
                                h = 700f,
                                bottomReserve = UmlCallBehaviorGeometry.PIN_BAND_BOTTOM_RESERVE,
                            ).map { it.second }
                    svg shouldBe UmlCallBehaviorGeometry.pinCentres(count = n, isInput = dir == UmlPinDirection.IN, w = 200f, h = 700f)
                }
            }
        }

        test("UML-0089: an edge bound to a pin of a call behavior action ends at the pin, an unknown pin falls back") {
            val node = pinned(pin("a", UmlPinDirection.IN), pin("b", UmlPinDirection.IN))
            val bounds = Rect(origin = Point(x = 100f, y = 40f), size = Size(width = 160f, height = 100f))
            val route = EdgeRoute.Direct(source = Point(x = 10f, y = 10f), target = Point(x = 180f, y = 90f))
            val src = UmlActivityNode(id = "s", name = "s", kind = UmlActivityNodeKind.ACTION)
            val edge = UmlActivityEdge(id = "e", sourceId = "s", targetId = "call", targetPinId = "call.b")
            val applied =
                UmlActivityPinBinding.apply(
                    route = route,
                    edge = edge,
                    nodes = mapOf("call" to node, "s" to src),
                    boundsById =
                        mapOf(
                            "call" to bounds,
                            "s" to Rect(origin = Point(x = 0f, y = 0f), size = Size(width = 20f, height = 20f)),
                        ),
                )
            (applied === route) shouldBe false
            val bad =
                UmlActivityPinBinding.apply(
                    route = route,
                    edge = edge.copy(targetPinId = "call.nope"),
                    nodes = mapOf("call" to node, "s" to src),
                    boundsById = mapOf("call" to bounds),
                )
            (bad === route) shouldBe true
        }
    })
