package dev.kuml.layout.bridge.bpmn

import dev.kuml.bpmn.dsl.ProcessBuilder
import dev.kuml.bpmn.dsl.bpmnModel
import dev.kuml.bpmn.model.BpmnEvent
import dev.kuml.bpmn.model.BpmnModel
import dev.kuml.bpmn.model.BpmnSubProcess
import dev.kuml.bpmn.model.ProcessDiagram
import dev.kuml.bpmn.model.renderableElements
import dev.kuml.layout.EdgeId
import dev.kuml.layout.GroupId
import dev.kuml.layout.LayoutGraph
import dev.kuml.layout.LayoutHints
import dev.kuml.layout.LayoutResult
import dev.kuml.layout.NodeId
import dev.kuml.layout.Point
import dev.kuml.layout.Rect
import dev.kuml.layout.Size
import dev.kuml.layout.bridge.note.segmentIntersectsRect
import dev.kuml.layout.elk.ElkLayoutEngine
import io.kotest.assertions.withClue
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.floats.shouldBeGreaterThan
import io.kotest.matchers.floats.shouldBeGreaterThanOrEqual
import io.kotest.matchers.floats.shouldBeLessThanOrEqual
import io.kotest.matchers.shouldBe
import io.kotest.matchers.shouldNotBe
import kotlin.math.abs
import kotlin.math.sqrt

private class DataRun(
    val model: BpmnModel,
    val graph: LayoutGraph,
    val layout: LayoutResult,
    val again: LayoutResult,
)

private fun dataProcess(
    elementIds: List<String> = emptyList(),
    block: ProcessBuilder.() -> Unit,
): DataRun {
    val model =
        bpmnModel(name = "m") {
            dataStore(name = "Ledger", id = "ledger")
            process(id = "p", name = "P", block = block)
        }
    val diagram = ProcessDiagram(name = "d", processId = "p", elementIds = elementIds)
    val graph = BpmnLayoutBridge.toLayoutGraph(model = model, diagram = diagram, sizeProvider = BpmnContentSizeProvider(model))
    val raw = ElkLayoutEngine().layout(graph = graph, hints = LayoutHints.DEFAULT)
    val elements = model.renderableElements(diagram)
    val layout = BpmnLayoutRefinement.refineProcess(elements = elements, layout = raw)
    return DataRun(
        model = model,
        graph = graph,
        layout = layout,
        again = BpmnLayoutRefinement.refineProcess(elements = elements, layout = layout),
    )
}

private fun DataRun.ids(): List<String> =
    model.processes
        .single()
        .flowNodes
        .map { it.id }

/** Distance of [p] to the outline of the cylinder of a data store in [box]. */
private fun cylinderDistance(
    box: Rect,
    p: Point,
): Float {
    val x = box.origin.x
    val y = box.origin.y
    val cx = x + box.size.width / 2f
    var best = Float.MAX_VALUE

    fun consider(q: Point) {
        best = minOf(best, sqrt((p.x - q.x) * (p.x - q.x) + (p.y - q.y) * (p.y - q.y)))
    }
    for (i in 0..2000) {
        val u = -1f + i / 1000f
        val dy = 7f * sqrt(1f - u * u)
        consider(Point(x = cx + u * 25f, y = y + 7f - dy))
        consider(Point(x = cx + u * 25f, y = y + 43f + dy))
        consider(Point(x = x, y = y + 7f + 36f * i / 2000f))
        consider(Point(x = x + box.size.width, y = y + 7f + 36f * i / 2000f))
    }
    return best
}

/** Distance of [p] to the outline of the 40x55 shape of a data object in [box]. */
private fun documentDistance(
    box: Rect,
    p: Point,
): Float {
    val left = box.origin.x
    val top = box.origin.y
    val right = left + box.size.width
    val bottom = top + 55f
    val dx = maxOf(left - p.x, p.x - right, 0f)
    val dy = maxOf(top - p.y, p.y - bottom, 0f)
    if (dx > 0f || dy > 0f) return sqrt(dx * dx + dy * dy)
    return minOf(abs(p.x - left), abs(p.x - right), abs(p.y - top), abs(p.y - bottom))
}

private fun DataRun.path(id: String): List<Point> = layout.edges.getValue(EdgeId(id)).points()

private fun DataRun.box(id: String): Rect = layout.nodes.getValue(NodeId(id)).bounds

private fun DataRun.assocIds(): List<Pair<String, Pair<String, String>>> =
    model.processes
        .single()
        .dataAssociations
        .map { it.id to (it.sourceRef to it.targetRef) }

private fun DataRun.checkEnds() {
    again shouldBe layout
    for ((id, ends) in assocIds()) {
        val path = path(id)
        for ((end, point) in listOf(ends.first to path.first(), ends.second to path.last())) {
            if (end == "ledger") {
                withClue("$id at store") { cylinderDistance(box = box(end), p = point) shouldBeLessThanOrEqual 0.5f }
            } else if (model.processes
                    .single()
                    .dataObjects
                    .any { it.id == end }
            ) {
                withClue("$id at data object") { documentDistance(box = box(end), p = point) shouldBeLessThanOrEqual 0.5f }
            }
        }
    }
}

class BpmnDataElementTest :
    FunSpec({
        fun readWrite() =
            dataProcess {
                val start = startEvent()
                val read = task(name = "Read")
                val write = task(name = "Write")
                val end = endEvent()
                sequenceFlow(from = start, to = read)
                sequenceFlow(from = read, to = write)
                sequenceFlow(from = write, to = end)
                val doc = dataObject(name = "Order")
                dataAssociation(from = doc, to = read)
                dataAssociation(from = "ledger", to = read)
                dataAssociation(from = write, to = "ledger")
            }

        test("data elements have their own sizes, also through the content size provider") {
            val run = readWrite()
            val sizes = run.graph.nodes.associate { it.id.value to it.intrinsicSize }
            val doc =
                run.model.processes
                    .single()
                    .dataObjects
                    .single()
                    .id
            sizes.getValue("ledger") shouldBe Size(width = 50f, height = 70f)
            sizes.getValue(doc) shouldBe Size(width = 40f, height = 75f)
            val provider = BpmnContentSizeProvider(run.model)
            provider.sizeOf(elementId = "x", elementKind = "BpmnDataStore") shouldBe Size(width = 50f, height = 70f)
        }

        test("sequence flows keep their direction only with data flows, and run downwards") {
            val run = readWrite()
            val (start, read, write) = run.ids()
            run.graph.edges
                .filter { it.hints.keepDirection }
                .size shouldBe 3
            run.box(read).origin.y shouldBeGreaterThan run.box(start).origin.y
            run.box(write).origin.y shouldBeGreaterThan run.box(read).origin.y
            val plain =
                dataProcess {
                    val a = task(name = "A")
                    val b = task(name = "B")
                    sequenceFlow(from = a, to = b)
                }
            plain.graph.edges.none { it.hints.keepDirection } shouldBe true
        }

        test("routes end on the contour of the cylinder and of the document, and refining twice changes nothing") {
            readWrite().checkEnds()
        }

        for (listed in listOf(false, true)) {
            test("associations of a boundary event end on its circle, elementIds listed: $listed") {
                fun build(ids: List<String>) =
                    dataProcess(elementIds = ids) {
                        val start = startEvent()
                        val work = task(name = "Work")
                        val late = boundaryEvent(attachedTo = work, name = "Late")
                        sequenceFlow(from = start, to = work)
                        dataAssociation(from = late, to = "ledger")
                        dataAssociation(from = "ledger", to = late)
                        dataAssociation(from = work, to = late)
                    }
                val all = build(emptyList())
                val ids =
                    if (listed) {
                        all.ids() +
                            all.model.processes
                                .single()
                                .let { p -> (p.dataAssociations.map { it.id }) } +
                            all.model.processes
                                .single()
                                .sequenceFlows
                                .map { it.id }
                    } else {
                        emptyList()
                    }
                val run = build(ids)
                val (_, work, late) = run.ids()
                val event = run.box(late)
                val centre = Point(x = event.origin.x + event.size.width / 2f, y = event.origin.y + event.size.height / 2f)
                for ((id, ends) in run.assocIds()) {
                    if (ends.first == work) {
                        // Host and own boundary event: no loop.
                        run.layout.edges[EdgeId(id)] shouldBe null
                        continue
                    }
                    val point = if (ends.first == late) run.path(id).first() else run.path(id).last()
                    val dx = point.x - centre.x
                    val dy = point.y - centre.y
                    withClue("$id at $point") { abs(sqrt(dx * dx + dy * dy) - 16f) shouldBeLessThanOrEqual 0.5f }
                }
                run.again shouldBe run.layout
            }
        }

        test("a child of an expanded sub-process can write to a store") {
            val run =
                dataProcess {
                    val start = startEvent()
                    var inner = ""
                    val sub = subProcess(name = "Sub", expanded = true) { inner = task(name = "Inner") }
                    sequenceFlow(from = start, to = sub)
                    dataAssociation(from = inner, to = "ledger")
                }
            val id = run.assocIds().single().first
            run.layout.edges[EdgeId(id)] shouldNotBe null
            run.checkEnds()
        }

        test("the label of a data object is below or beside its shape") {
            val run =
                dataProcess {
                    val doc = dataObject(name = "Order")
                    val work = task(name = "Work")
                    dataAssociation(from = doc, to = work)
                }
            val doc =
                run.model.processes
                    .single()
                    .dataObjects
                    .single()
                    .id
            val node = run.layout.nodes.getValue(NodeId(doc))
            val label = node.labels.getValue(BpmnLayoutRefinement.NODE_LABEL_KEY)
            val box = node.bounds
            val below = label.origin.y >= box.origin.y + 55f
            val beside =
                label.origin.x >= box.origin.x + box.size.width || label.origin.x + label.size.width <= box.origin.x
            withClue("$label at $box") { (below || beside) shouldBe true }
            label.origin.y shouldBeGreaterThanOrEqual box.origin.y
        }

        for (title in listOf("Bearbeiten", "Ein ausgesprochen langer Titel des Teilprozesses")) {
            test("a data association into a sub-process runs beside its title: $title") {
                val run =
                    dataProcess {
                        val start = startEvent()
                        var inner = ""
                        val sub =
                            subProcess(name = title, expanded = true) {
                                val first = task(name = "Book")
                                sequenceFlow(from = first, to = task(name = "Check"))
                                inner = first
                            }
                        sequenceFlow(from = start, to = sub)
                        dataAssociation(from = "ledger", to = inner)
                    }
                val sub =
                    run.model.processes
                        .single()
                        .flowNodes
                        .filterIsInstance<BpmnSubProcess>()
                        .single()
                val frame =
                    run.layout.groups
                        .getValue(GroupId(sub.id))
                        .bounds
                val band = subProcessTitle(frame = frame, title = title)
                val path = run.path(run.assocIds().single().first)
                withClue("$path crosses $band") {
                    path.zipWithNext().none { (a, b) -> segmentIntersectsRect(a = a, b = b, r = band) } shouldBe true
                }
                run.again shouldBe run.layout
            }
        }

        test("a data association of a boundary event leaves the circle beside its sequence flow") {
            val run =
                dataProcess {
                    val start = startEvent()
                    val work = task(name = "Work")
                    val end = endEvent()
                    val late = boundaryEvent(attachedTo = work, name = "Late")
                    val handle = task(name = "Handle")
                    sequenceFlow(from = start, to = work)
                    sequenceFlow(from = work, to = end)
                    sequenceFlow(from = late, to = handle)
                    dataAssociation(from = late, to = "ledger")
                }
            val process = run.model.processes.single()
            val late =
                process.flowNodes
                    .filterIsInstance<BpmnEvent>()
                    .single { it.name == "Late" }
                    .id
            val flow = run.path(process.sequenceFlows.single { it.sourceRef == late }.id).first()
            val data = run.path(run.assocIds().single().first).first()
            abs(data.x - flow.x) + abs(data.y - flow.y) shouldBeGreaterThanOrEqual 6f
            val box = run.box(late)
            val dx = data.x - (box.origin.x + box.size.width / 2f)
            val dy = data.y - (box.origin.y + box.size.height / 2f)
            abs(sqrt(dx * dx + dy * dy) - 16f) shouldBeLessThanOrEqual 0.5f
            run.again shouldBe run.layout
        }
    })
