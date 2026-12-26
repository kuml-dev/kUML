package dev.kuml.layout.bridge.bpmn

import dev.kuml.bpmn.dsl.ProcessBuilder
import dev.kuml.bpmn.dsl.bpmnModel
import dev.kuml.bpmn.model.BpmnActivity
import dev.kuml.bpmn.model.BpmnEvent
import dev.kuml.bpmn.model.BpmnModel
import dev.kuml.bpmn.model.BpmnSubProcess
import dev.kuml.bpmn.model.BpmnTask
import dev.kuml.bpmn.model.CollaborationDiagram
import dev.kuml.bpmn.model.MessageFlow
import dev.kuml.bpmn.model.ProcessDiagram
import dev.kuml.bpmn.model.SequenceFlow
import dev.kuml.bpmn.model.renderableElements
import dev.kuml.layout.EdgeId
import dev.kuml.layout.EdgeRoute
import dev.kuml.layout.GroupId
import dev.kuml.layout.LayoutEngineId
import dev.kuml.layout.LayoutGraph
import dev.kuml.layout.LayoutHints
import dev.kuml.layout.LayoutResult
import dev.kuml.layout.NodeId
import dev.kuml.layout.NodeLayout
import dev.kuml.layout.Point
import dev.kuml.layout.Rect
import dev.kuml.layout.Size
import dev.kuml.layout.elk.ElkLayoutEngine
import io.kotest.assertions.withClue
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.floats.shouldBeGreaterThan
import io.kotest.matchers.floats.shouldBeGreaterThanOrEqual
import io.kotest.matchers.floats.shouldBeLessThanOrEqual
import io.kotest.matchers.shouldBe
import io.kotest.matchers.shouldNotBe
import kotlin.math.abs
import kotlin.math.sqrt
import kotlin.time.Duration.Companion.seconds
import kotlin.time.measureTimedValue

private class Run(
    val model: BpmnModel,
    val graph: LayoutGraph,
    val raw: LayoutResult,
    val layout: LayoutResult,
    val again: LayoutResult,
)

private fun Rect.left() = origin.x

private fun Rect.top() = origin.y

private fun Rect.right() = origin.x + size.width

private fun Rect.bottom() = origin.y + size.height

private fun EdgeRoute.path(): List<Point> = points()

private fun distance(
    a: Point,
    b: Point,
): Float = sqrt((a.x - b.x) * (a.x - b.x) + (a.y - b.y) * (a.y - b.y))

private fun centre(r: Rect) = Point(x = r.left() + r.size.width / 2f, y = r.top() + r.size.height / 2f)

private fun process(
    elementIds: List<String> = emptyList(),
    block: ProcessBuilder.() -> Unit,
): Run {
    val model =
        bpmnModel(name = "m") {
            process(id = "p", name = "P", block = block)
            diagram(name = "d", processId = "p")
        }
    val diagram = ProcessDiagram(name = "d", processId = "p", elementIds = elementIds)
    val graph = BpmnLayoutBridge.toLayoutGraph(model = model, diagram = diagram, sizeProvider = BpmnContentSizeProvider(model))
    val raw = ElkLayoutEngine().layout(graph = graph, hints = LayoutHints.DEFAULT)
    val elements = model.renderableElements(diagram)
    val layout = BpmnLayoutRefinement.refineProcess(elements = elements, layout = raw)
    return Run(
        model = model,
        graph = graph,
        raw = raw,
        layout = layout,
        again = BpmnLayoutRefinement.refineProcess(elements = elements, layout = layout),
    )
}

private fun Run.events(): List<BpmnEvent> =
    model.processes
        .flatMap { p -> p.renderableElements() }
        .filterIsInstance<BpmnEvent>()
        .filter { it.attachedToRef != null }

private fun Run.flows(): List<SequenceFlow> = model.processes.flatMap { it.renderableElements() }.filterIsInstance<SequenceFlow>()

private fun Run.element(id: String): Any? = model.processes.firstNotNullOfOrNull { it.elementById(id) }

private fun Run.host(id: String): Rect = layout.nodes[NodeId(id)]?.bounds ?: layout.groups.getValue(GroupId(id)).bounds

/** The invariants of every boundary fixture; [surplus] allows overlapping events on a full activity. */
private fun Run.check(surplus: Boolean = false) {
    val events = events()
    graph.nodes
        .map { it.id.value }
        .filter { id -> events.any { it.id == id } }
        .shouldBeEmpty()
    graph.edges
        .map { it.id.value }
        .filter { it.startsWith("boundary-attach-") }
        .shouldBeEmpty()
    withClue("idempotence") { again shouldBe layout }
    for (flow in flows()) withClue("route of ${flow.id}") { layout.edges[EdgeId(flow.id)] shouldNotBe null }

    for (event in events) {
        val host = host(event.attachedToRef!!)
        val bounds = layout.nodes.getValue(NodeId(event.id)).bounds
        val c = centre(bounds)
        val onVertical = abs(c.x - host.left()) <= 0.5f || abs(c.x - host.right()) <= 0.5f
        val onHorizontal = abs(c.y - host.top()) <= 0.5f || abs(c.y - host.bottom()) <= 0.5f
        withClue("${event.id} at $c on border of $host") { (onVertical || onHorizontal) shouldBe true }
        if (!surplus) {
            if (onHorizontal) {
                minOf(c.x - host.left(), host.right() - c.x) shouldBeGreaterThanOrEqual 23.5f
            } else {
                minOf(c.y - host.top(), host.bottom() - c.y) shouldBeGreaterThanOrEqual 23.5f
            }
            val activity = element(event.attachedToRef!!) as BpmnActivity
            if (activity.loopCharacteristics != null && abs(c.y - host.bottom()) <= 0.5f) {
                abs(c.x - centre(host).x) shouldBeGreaterThanOrEqual 29.5f
            }
            for (other in events.filter { it.id > event.id && it.attachedToRef == event.attachedToRef }) {
                withClue("${event.id} to ${other.id}") {
                    distance(a = c, b = centre(layout.nodes.getValue(NodeId(other.id)).bounds)) shouldBeGreaterThanOrEqual 43.5f
                }
            }
            for (flow in flows().filter { it.sourceRef == event.attachedToRef || it.targetRef == event.attachedToRef }) {
                val path = layout.edges.getValue(EdgeId(flow.id)).path()
                if (flow.sourceRef == event.attachedToRef) distance(a = path.first(), b = c) shouldBeGreaterThan 16f
                if (flow.targetRef == event.attachedToRef) distance(a = path.last(), b = c) shouldBeGreaterThan 16f
            }
        }
        layout.nodes.getValue(NodeId(event.id)).labels[BpmnLayoutRefinement.NODE_LABEL_KEY]?.let { label ->
            val overlaps =
                label.left() < host.right() - 0.01f &&
                    host.left() < label.right() - 0.01f &&
                    label.top() < host.bottom() - 0.01f &&
                    host.top() < label.bottom() - 0.01f
            withClue("label of ${event.id} $label outside $host") { overlaps shouldBe false }
        }
        for (flow in flows().filter { it.sourceRef == event.id || it.targetRef == event.id }) {
            val path = layout.edges.getValue(EdgeId(flow.id)).path()
            if (flow.sourceRef ==
                event.id
            ) {
                withClue("${flow.id} starts on circle") { abs(distance(a = path.first(), b = c) - 16f) shouldBeLessThanOrEqual 0.5f }
            }
            if (flow.targetRef ==
                event.id
            ) {
                withClue("${flow.id} ends on circle") { abs(distance(a = path.last(), b = c) - 16f) shouldBeLessThanOrEqual 0.5f }
            }
            for (i in 0 until path.size - 1) {
                // Sample the segment: nothing of it may lie inside the host.
                for (step in 0..100) {
                    val t = step / 100f
                    val x = path[i].x + (path[i + 1].x - path[i].x) * t
                    val y = path[i].y + (path[i + 1].y - path[i].y) * t
                    val inside = x > host.left() + 0.5f && x < host.right() - 0.5f && y > host.top() + 0.5f && y < host.bottom() - 0.5f
                    withClue("${flow.id} runs through the host at $x,$y") { inside shouldBe false }
                }
            }
        }
    }
    // A route stays in the sub-process that holds both of its ends.
    for (sub in model.processes
        .flatMap { it.flowNodes }
        .filterIsInstance<BpmnSubProcess>()
        .filter { it.expanded }) {
        val frame = layout.groups[GroupId(sub.id)]?.bounds ?: continue
        val inner = sub.flowElementNodes.map { it.id }.toSet()
        for (flow in sub.innerSequenceFlows.filter { it.sourceRef in inner && it.targetRef in inner }) {
            for (p in layout.edges.getValue(EdgeId(flow.id)).path()) {
                p.x shouldBeGreaterThanOrEqual frame.left() - 0.5f
                p.x shouldBeLessThanOrEqual frame.right() + 0.5f
                p.y shouldBeGreaterThanOrEqual frame.top() - 0.5f
                p.y shouldBeLessThanOrEqual frame.bottom() + 0.5f
            }
        }
    }
}

private enum class Case { DOWN, BACK, SELF, TWO, NONE }

/** Start, a first task, the host (task or expanded sub-process), an end; plus the events of [case]. */
private fun fixture(
    case: Case,
    expandedHost: Boolean,
    loop: Boolean = false,
): Run =
    process {
        val start = startEvent(name = "Start")
        val first = task(name = "Prepare")
        val host =
            if (expandedHost) {
                subProcess(name = "Check", expanded = true) {
                    val i = startEvent(name = "In")
                    val t = task(name = "Look")
                    val o = endEvent(name = "Out")
                    sequenceFlow(from = i, to = t)
                    sequenceFlow(from = t, to = o)
                }
            } else {
                task(name = "Check") { if (loop) standardLoop() }
            }
        val done = endEvent(name = "Done")
        sequenceFlow(from = start, to = first)
        sequenceFlow(from = first, to = host)
        sequenceFlow(from = host, to = done)
        val boundary = boundaryEvent(attachedTo = host, name = "Timeout")
        when (case) {
            Case.DOWN -> sequenceFlow(from = boundary, to = endEvent(name = "Late"))
            Case.BACK -> sequenceFlow(from = boundary, to = first)
            Case.SELF -> sequenceFlow(from = boundary, to = host)
            Case.TWO -> {
                sequenceFlow(from = boundary, to = endEvent(name = "Late"))
                val second = boundaryEvent(attachedTo = host, name = "Error")
                sequenceFlow(from = second, to = endEvent(name = "Failed"))
            }
            Case.NONE -> Unit
        }
    }

class BpmnBoundaryEventTest :
    FunSpec({
        for (expandedHost in listOf(false, true)) {
            val kind = if (expandedHost) "sub-process" else "task"
            for (case in Case.entries) {
                test("$kind host, $case: the event sits on the border and its flows start there") {
                    fixture(case = case, expandedHost = expandedHost).check()
                }
            }
        }

        for (loop in listOf(false, true)) {
            test("two events and the main flow, loop marker $loop") {
                fixture(case = Case.TWO, expandedHost = false, loop = loop).check()
            }
        }

        test("three events on a standard task stay apart") {
            process {
                val start = startEvent()
                val host = task(name = "Work")
                val done = endEvent()
                sequenceFlow(from = start, to = host)
                sequenceFlow(from = host, to = done)
                for (i in 1..3) sequenceFlow(from = boundaryEvent(attachedTo = host, name = "E$i"), to = endEvent(name = "X$i"))
            }.check()
        }

        test("a rerouted flow of a host inside a sub-process stays in that sub-process") {
            process {
                val start = startEvent()
                val sub =
                    subProcess(name = "Outer", expanded = true) {
                        val i = startEvent(name = "In")
                        val a = task(name = "A")
                        val b = task(name = "B")
                        val o = endEvent(name = "Out")
                        sequenceFlow(from = i, to = a)
                        sequenceFlow(from = a, to = b)
                        sequenceFlow(from = b, to = o)
                        sequenceFlow(from = boundaryEvent(attachedTo = b, name = "Retry"), to = a)
                        sequenceFlow(from = boundaryEvent(attachedTo = b, name = "Again"), to = b)
                    }
                sequenceFlow(from = start, to = sub)
                sequenceFlow(from = sub, to = endEvent())
            }.check()
        }

        test("an expanded host with an inner event that has a long label keeps its event on the border") {
            process {
                val start = startEvent()
                val sub =
                    subProcess(name = "Outer", expanded = true) {
                        val i = startEvent(name = "A very long name of the inner start event that needs a lot of room to be read")
                        val a = task(name = "A")
                        sequenceFlow(from = i, to = a)
                        val inner = boundaryEvent(attachedTo = a, name = "A very long name of the inner boundary event, too")
                        sequenceFlow(from = inner, to = endEvent(name = "Inner end"))
                    }
                sequenceFlow(from = start, to = sub)
                sequenceFlow(from = sub, to = endEvent())
                sequenceFlow(from = boundaryEvent(attachedTo = sub, name = "Outer timer"), to = endEvent(name = "Late"))
            }.check()
        }

        test("the label of an event leaves the arrow heads at its host free") {
            val run =
                process {
                    subProcess(name = "Handle", expanded = true) {
                        val start = startEvent(name = "In")
                        val a = task(name = "Inner A")
                        val b = task(name = "Inner B")
                        val end = endEvent(name = "Out")
                        sequenceFlow(from = start, to = a)
                        sequenceFlow(from = a, to = b)
                        sequenceFlow(from = b, to = end)
                        sequenceFlow(from = boundaryEvent(attachedTo = b, name = "Retry"), to = a)
                    }
                }
            val label =
                run.layout.nodes
                    .getValue(NodeId(run.events().single().id))
                    .labels
                    .getValue(BpmnLayoutRefinement.NODE_LABEL_KEY)
            for ((id, route) in run.layout.edges) {
                val tip = route.path().last()
                val previous = route.path().dropLast(1).last()
                // Points along the arrow head, on both of its flanks.
                val length = distance(a = tip, b = previous)
                val ux = (tip.x - previous.x) / length
                val uy = (tip.y - previous.y) / length
                for (back in 0..10) {
                    for (side in listOf(-4f, 0f, 4f)) {
                        val x = tip.x - ux * back - uy * side
                        val y = tip.y - uy * back + ux * side
                        val covered = x > label.left() && x < label.right() && y > label.top() && y < label.bottom()
                        withClue("label $label covers the head of ${id.value} at $x,$y") { covered shouldBe false }
                    }
                }
            }
        }

        test("a note on the event is shown with and without elementIds and leads to the host") {
            fun script(ids: List<String>) =
                process(elementIds = ids) {
                    val host = task(name = "Work")
                    val boundary = boundaryEvent(attachedTo = host, name = "Timer")
                    textAnnotation(text = "Watch out", anchors = arrayOf(boundary), id = "note")
                }
            val all = script(emptyList())
            val listed = script(listOf("p_task_1", "p_boundary_2"))
            for (run in listOf(all, listed)) {
                run.layout.nodes[NodeId("note")] shouldNotBe null
                run.graph.edges.map { it.target.nodeId.value } shouldBe listOf("p_task_1")
            }
        }

        test("an event without a shown host stays a normal node") {
            val run =
                process {
                    val host = task(name = "Work")
                    boundaryEvent(attachedTo = "nowhere", name = "Lost")
                    sequenceFlow(from = host, to = endEvent())
                }
            run.graph.nodes.map { it.id.value } shouldBe listOf("p_task_1", "p_boundary_2", "p_end_3")
        }

        test("a flow from a task to itself stays an edge of the graph, a flow from an event to its host does not") {
            val run =
                process {
                    val host = task(name = "Work")
                    sequenceFlow(from = host, to = host)
                    sequenceFlow(from = boundaryEvent(attachedTo = host), to = host)
                }
            run.graph.edges.map { it.id.value } shouldBe listOf("p_flow_1")
            run.graph.nodes.map { it.id.value } shouldBe listOf("p_task_1")
            run.check()
        }

        test("hidden boundary events and their flows stay hidden, also in a second pass") {
            val run =
                process(elementIds = listOf("p_task_1")) {
                    val host = task(name = "Work")
                    sequenceFlow(from = boundaryEvent(attachedTo = host, name = "Hidden"), to = host)
                }
            run.layout.nodes.keys
                .map { it.value } shouldBe listOf("p_task_1")
            run.layout.edges.keys
                .shouldBeEmpty()
            run.again shouldBe run.layout
        }

        test("in a collaboration the event follows its host into the lane and message flows start at the event") {
            val model =
                bpmnModel(name = "m") {
                    process(id = "p", name = "P") {
                        val host = task(name = "Work")
                        val timer = boundaryEvent(attachedTo = host, name = "Timer")
                        val error = boundaryEvent(attachedTo = host, name = "Callback")
                        sequenceFlow(from = timer, to = endEvent(name = "Late"))
                        sequenceFlow(from = host, to = endEvent(name = "Done"))
                    }
                    process(id = "q", name = "Q") { task(name = "Other") }
                    collaboration(name = "C", id = "c") {
                        pool(name = "Us", id = "us") {
                            process(processId = "p")
                            lane(name = "Lane") { contains("p_task_1", "p_end_4", "p_end_5") }
                        }
                        pool(name = "Them", id = "them") { process(processId = "q") }
                    }
                }
            val withFlows =
                model.copy(
                    collaborations =
                        model.collaborations.map {
                            it.copy(
                                messageFlows =
                                    listOf(
                                        MessageFlow(id = "out", sourceRef = "p_boundary_2", targetRef = "q_task_1"),
                                        MessageFlow(id = "in", sourceRef = "q_task_1", targetRef = "p_boundary_3"),
                                    ),
                            )
                        },
                )
            val diagram = CollaborationDiagram(name = "c", collaborationId = "c")
            val graph =
                BpmnLayoutBridge.toLayoutGraph(model = withFlows, diagram = diagram, sizeProvider = BpmnContentSizeProvider(withFlows))
            graph.nodes.none { it.id.value.startsWith("p_boundary") } shouldBe true
            val raw = ElkLayoutEngine().layout(graph = graph, hints = LayoutHints.DEFAULT)
            val layout = BpmnLayoutRefinement.refineCollaboration(model = withFlows, diagram = diagram, layout = raw)
            BpmnLayoutRefinement.refineCollaboration(model = withFlows, diagram = diagram, layout = layout) shouldBe layout

            val lane = layout.groups.getValue(GroupId("us_lane_1")).bounds
            for ((event, flow) in listOf("p_boundary_2" to "out", "p_boundary_3" to "in")) {
                val c = centre(layout.nodes.getValue(NodeId(event)).bounds)
                c.y shouldBeLessThanOrEqual lane.bottom() + 0.5f
                c.y shouldBeGreaterThanOrEqual lane.top() - 0.5f
                val path = layout.edges.getValue(EdgeId(flow)).path()
                val end = if (flow == "out") path.first() else path.last()
                abs(distance(a = end, b = c) - 16f) shouldBeLessThanOrEqual 0.5f
            }
        }

        // ── Synthetic layouts ────────────────────────────────────────────────

        fun rect(
            x: Float,
            y: Float,
            w: Float,
            h: Float,
        ) = Rect(origin = Point(x = x, y = y), size = Size(width = w, height = h))

        fun synthetic(
            nodes: Map<String, Rect>,
            edges: Map<String, EdgeRoute> = emptyMap(),
        ) = LayoutResult(
            engineId = LayoutEngineId("test"),
            seed = null,
            canvas = Size(width = 600f, height = 600f),
            nodes = nodes.entries.associate { NodeId(it.key) to NodeLayout(bounds = it.value) },
            edges = edges.entries.associate { EdgeId(it.key) to it.value },
            groups = emptyMap(),
        )

        fun boundary(id: String) = BpmnEvent(id = id, position = dev.kuml.bpmn.model.EventPosition.INTERMEDIATE, attachedToRef = "t")

        test("an event without a flow avoids flows that end at both preferred places") {
            val host = rect(100f, 100f, 120f, 60f)
            val elements =
                listOf(
                    BpmnTask(id = "t"),
                    BpmnTask(id = "u"),
                    boundary("e"),
                    SequenceFlow(id = "a", sourceRef = "t", targetRef = "u"),
                    SequenceFlow(id = "b", sourceRef = "u", targetRef = "t"),
                )
            val input =
                synthetic(
                    nodes = mapOf("t" to host, "u" to rect(100f, 300f, 120f, 60f)),
                    edges =
                        mapOf(
                            "a" to EdgeRoute.Direct(source = Point(x = 190f, y = 160f), target = Point(x = 190f, y = 300f)),
                            "b" to EdgeRoute.Direct(source = Point(x = 130f, y = 300f), target = Point(x = 130f, y = 160f)),
                        ),
                )
            val out = BpmnLayoutRefinement.refineProcess(elements = elements, layout = input)
            val c = centre(out.nodes.getValue(NodeId("e")).bounds)
            c.y shouldBe 160f
            abs(c.x - 190f) shouldBeGreaterThanOrEqual 19.9f
            abs(c.x - 130f) shouldBeGreaterThanOrEqual 19.9f
            BpmnLayoutRefinement.refineProcess(elements = elements, layout = out) shouldBe out
        }

        test("a host without finite bounds gets its events at the bottom and no new routes") {
            val elements = listOf(BpmnTask(id = "t"), boundary("e"), SequenceFlow(id = "a", sourceRef = "e", targetRef = "t"))
            val input = synthetic(nodes = mapOf("t" to rect(0f, 0f, Float.NaN, 60f)))
            val out = BpmnLayoutRefinement.refineProcess(elements = elements, layout = input)
            out.nodes[NodeId("e")] shouldNotBe null
            out.edges.keys.shouldBeEmpty()
        }

        test("thousands of events on one activity are placed quickly on the simplified path") {
            val events =
                (0 until 2000).map {
                    BpmnEvent(id = "e$it", name = "E$it", position = dev.kuml.bpmn.model.EventPosition.INTERMEDIATE, attachedToRef = "t")
                }
            val elements = listOf(BpmnTask(id = "t")) + events
            val input = synthetic(nodes = mapOf("t" to rect(100f, 100f, 120f, 60f)))
            val (out, elapsed) = measureTimedValue { BpmnLayoutRefinement.refineProcess(elements = elements, layout = input) }
            (elapsed < 30.seconds) shouldBe true
            out.nodes.size shouldBe events.size + 1
            BpmnLayoutRefinement.refineProcess(elements = elements, layout = out) shouldBe out
        }

        test("a diagram just inside the limits of the full path is refined the same way twice") {
            val events =
                (0 until 990).map {
                    BpmnEvent(id = "e$it", name = "E$it", position = dev.kuml.bpmn.model.EventPosition.INTERMEDIATE, attachedToRef = "t")
                }
            val flows = events.map { SequenceFlow(id = "f${it.id}", sourceRef = it.id, targetRef = "t") }
            val elements = listOf(BpmnTask(id = "t")) + events + flows
            val input = synthetic(nodes = mapOf("t" to rect(100f, 100f, 120f, 60f)))
            val (out, elapsed) = measureTimedValue { BpmnLayoutRefinement.refineProcess(elements = elements, layout = input) }
            (elapsed < 30.seconds) shouldBe true
            BpmnLayoutRefinement.refineProcess(elements = elements, layout = out) shouldBe out
        }

        test("a task as BpmnSubProcess host is collapsed and keeps its marker free") {
            val elements = listOf(BpmnSubProcess(id = "t"), boundary("e"))
            val input = synthetic(nodes = mapOf("t" to rect(100f, 100f, 120f, 60f)))
            val out = BpmnLayoutRefinement.refineProcess(elements = elements, layout = input)
            abs(centre(out.nodes.getValue(NodeId("e")).bounds).x - 160f) shouldBeGreaterThanOrEqual 29.9f
        }
    })
