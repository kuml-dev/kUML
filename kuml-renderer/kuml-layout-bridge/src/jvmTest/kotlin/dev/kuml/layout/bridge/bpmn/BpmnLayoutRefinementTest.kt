package dev.kuml.layout.bridge.bpmn

import dev.kuml.bpmn.model.BpmnCollaboration
import dev.kuml.bpmn.model.BpmnEvent
import dev.kuml.bpmn.model.BpmnGateway
import dev.kuml.bpmn.model.BpmnLane
import dev.kuml.bpmn.model.BpmnModel
import dev.kuml.bpmn.model.BpmnParticipant
import dev.kuml.bpmn.model.BpmnProcess
import dev.kuml.bpmn.model.BpmnTask
import dev.kuml.bpmn.model.CollaborationDiagram
import dev.kuml.bpmn.model.EventPosition
import dev.kuml.bpmn.model.GatewayType
import dev.kuml.core.model.KumlElement
import dev.kuml.layout.EdgeId
import dev.kuml.layout.EdgeRoute
import dev.kuml.layout.GroupId
import dev.kuml.layout.GroupLayout
import dev.kuml.layout.LayoutEngineId
import dev.kuml.layout.LayoutResult
import dev.kuml.layout.NodeId
import dev.kuml.layout.NodeLayout
import dev.kuml.layout.Point
import dev.kuml.layout.Rect
import dev.kuml.layout.Size
import io.kotest.assertions.withClue
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.floats.plusOrMinus
import io.kotest.matchers.floats.shouldBeGreaterThan
import io.kotest.matchers.floats.shouldBeGreaterThanOrEqual
import io.kotest.matchers.floats.shouldBeLessThanOrEqual
import io.kotest.matchers.shouldBe
import kotlin.math.sqrt

/** Wave L1b: the refinement of hand-built BPMN layouts. Event shapes have radius 16 around (centre x, top + 18). */
class BpmnLayoutRefinementTest :
    FunSpec({
        fun rect(
            x: Float,
            y: Float,
            w: Float,
            h: Float,
        ) = Rect(origin = Point(x = x, y = y), size = Size(width = w, height = h))

        fun event(
            id: String,
            name: String? = null,
        ) = BpmnEvent(id = id, name = name, position = EventPosition.INTERMEDIATE)

        fun layout(
            nodes: Map<String, Rect>,
            edges: Map<String, EdgeRoute> = emptyMap(),
            groups: Map<String, Rect> = emptyMap(),
            canvas: Size = Size(width = 600f, height = 600f),
        ) = LayoutResult(
            engineId = LayoutEngineId("test"),
            seed = null,
            canvas = canvas,
            nodes = nodes.entries.associate { NodeId(it.key) to NodeLayout(bounds = it.value) },
            edges = edges.entries.associate { EdgeId(it.key) to it.value },
            groups = groups.entries.associate { GroupId(it.key) to GroupLayout(bounds = it.value) },
        )

        fun line(
            x1: Float,
            y1: Float,
            x2: Float,
            y2: Float,
        ) = EdgeRoute.Direct(source = Point(x = x1, y = y1), target = Point(x = x2, y = y2))

        /** Refines and checks that a second pass changes nothing. */
        fun refine(
            elements: List<KumlElement>,
            input: LayoutResult,
        ): LayoutResult {
            val once = BpmnLayoutRefinement.refineProcess(elements = elements, layout = input)
            BpmnLayoutRefinement.refineProcess(elements = elements, layout = once) shouldBe once
            return once
        }

        fun LayoutResult.direct(id: String) = edges.getValue(EdgeId(id)) as EdgeRoute.Direct

        fun LayoutResult.node(id: String) = nodes.getValue(NodeId(id)).bounds

        fun LayoutResult.label(id: String) = nodes.getValue(NodeId(id)).labels.getValue(BpmnLayoutRefinement.NODE_LABEL_KEY)

        fun LayoutResult.group(id: String) = groups.getValue(GroupId(id)).bounds

        test("routes end on the circle of an event and on the diamond of a gateway, at both ends") {
            val elements = listOf(event("e"), BpmnGateway(id = "g", gatewayType = GatewayType.EXCLUSIVE), BpmnTask(id = "t"))
            val input =
                layout(
                    nodes = mapOf("e" to rect(100f, 0f, 36f, 56f), "g" to rect(93f, 200f, 50f, 70f), "t" to rect(68f, 400f, 100f, 60f)),
                    edges = mapOf("a" to line(118f, 56f, 118f, 200f), "b" to line(118f, 270f, 118f, 400f)),
                )
            val refs = listOf("a" to ("e" to "g"), "b" to ("g" to "t"))
            val flows =
                refs.map { (id, ends) ->
                    dev.kuml.bpmn.model
                        .SequenceFlow(id = id, sourceRef = ends.first, targetRef = ends.second)
                }
            val out = refine(elements = elements + flows, input = input)
            out.direct("a").source.y shouldBe (34f plusOrMinus 0.01f)
            out.direct("a").target.y shouldBe (200f plusOrMinus 0.01f)
            out.direct("b").source.y shouldBe (250f plusOrMinus 0.01f)
            out.direct("b").target.y shouldBe 400f
        }

        test("an off-centre end is cut on the circle and an end that misses the circle stays") {
            val flow =
                dev.kuml.bpmn.model
                    .SequenceFlow(id = "a", sourceRef = "e", targetRef = "t")
            val other =
                dev.kuml.bpmn.model
                    .SequenceFlow(id = "b", sourceRef = "e", targetRef = "t")
            val input =
                layout(
                    nodes = mapOf("e" to rect(100f, 0f, 36f, 56f), "t" to rect(60f, 200f, 100f, 60f)),
                    edges = mapOf("a" to line(126f, 56f, 126f, 200f), "b" to line(170f, 56f, 170f, 200f)),
                )
            val out = refine(elements = listOf(event("e"), BpmnTask(id = "t"), flow, other), input = input)
            val p = out.direct("a").source
            sqrt((p.x - 118f) * (p.x - 118f) + (p.y - 18f) * (p.y - 18f)) shouldBe (16f plusOrMinus 0.1f)
            out.direct("b").source shouldBe Point(x = 170f, y = 56f)
        }

        test("the label goes below, else right, else left of the symbol") {
            val name = "Ready"
            val elements = listOf(event("e", name), BpmnTask(id = "b"), BpmnTask(id = "r"))
            val e = rect(200f, 100f, 36f, 56f)
            val below = refine(elements = elements, input = layout(nodes = mapOf("e" to e)))
            below.label("e").origin.y shouldBeGreaterThanOrEqual 136f

            val right =
                refine(elements = elements, input = layout(nodes = mapOf("e" to e, "b" to rect(180f, 138f, 80f, 40f))))
            right.label("e").origin.x shouldBeGreaterThanOrEqual 234f

            val left =
                refine(
                    elements = elements,
                    input = layout(nodes = mapOf("e" to e, "b" to rect(180f, 138f, 80f, 40f), "r" to rect(240f, 90f, 40f, 40f))),
                )
            (left.label("e").origin.x + left.label("e").size.width) shouldBeLessThanOrEqual 202f
        }

        test("with every side crossed the label stays below, under an arrow head") {
            val flows =
                listOf(
                    dev.kuml.bpmn.model
                        .SequenceFlow(id = "up", sourceRef = "s", targetRef = "e"),
                )
            val input =
                layout(
                    nodes = mapOf("e" to rect(200f, 100f, 36f, 56f), "s" to rect(190f, 300f, 60f, 40f)),
                    edges =
                        mapOf(
                            "up" to line(218f, 300f, 218f, 136f),
                            "across" to line(0f, 118f, 600f, 118f),
                        ),
                )
            val out = refine(elements = listOf(event("e", "Done"), BpmnTask(id = "s")) + flows, input = input)
            out.label("e").origin.y shouldBeGreaterThanOrEqual 136f + 12f
        }

        test("a sub-process grows to its labels and so does the frame around it, but not over a neighbour") {
            val name = "A rather long event name"
            val inner = event("e", name)
            val sub =
                dev.kuml.bpmn.model.BpmnSubProcess(
                    id = "sp",
                    name = "S",
                    expanded = true,
                    flowElements = listOf("e"),
                    flowElementNodes = listOf(inner),
                )
            val nodes = mapOf("e" to rect(100f, 100f, 36f, 56f))
            val groups = mapOf("sp" to rect(90f, 60f, 60f, 100f))
            val grown = refine(elements = listOf(sub, inner), input = layout(nodes = nodes, groups = groups))
            grown.group("sp").size.width shouldBeGreaterThan 60f

            val wall = nodes + ("w" to rect(155f, 0f, 20f, 300f)) + ("v" to rect(60f, 0f, 20f, 300f))
            val blocked =
                refine(elements = listOf(sub, inner, BpmnTask(id = "w"), BpmnTask(id = "v")), input = layout(nodes = wall, groups = groups))
            blocked.group("sp").origin.x shouldBe 90f
            (blocked.group("sp").origin.x + blocked.group("sp").size.width) shouldBe 150f
        }

        test("a neighbour just behind a label costs the growth margin, not the containment") {
            val name = "A rather long event name"
            val inner = event("e", name)
            val sub =
                dev.kuml.bpmn.model.BpmnSubProcess(
                    id = "sp",
                    name = "S",
                    expanded = true,
                    flowElements = listOf("e"),
                    flowElementNodes = listOf(inner),
                )
            // The label goes right of the symbol (the task is below it) and ends at x = 140 + 7 * 24 = 308.
            val nodes = mapOf("e" to rect(100f, 100f, 36f, 56f), "b" to rect(90f, 138f, 60f, 40f))
            val groups = mapOf("sp" to rect(90f, 60f, 60f, 76f))
            for (gap in listOf(1f, 2f, 3f)) {
                val out =
                    refine(
                        elements = listOf(sub, inner, BpmnTask(id = "b"), BpmnTask(id = "w")),
                        input = layout(nodes = nodes + ("w" to rect(308f + gap, 0f, 40f, 300f)), groups = groups),
                    )
                val frame = out.group("sp")
                val label = out.label("e")
                withClue("gap $gap: label $label, frame $frame") {
                    (label.origin.x + label.size.width) shouldBeLessThanOrEqual frame.origin.x + frame.size.width + 0.01f
                    (label.origin.y + label.size.height) shouldBeLessThanOrEqual frame.origin.y + frame.size.height + 0.01f
                    label.origin.x shouldBeGreaterThanOrEqual frame.origin.x - 0.01f
                    (frame.origin.x + frame.size.width) shouldBeLessThanOrEqual 308f + gap
                }
            }
        }

        test("growth for a huge name is capped") {
            val inner = event("e", "x".repeat(10_000))
            val sub =
                dev.kuml.bpmn.model.BpmnSubProcess(
                    id = "sp",
                    name = "S",
                    expanded = true,
                    flowElements = listOf("e"),
                    flowElementNodes = listOf(inner),
                )
            val out =
                BpmnLayoutRefinement.refineProcess(
                    elements = listOf(sub, inner),
                    layout = layout(nodes = mapOf("e" to rect(100f, 100f, 36f, 56f)), groups = mapOf("sp" to rect(90f, 60f, 60f, 100f))),
                )
            out.group("sp").size.width shouldBeLessThanOrEqual 2_100f
        }

        test("negative coordinates are shifted into the canvas and an empty layout stays empty") {
            val out =
                refine(
                    elements = listOf(event("e", "A long name left of the origin")),
                    input = layout(nodes = mapOf("e" to rect(0f, 0f, 36f, 56f))),
                )
            out.label("e").origin.x shouldBeGreaterThanOrEqual 0f
            out.node("e").origin.x shouldBeGreaterThan 0f
            val empty = layout(nodes = emptyMap(), canvas = Size(width = 0f, height = 0f))
            refine(elements = emptyList(), input = empty) shouldBe empty
        }

        test("non-finite numbers of a foreign layout do not hang the refinement") {
            val input =
                layout(
                    nodes = mapOf("e" to rect(Float.NaN, 0f, 36f, 56f), "t" to rect(0f, Float.POSITIVE_INFINITY, 10f, 10f)),
                    edges = mapOf("a" to line(Float.NaN, 0f, Float.NEGATIVE_INFINITY, 5f)),
                    groups = mapOf("sp" to rect(0f, 0f, Float.NaN, 10f)),
                )
            val flow =
                dev.kuml.bpmn.model
                    .SequenceFlow(id = "a", sourceRef = "e", targetRef = "t")
            val out = BpmnLayoutRefinement.refineProcess(elements = listOf(event("e", "n"), BpmnTask(id = "t"), flow), layout = input)
            out.nodes.size shouldBe 2
        }

        fun collaboration(lanes: List<BpmnLane>) =
            BpmnModel(
                name = "M",
                processes =
                    listOf(
                        BpmnProcess(id = "p", flowNodes = listOf(BpmnTask(id = "t1"), BpmnTask(id = "t2"), BpmnTask(id = "free"))),
                    ),
                collaborations =
                    listOf(
                        BpmnCollaboration(
                            id = "c",
                            participants =
                                listOf(
                                    BpmnParticipant(id = "a", name = "A", processRef = "p", lanes = lanes),
                                    BpmnParticipant(id = "b", name = "B"),
                                ),
                        ),
                    ),
            )
        val diagram = CollaborationDiagram(name = "d", collaborationId = "c")
        val lanes =
            listOf(
                BpmnLane(id = "l1", name = "One", flowNodeRefs = listOf("t1")),
                BpmnLane(id = "l2", name = "Two", flowNodeRefs = listOf("t2")),
            )

        fun pools(
            t1: Rect,
            t2: Rect,
        ) = layout(
            nodes = mapOf("t1" to t1, "t2" to t2),
            groups =
                mapOf(
                    "a" to rect(20f, 20f, 300f, 300f),
                    "b" to rect(50f, 400f, 100f, 80f),
                    "l1" to rect(t1.origin.x - 10f, t1.origin.y - 10f, t1.size.width + 20f, t1.size.height + 20f),
                    "l2" to rect(t2.origin.x - 10f, t2.origin.y - 10f, t2.size.width + 20f, t2.size.height + 20f),
                ),
        )

        fun refineC(
            model: BpmnModel,
            input: LayoutResult,
        ): LayoutResult {
            val once = BpmnLayoutRefinement.refineCollaboration(model = model, diagram = diagram, layout = input)
            BpmnLayoutRefinement.refineCollaboration(model = model, diagram = diagram, layout = once) shouldBe once
            return once
        }

        test("pools share both sides and the lanes tile their pool") {
            val out = refineC(model = collaboration(lanes), input = pools(rect(100f, 60f, 100f, 60f), rect(100f, 220f, 100f, 60f)))
            val a = out.group("a")
            val b = out.group("b")
            b.origin.x shouldBe a.origin.x
            b.size.width shouldBe a.size.width
            val one = out.group("l1")
            val two = out.group("l2")
            one.origin.y shouldBe a.origin.y
            (one.origin.y + one.size.height) shouldBe two.origin.y
            (two.origin.y + two.size.height) shouldBe a.origin.y + a.size.height
            one.origin.x shouldBe a.origin.x + 30f
            (one.origin.x + one.size.width) shouldBe a.origin.x + a.size.width
        }

        test("lanes with interleaved contents are widened but keep their height") {
            val input = pools(rect(60f, 60f, 100f, 100f), rect(200f, 100f, 100f, 100f))
            val out = refineC(model = collaboration(lanes), input = input)
            withClue("height of lane one") { out.group("l1").size.height shouldBe input.group("l1").size.height }
            out.group("l2").size.height shouldBe input.group("l2").size.height
        }

        test("a pool node outside every lane stops the tiling and content keeps clear of the title column") {
            val base = pools(rect(30f, 60f, 100f, 60f), rect(100f, 220f, 100f, 60f))
            val input = base.copy(nodes = base.nodes + (NodeId("free") to NodeLayout(bounds = rect(150f, 150f, 80f, 40f))))
            val out = refineC(model = collaboration(lanes), input = input)
            out.group("l1").size.height shouldBeLessThanOrEqual 90f
            (out.node("t1").origin.x - out.group("a").origin.x) shouldBeGreaterThanOrEqual 58f
        }

        test("an unknown collaboration leaves the layout unchanged") {
            val input = layout(nodes = mapOf("e" to rect(-5f, 0f, 36f, 56f)))
            val unknown = CollaborationDiagram(name = "d", collaborationId = "nope")
            BpmnLayoutRefinement.refineCollaboration(model = collaboration(lanes), diagram = unknown, layout = input) shouldBe input
        }
    })
