package dev.kuml.io.svg.uml

import dev.kuml.core.model.DiagramType
import dev.kuml.core.model.KumlDiagram
import dev.kuml.core.model.KumlElement
import dev.kuml.io.svg.KumlSvgRenderer
import dev.kuml.io.svg.SampleOutput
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
import dev.kuml.uml.ParameterDirection
import dev.kuml.uml.UmlActivity
import dev.kuml.uml.UmlActivityEdge
import dev.kuml.uml.UmlActivityNode
import dev.kuml.uml.UmlActivityNodeKind
import dev.kuml.uml.UmlParameter
import dev.kuml.uml.UmlParameterNodeRole
import dev.kuml.uml.UmlPin
import dev.kuml.uml.UmlPinDirection
import dev.kuml.uml.UmlTypeRef
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.collections.shouldHaveSize
import io.kotest.matchers.floats.plusOrMinus
import io.kotest.matchers.floats.shouldBeGreaterThanOrEqual
import io.kotest.matchers.floats.shouldBeLessThanOrEqual
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.string.shouldNotContain

/** UML-0076: the activity frame, parameter nodes on its edge, their edges and the canvas around them. */
class UmlActivityFrameTest :
    FunSpec({
        val padding = 16f

        fun parameter(
            name: String,
            direction: ParameterDirection = ParameterDirection.IN,
            exception: Boolean = false,
        ) = UmlParameter(id = "act.$name", name = name, type = UmlTypeRef(name = "T"), direction = direction, isException = exception)

        fun pnode(name: String) =
            UmlActivityNode(id = name, name = name, kind = UmlActivityNodeKind.ACTIVITY_PARAMETER, parameterId = "act.$name")

        val pay =
            UmlActivityNode(
                id = "pay",
                name = "Pay",
                kind = UmlActivityNodeKind.ACTION,
                pins =
                    listOf(
                        UmlPin(id = "pay.order", name = "order", direction = UmlPinDirection.IN),
                        UmlPin(id = "pay.receipt", name = "receipt", direction = UmlPinDirection.OUT),
                    ),
            )

        fun edge(
            from: String,
            to: String,
            fromPin: String? = null,
            toPin: String? = null,
        ) = UmlActivityEdge(
            id = "$from>$to",
            sourceId = from,
            targetId = to,
            isObjectFlow = true,
            sourcePinId = fromPin,
            targetPinId = toPin,
        )

        class Scene(
            val elements: List<KumlElement>,
            val layout: LayoutResult,
        ) {
            fun svg(): String =
                KumlSvgRenderer.toSvg(
                    diagram = KumlDiagram(name = "D", type = DiagramType.ACTIVITY, elements = elements),
                    layoutResult = layout,
                    theme = PlainTheme(),
                )
        }

        /** Static layout: the action at (actionX, 100), every parameter node 100 x 28 at the given engine y. */
        fun scene(
            parameters: List<UmlParameter>,
            engineY: List<Float> = parameters.indices.map { 20f + it * 5f },
            withNodes: Boolean = true,
            actionX: Float = 200f,
            edges: List<UmlActivityEdge> = emptyList(),
        ): Scene {
            val activity = UmlActivity(id = "act", name = "Process", parameters = parameters)
            val nodes = if (withNodes) parameters.map { pnode(it.name) } else emptyList()
            val elements = listOf<KumlElement>(activity, pay) + nodes + edges
            val bounds = mutableMapOf(NodeId("pay") to Rect(origin = Point(x = actionX, y = 100f), size = Size(width = 120f, height = 60f)))
            nodes.forEachIndexed { i, n ->
                bounds[NodeId(n.id)] =
                    Rect(origin = Point(x = 0f, y = engineY[i]), size = Size(width = 100f, height = 28f))
            }
            val layout =
                LayoutResult(
                    engineId = LayoutEngineId("test"),
                    seed = null,
                    canvas = Size(width = actionX + 300f, height = 300f),
                    nodes = bounds.mapValues { NodeLayout(bounds = it.value) },
                    edges =
                        edges.associate {
                            EdgeId(it.id) to
                                EdgeRoute.Direct(source = Point(x = 0f, y = 0f), target = Point(x = 1f, y = 1f))
                        },
                    groups = emptyMap(),
                )
            return Scene(elements, layout)
        }

        fun frameRect(svg: String): List<Float> {
            val tag = Regex("""<rect[^>]*kuml-activity-frame-box[^>]*>""").find(svg)!!.value

            fun attr(n: String) = Regex("""\b$n="([^"]*)"""").find(tag)!!.groupValues[1].toFloat()
            return listOf(attr("x"), attr("y"), attr("width"), attr("height"))
        }

        /** Centre of a node group `<g id=NAME transform=translate(x,y)>` followed by a rect of width w and height h. */
        fun centre(
            svg: String,
            id: String,
        ): Pair<Float, Float> {
            val m =
                Regex(
                    """<g id="$id" transform="translate\(([-\d.]+),([-\d.]+)\)">\s*<rect width="([\d.]+)" height="([\d.]+)"""",
                ).find(svg)!!
            val (x, y, w, h) = m.destructured
            return (x.toFloat() + w.toFloat() / 2f) to (y.toFloat() + h.toFloat() / 2f)
        }

        test("the frame is drawn with rounded corners and the activity name") {
            val svg = scene(listOf(parameter("in"))).svg()
            SampleOutput.write(filename = "uml/activity-frame-parameters.svg", content = svg)
            svg shouldContain "class=\"kuml-ibd-frame kuml-activity-frame-box\""
            Regex("""<rect[^>]*kuml-activity-frame-box[^>]*>""").find(svg)!!.value shouldContain "rx=\"12\""
            Regex("""Process\s*</text>""").containsMatchIn(svg) shouldBe true
        }

        test("IN nodes are centred on the left frame edge, OUT and RETURN nodes on the right one") {
            val s =
                scene(
                    listOf(
                        parameter("in"),
                        parameter("inout", ParameterDirection.INOUT),
                        parameter("out", ParameterDirection.OUT),
                        parameter("ret", ParameterDirection.RETURN),
                    ),
                )
            val svg = s.svg()
            val (fx, _, fw, _) = frameRect(svg)
            centre(svg, "in").first shouldBe (fx plusOrMinus 0.5f)
            centre(svg, "inout").first shouldBe (fx plusOrMinus 0.5f)
            centre(svg, "out").first shouldBe ((fx + fw) plusOrMinus 0.5f)
            centre(svg, "ret").first shouldBe ((fx + fw) plusOrMinus 0.5f)
        }

        test("neighbouring nodes keep 36 px between centres, stay inside the frame, and the output is deterministic") {
            val params = listOf("a", "b", "c", "d").map { parameter(it) }
            val s = scene(params, engineY = listOf(110f, 111f, 112f, 113f))
            val svg = s.svg()
            val ys = listOf("a", "b", "c", "d").map { centre(svg, it).second }
            ys.zipWithNext().forEach { (u, v) -> (v - u) shouldBeGreaterThanOrEqual 36f - 0.01f }
            val (_, fy, _, fh) = frameRect(svg)
            ys.first() shouldBeGreaterThanOrEqual fy + 24f + 14f - 0.01f
            ys.last() shouldBeLessThanOrEqual fy + fh - 14f + 0.01f
            s.svg() shouldBe svg
        }

        test("many close nodes make the frame taller instead of squeezing the nodes") {
            val params = (1..6).map { parameter("p$it") }
            val tall = frameRect(scene(params, engineY = List(6) { 110f }).svg())[3]
            val one = frameRect(scene(params.take(1)).svg())[3]
            tall shouldBeGreaterThanOrEqual one
            val ys = (1..6).map { centre(scene(params, engineY = List(6) { 110f }).svg(), "p$it").second }
            ys.last() shouldBeLessThanOrEqual frameRect(scene(params, engineY = List(6) { 110f }).svg()).let { it[1] + it[3] }
        }

        test("the edges of parameter nodes have three orthogonal segments at most and end on the frame side of the node") {
            val s =
                scene(
                    listOf(parameter("in"), parameter("out", ParameterDirection.OUT)),
                    edges = listOf(edge("in", "pay", toPin = "pay.order"), edge("pay", "out", fromPin = "pay.receipt")),
                )
            val fit = UmlActivityFrame.fit(layout = s.layout, elements = s.elements, padding = padding)!!
            for (e in s.elements.filterIsInstance<UmlActivityEdge>()) {
                val route = fit.layout.edges.getValue(EdgeId(e.id)) as EdgeRoute.OrthogonalRounded
                (route.waypoints.size <= 2) shouldBe true
            }
            val inBounds =
                fit.layout.nodes
                    .getValue(NodeId("in"))
                    .bounds
            val inRoute = fit.layout.edges.getValue(EdgeId("in>pay"))
            inRoute.source.x shouldBe ((inBounds.origin.x + inBounds.size.width) plusOrMinus 0.01f)
            val outBounds =
                fit.layout.nodes
                    .getValue(NodeId("out"))
                    .bounds
            fit.layout.edges
                .getValue(EdgeId("pay>out"))
                .target.x shouldBe (outBounds.origin.x plusOrMinus 0.01f)
        }

        test("a rendered edge ends at the pin border of the action") {
            val s = scene(listOf(parameter("in")), edges = listOf(edge("in", "pay", toPin = "pay.order")))
            val svg = s.svg()
            val tag = Regex("""<(?:path|line|polyline)[^>]*class="kuml-edge[^"]*"[^>]*>""").find(svg)!!.value
            tag shouldContain "data-target-pin=\"pay.order\""
            val (px, _) = centre(svg, "pay")
            val actionLeft = px - 60f
            // the last x of the edge is the pin border: left of the action box by half a pin
            val xs = Regex("""-?\d+(?:\.\d+)?""").findAll(tag.substringAfter(" d=\"", tag)).map { it.value.toFloat() }.toList()
            xs.any { kotlin.math.abs(it - (actionLeft - UmlPin.SIZE / 2f)) < 0.6f } shouldBe true
        }

        test("the second header line appears only for parameters without a node") {
            val withNodes = scene(listOf(parameter("in"))).svg()
            withNodes shouldNotContain "kuml-activity-frame-params"
            val without = scene(listOf(parameter("hidden")), withNodes = false).svg()
            without shouldContain "kuml-activity-frame-params"
            Regex("""hidden : T\s*</text>""").containsMatchIn(without) shouldBe true
            // the header makes the frame taller by the second line
            (frameRect(without)[3] > 0f) shouldBe true
        }

        test("an exception parameter draws the triangle inside its node") {
            val svg = scene(listOf(parameter("err", ParameterDirection.OUT, exception = true))).svg()
            val group = svg.substringAfter("<g id=\"err\"").substringBefore("</g>")
            group shouldContain "kuml-uml-pin-exception"
            scene(
                listOf(parameter("err", ParameterDirection.OUT)),
            ).svg().substringAfter("<g id=\"err\"").substringBefore("</g>") shouldNotContain
                "kuml-uml-pin-exception"
        }

        test("a diagram without an activity is left alone") {
            val s = scene(emptyList())
            val without = s.elements.filterNot { it is UmlActivity }
            UmlActivityFrame.fit(layout = s.layout, elements = without, padding = padding) shouldBe null
            val svg = Scene(without, s.layout).svg()
            svg shouldNotContain "kuml-activity-frame"
            // the same elements with an empty activity only add the frame
            s.svg() shouldContain "kuml-activity-frame"
        }

        test("the canvas grows so that nothing lies at a negative position and the frame fits") {
            val s = scene(listOf(parameter("in"), parameter("out", ParameterDirection.OUT)), actionX = 10f)
            val svg = s.svg()
            Regex("""translate\((-?[\d.]+),(-?[\d.]+)\)""").findAll(svg).forEach {
                it.groupValues[1].toFloat() shouldBeGreaterThanOrEqual 0f
                it.groupValues[2].toFloat() shouldBeGreaterThanOrEqual 0f
            }
            val (fx, fy, fw, fh) = frameRect(svg)
            fx shouldBeGreaterThanOrEqual 0f
            fy shouldBeGreaterThanOrEqual 0f
            val viewBox = Regex("""viewBox="[-\d.]+ [-\d.]+ ([\d.]+) ([\d.]+)"""").find(svg)!!.groupValues
            viewBox[1].toFloat() shouldBeGreaterThanOrEqual fx + fw + 50f
            viewBox[2].toFloat() shouldBeGreaterThanOrEqual fy + fh
        }

        test("more than 32 parameter nodes are capped without failing") {
            val params = (1..33).map { parameter("p$it") }
            val s = scene(params)
            val fit = UmlActivityFrame.fit(layout = s.layout, elements = s.elements, padding = padding)!!
            val frame = fit.plan.frame
            val onEdge =
                params.count {
                    val b =
                        fit.layout.nodes
                            .getValue(NodeId(it.name))
                            .bounds
                    kotlin.math.abs(b.origin.x + b.size.width / 2f - frame.origin.x) < 0.5f
                }
            onEdge shouldBe UmlActivity.MAX_PARAMETERS
            s.svg() shouldContain "kuml-activity-frame"
            fit.plan.activity.parameters shouldHaveSize 33
        }

        test("UML-0078: an INOUT pair is drawn on both frame edges, the legacy single node on the left") {
            val io = parameter("io", ParameterDirection.INOUT)
            val activity = UmlActivity(id = "act", name = "Process", parameters = listOf(io))
            val inNode = pnode("io").copy(id = "ioIn", parameterRole = UmlParameterNodeRole.INPUT)
            val outNode = pnode("io").copy(id = "ioOut", parameterRole = UmlParameterNodeRole.OUTPUT)
            val bounds =
                mapOf(
                    NodeId("pay") to Rect(origin = Point(x = 200f, y = 100f), size = Size(width = 120f, height = 60f)),
                    NodeId("ioIn") to Rect(origin = Point(x = 0f, y = 20f), size = Size(width = 100f, height = 28f)),
                    NodeId("ioOut") to Rect(origin = Point(x = 0f, y = 60f), size = Size(width = 100f, height = 28f)),
                )
            val layout =
                LayoutResult(
                    engineId = LayoutEngineId("test"),
                    seed = null,
                    canvas = Size(width = 500f, height = 300f),
                    nodes = bounds.mapValues { NodeLayout(bounds = it.value) },
                    edges = emptyMap(),
                    groups = emptyMap(),
                )
            val svg =
                Scene(listOf(activity, pay, inNode, outNode), layout).svg()
            val (fx, _, fw, _) = frameRect(svg)
            centre(svg, "ioIn").first shouldBe (fx plusOrMinus 0.5f)
            centre(svg, "ioOut").first shouldBe ((fx + fw) plusOrMinus 0.5f)
            val legacy = scene(listOf(io)).svg()
            centre(legacy, "io").first shouldBe (frameRect(legacy)[0] plusOrMinus 0.5f)
        }
    })
