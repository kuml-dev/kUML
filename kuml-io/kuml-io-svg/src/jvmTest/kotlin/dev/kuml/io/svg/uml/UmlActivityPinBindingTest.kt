package dev.kuml.io.svg.uml

import dev.kuml.core.model.DiagramType
import dev.kuml.core.model.KumlDiagram
import dev.kuml.io.svg.KumlSvgRenderer
import dev.kuml.io.svg.SampleOutput
import dev.kuml.io.svg.sysml2.Sysml2PinRouting
import dev.kuml.layout.EdgeId
import dev.kuml.layout.EdgeRoute
import dev.kuml.layout.LayoutEngineId
import dev.kuml.layout.LayoutResult
import dev.kuml.layout.NodeId
import dev.kuml.layout.NodeLayout
import dev.kuml.layout.Point
import dev.kuml.layout.Rect
import dev.kuml.layout.Size
import dev.kuml.renderer.theme.core.PlainTheme
import dev.kuml.uml.UmlActivityEdge
import dev.kuml.uml.UmlActivityNode
import dev.kuml.uml.UmlActivityNodeKind
import dev.kuml.uml.UmlPin
import dev.kuml.uml.UmlPinDirection
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.floats.plusOrMinus
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.string.shouldNotContain
import io.kotest.matchers.types.shouldBeSameInstanceAs

/** UML-0075: edges end on the outer border of the bound pin square; everything else is unchanged. */
class UmlActivityPinBindingTest :
    FunSpec({
        fun pins(
            node: String,
            direction: UmlPinDirection,
            vararg names: String,
        ) = names.map { UmlPin(id = "$node.$it", name = it, direction = direction) }

        fun action(
            id: String,
            pins: List<UmlPin>,
            kind: UmlActivityNodeKind = UmlActivityNodeKind.ACTION,
        ) = UmlActivityNode(id = id, name = id, kind = kind, pins = pins)

        fun rect(
            x: Float,
            y: Float,
        ) = Rect(origin = Point(x = x, y = y), size = Size(width = 120f, height = 60f))

        val a = action("a", pins("a", UmlPinDirection.OUT, "r1", "r2", "r3") + pins("a", UmlPinDirection.IN, "i1"))
        val b = action("b", pins("b", UmlPinDirection.IN, "i1", "i2", "i3"))
        val nodes = mapOf("a" to a, "b" to b)
        val bounds = mapOf("a" to rect(50f, 40f), "b" to rect(300f, 40f))
        val route = EdgeRoute.Direct(source = Point(x = 170f, y = 60f), target = Point(x = 300f, y = 80f))

        fun edge(
            from: String? = "a.r2",
            to: String? = "b.i2",
        ) = UmlActivityEdge(id = "e", sourceId = "a", targetId = "b", sourcePinId = from, targetPinId = to)

        fun bind(
            e: UmlActivityEdge,
            r: EdgeRoute = route,
            n: Map<String, UmlActivityNode> = nodes,
            bd: Map<String, Rect> = bounds,
        ) = UmlActivityPinBinding.apply(route = r, edge = e, nodes = n, boundsById = bd)

        test("end points sit on the outer border of the second of three pins: output right, input left") {
            val r = bind(edge())
            // centres of three pins on a 60 px high box: y = 13, 30, 47; the second is at y = 40 + 30
            r.source.x shouldBe (175f plusOrMinus 0.01f)
            r.source.y shouldBe (70f plusOrMinus 0.01f)
            r.target.x shouldBe (295f plusOrMinus 0.01f)
            r.target.y shouldBe (70f plusOrMinus 0.01f)
        }

        test("only the source bound: the target end is byte-equal to the incoming one") {
            val r = bind(edge(to = null))
            r.source.x shouldBe (175f plusOrMinus 0.01f)
            r.target shouldBe route.target
        }

        test("an edge without pins returns the same route instance") {
            bind(edge(from = null, to = null)) shouldBeSameInstanceAs route
        }

        test("unresolvable bindings fall back to the unchanged route") {
            bind(edge(from = "a.nope", to = "b.nope")) shouldBeSameInstanceAs route
            bind(edge(from = "a.i1", to = "b.i1").copy(sourcePinId = "a.i1", targetPinId = "a.r1")) shouldBeSameInstanceAs route
            bind(edge(to = null), n = nodes + ("a" to action("a", a.pins, UmlActivityNodeKind.OBJECT))) shouldBeSameInstanceAs route
            bind(edge(), n = emptyMap()) shouldBeSameInstanceAs route
            bind(edge(), bd = emptyMap()) shouldBeSameInstanceAs route
        }

        test("a pin beyond the cap falls back silently") {
            val many = action("a", (1..40).map { UmlPin(id = "a.p$it", name = "p$it", direction = UmlPinDirection.OUT) })
            bind(edge(from = "a.p40", to = null), n = nodes + ("a" to many)) shouldBeSameInstanceAs route
        }

        test("a flow that goes backwards (target left of source) is axis parallel") {
            val back = EdgeRoute.Direct(source = Point(x = 420f, y = 60f), target = Point(x = 170f, y = 90f))
            val swapped = mapOf("a" to rect(300f, 40f), "b" to rect(50f, 40f))
            val r = bind(edge(), r = back, bd = swapped)
            Sysml2PinRouting.isOrthogonal(r) shouldBe true
            r.source.x shouldBe (425f plusOrMinus 0.01f)
            r.target.x shouldBe (45f plusOrMinus 0.01f)
        }

        context("full render") {
            fun render(
                edges: List<UmlActivityEdge>,
                nodeList: List<UmlActivityNode> = listOf(a, b),
                name: String = "Pins",
            ): String {
                val diagram = KumlDiagram(name = name, type = DiagramType.ACTIVITY, elements = nodeList + edges)
                val layout =
                    LayoutResult(
                        engineId = LayoutEngineId("test"),
                        seed = null,
                        canvas = Size(width = 520f, height = 160f),
                        nodes = nodeList.associate { NodeId(it.id) to NodeLayout(bounds = bounds.getValue(it.id)) },
                        edges = edges.associate { EdgeId(it.id) to route },
                        groups = emptyMap(),
                    )
                return KumlSvgRenderer.toSvg(diagram = diagram, layoutResult = layout, theme = PlainTheme())
            }

            fun pathOf(svg: String): String = Regex("""<(?:path|line|polyline)[^>]*class="kuml-edge"[^>]*>""").find(svg)!!.value

            test("a bound edge carries the pin attributes and starts at the pin border") {
                val svg = render(listOf(edge()))
                val path = pathOf(svg)
                path shouldContain "data-source-pin=\"a.r2\""
                path shouldContain "data-target-pin=\"b.i2\""
                // padding 16 + box x 50 + width 120 + half pin 5
                path shouldContain "x1=\"191\" y1=\"86\" x2=\"311\" y2=\"86\""
                path shouldNotContain "kuml-edge-dashed"
                SampleOutput.write(filename = "uml/activity-edge-pin-binding.svg", content = svg)
            }

            test("an unbound edge between actions with pins stays at the box border and has no pin attributes") {
                val path = pathOf(render(listOf(edge(from = null, to = null))))
                path shouldNotContain "data-source-pin"
                path shouldNotContain "data-target-pin"
                path shouldContain "x1=\"186"
            }

            test("pin IDs with special characters are escaped once in the attributes") {
                val tricky = action("a", listOf(UmlPin(id = "a.x\"<y", name = "x\"<y", direction = UmlPinDirection.OUT)))
                val svg = render(listOf(edge(from = "a.x\"<y", to = null)), nodeList = listOf(tricky, b))
                val path = pathOf(svg)
                path shouldNotContain "\"<y"
                path shouldContain "data-source-pin=\"a.x&quot;&lt;y\""
            }

            test("two edges between the same pins end in the same point") {
                val svg = render(listOf(edge(), edge().copy(id = "e2")))
                val paths = Regex("""<(?:path|line)[^>]*class="kuml-edge"[^>]*>""").findAll(svg).map { it.value }.toList()
                paths.size shouldBe 2
                paths[0].substringBefore(" class=") shouldBe paths[1].substringBefore(" class=")
            }
        }
    })
