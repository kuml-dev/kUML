package dev.kuml.vaultexamples

import dev.kuml.bpmn.model.BpmnEvent
import dev.kuml.bpmn.model.BpmnGateway
import dev.kuml.bpmn.model.CollaborationDiagram
import dev.kuml.bpmn.model.ProcessDiagram
import dev.kuml.core.model.DiagramType
import dev.kuml.core.model.KumlDiagram
import dev.kuml.io.svg.KumlSvgRenderer
import dev.kuml.layout.EdgeRoute
import dev.kuml.layout.GroupId
import dev.kuml.layout.LayoutResult
import dev.kuml.layout.NodeId
import dev.kuml.layout.Point
import dev.kuml.layout.Rect
import dev.kuml.layout.bridge.bpmn.BpmnLayoutRefinement
import io.kotest.assertions.withClue
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.floats.shouldBeGreaterThanOrEqual
import io.kotest.matchers.floats.shouldBeLessThanOrEqual
import io.kotest.matchers.shouldBe
import kotlin.math.abs
import kotlin.math.sqrt

/** Wave L1b geometry invariants of the refined BPMN layouts on real ELK output (rectangles only, no font metrics). */
class BpmnLayoutGeometryTest :
    FunSpec({
        val examples = VaultExampleLoader.loadFromClasspath().associateBy { it.fileName.substringBefore(' ') }

        class Refined(
            val raw: LayoutResult,
            val layout: LayoutResult,
            val again: LayoutResult,
            val symbols: Map<String, Boolean>,
            val messageTargets: Map<String, String>,
        )

        fun refine(script: String): Refined {
            val (extracted, raw) = VaultExampleRenderer.bpmnLayoutOf(script)!!
            val model = extracted.model
            val once: (LayoutResult) -> LayoutResult =
                when (val diagram = extracted.diagram) {
                    is ProcessDiagram -> { input ->
                        BpmnLayoutRefinement.refineProcess(
                            elements = model.processes.first { it.id == diagram.processId }.renderableElements(),
                            layout = input,
                        )
                    }
                    is CollaborationDiagram -> { input ->
                        BpmnLayoutRefinement.refineCollaboration(model = model, diagram = diagram, layout = input)
                    }
                    else -> error("unsupported")
                }
            val layout = once(raw)
            val symbols =
                model.processes
                    .flatMap { p -> p.renderableElements() }
                    .filter { it is BpmnEvent || it is BpmnGateway }
                    .associate { it.id to (it is BpmnGateway) }
            val targets = model.collaborations.flatMap { it.messageFlows }.associate { it.id to it.targetRef }
            return Refined(raw = raw, layout = layout, again = once(layout), symbols = symbols, messageTargets = targets)
        }

        fun points(r: EdgeRoute): List<Point> =
            when (r) {
                is EdgeRoute.Direct -> listOf(r.source, r.target)
                is EdgeRoute.OrthogonalRounded -> listOf(r.source) + r.waypoints + listOf(r.target)
                is EdgeRoute.TreeRounded -> listOf(r.source) + r.waypoints + listOf(r.target)
                is EdgeRoute.Bezier -> listOf(r.source) + r.controlPoints + listOf(r.target)
            }

        fun Rect.right() = origin.x + size.width

        fun Rect.bottom() = origin.y + size.height

        fun Rect.hits(o: Rect) =
            origin.x < o.right() - 0.01f &&
                o.origin.x < right() - 0.01f &&
                origin.y < o.bottom() - 0.01f &&
                o.origin.y < bottom() - 0.01f

        fun labelsOf(layout: LayoutResult) =
            layout.nodes.entries.mapNotNull { (id, n) -> n.labels[BpmnLayoutRefinement.NODE_LABEL_KEY]?.let { id.value to it } }

        /** Inside the canvas, labels clear of labels and nodes and inside their frames, refinement idempotent. */
        fun checkCommon(r: Refined) {
            val l = r.layout
            val rects = l.nodes.values.map { it.bounds } + labelsOf(l).map { it.second } + l.groups.values.map { it.bounds }
            for (rect in rects) {
                rect.origin.x shouldBeGreaterThanOrEqual -0.01f
                rect.origin.y shouldBeGreaterThanOrEqual -0.01f
                rect.right() shouldBeLessThanOrEqual l.canvas.width + 0.01f
                rect.bottom() shouldBeLessThanOrEqual l.canvas.height + 0.01f
            }
            val labels = labelsOf(l)
            val groupIds =
                l.groups.keys
                    .map { it.value }
                    .toSet()
            val hits = mutableListOf<String>()
            for ((id, box) in labels) {
                labels.filter { it.first > id && box.hits(it.second) }.forEach { hits += "label $id on label ${it.first}" }
                l.nodes
                    .filter { it.key.value != id && it.key.value !in groupIds && box.hits(it.value.bounds) }
                    .forEach { hits += "label $id on node ${it.key.value}" }
            }
            // A label stays inside every frame (sub-process, pool, lane) that holds its symbol.
            for ((id, box) in labels) {
                val node = l.nodes.getValue(NodeId(id)).bounds
                val cx = node.origin.x + node.size.width / 2f
                val cy = node.origin.y + node.size.height / 2f
                for ((groupId, group) in l.groups) {
                    val f = group.bounds
                    if (cx < f.origin.x || cx > f.right() || cy < f.origin.y || cy > f.bottom()) continue
                    val inside =
                        box.origin.x >= f.origin.x - 0.01f &&
                            box.origin.y >= f.origin.y - 0.01f &&
                            box.right() <= f.right() + 0.01f &&
                            box.bottom() <= f.bottom() + 0.01f
                    if (!inside) hits += "label $id leaves ${groupId.value}"
                }
            }
            hits.joinToString() shouldBe ""
            r.again shouldBe l
        }

        /** Every route end at an event or gateway lies on its contour. */
        fun checkContours(
            r: Refined,
            ends: Map<String, Pair<String, String>>,
        ) {
            for ((edgeId, route) in r.layout.edges) {
                val (source, target) = ends[edgeId.value] ?: continue
                for ((nodeId, p) in listOf(source to points(route).first(), target to points(route).last())) {
                    val gateway = r.symbols[nodeId] ?: continue
                    val b = r.layout.nodes[NodeId(nodeId)]?.bounds ?: continue
                    val cx = b.origin.x + b.size.width / 2f
                    val distance =
                        if (gateway) {
                            abs(abs(p.x - cx) / (b.size.width / 2f) + abs(p.y - (b.origin.y + 25f)) / 25f - 1f) * 20f
                        } else {
                            val dy = p.y - (b.origin.y + 18f)
                            abs(sqrt((p.x - cx) * (p.x - cx) + dy * dy) - 16f)
                        }
                    withClue("$edgeId at $nodeId") { distance shouldBeLessThanOrEqual 0.5f }
                }
            }
        }

        fun endsOf(script: String): Map<String, Pair<String, String>> {
            val model = VaultExampleRenderer.bpmnLayoutOf(script)!!.first.model
            val flows = model.processes.flatMap { p -> p.renderableElements() }.filterIsInstance<dev.kuml.bpmn.model.SequenceFlow>()
            return flows.associate { it.id to (it.sourceRef to it.targetRef) } +
                model.collaborations.flatMap { it.messageFlows }.associate { it.id to (it.sourceRef to it.targetRef) }
        }

        fun fixedIds32() =
            examples.getValue("32").kumlScript.replace(
                """contains("p_supplier_task_2", "p_supplier_end_1")""",
                """contains("p_supplier_task_2", "p_supplier_task_3", "p_supplier_end_4")""",
            )

        val stress =
            """
            import dev.kuml.bpmn.dsl.*
            import dev.kuml.bpmn.model.*

            bpmnModel(name = "Stress") {
                process(id = "p", name = "P") {
                    val start = startEvent(name = "A very long name of the start event that needs a lot of room to be read")
                    val gw = gateway(type = GatewayType.EXCLUSIVE, name = "Is this a long question for a gateway to ask?")
                    val a = task(name = "A")
                    val b = task(name = "B")
                    val endA = endEvent(name = "Finished with the first of the two possible outcomes of this process")
                    val endB = endEvent(name = "B done")
                    sequenceFlow(from = start, to = gw)
                    sequenceFlow(from = gw, to = a, condition = "amount > 1000 && region == 'EU'")
                    sequenceFlow(from = gw, to = b, name = "else")
                    sequenceFlow(from = a, to = endA)
                    sequenceFlow(from = b, to = endB)
                }
                collaboration(name = "C", id = "c") {
                    pool(name = "A pool with a remarkably long title", id = "pool") {
                        process(processId = "p")
                        lane(name = "First lane with a long title") { contains("p_start_1", "p_gw_1") }
                    }
                    blackBoxPool(name = "An external partner with a long name", id = "ext")
                }
                collaborationDiagram(name = "Stress", collaborationId = "c")
            }
            """.trimIndent()

        for (name in listOf("30", "31", "32", "32fixed", "stress")) {
            test("$name: canvas, labels, contours and idempotence") {
                val script =
                    when (name) {
                        "32fixed" -> fixedIds32()
                        "stress" -> stress
                        else -> examples.getValue(name).kumlScript
                    }
                val refined = refine(script)
                checkCommon(refined)
                checkContours(r = refined, ends = endsOf(script))
            }
        }

        /** Height to width of the drawn SVG, i.e. with canvas margins and frame. */
        fun drawnRatio(script: String): Float {
            val (extracted, raw) = VaultExampleRenderer.bpmnLayoutOf(script)!!
            val model = extracted.model
            val svg =
                when (val diagram = extracted.diagram) {
                    is ProcessDiagram ->
                        KumlSvgRenderer.toSvg(
                            diagram =
                                KumlDiagram(
                                    name = diagram.name,
                                    type = DiagramType.BPMN_PROCESS,
                                    elements = model.processes.first { it.id == diagram.processId }.renderableElements(),
                                ),
                            layoutResult = raw,
                        )
                    is CollaborationDiagram -> KumlSvgRenderer.toSvg(model = model, diagram = diagram, layoutResult = raw)
                    else -> error("unsupported")
                }
            val (_, _, width, height) =
                Regex("""viewBox="([^"]*)"""")
                    .find(svg)!!
                    .groupValues[1]
                    .split(" ")
                    .map { it.toFloat() }
            return height / width
        }

        test("30 to 32: the drawn height to width ratio stays within 5.0 and is not worse than before the wave") {
            // Ratios of the drawn SVG before wave L1b.
            for ((name, before) in listOf("30" to 3.8f, "31" to 4.35f, "32" to 5.0f)) {
                val ratio = drawnRatio(examples.getValue(name).kumlScript)
                withClue("$name ratio $ratio") { ratio shouldBeLessThanOrEqual before }
            }
        }

        test("32: black box pool is tall enough, its message flow ends on the frame and all pools share their sides") {
            val r = refine(fixedIds32())
            val carrier =
                r.layout.groups
                    .getValue(GroupId("pool_carrier"))
                    .bounds
            carrier.size.height shouldBeGreaterThanOrEqual 90f
            val flow =
                r.messageTargets.entries
                    .first { it.value == "pool_carrier" }
                    .key
            val end =
                points(
                    r.layout.edges.entries
                        .first { it.key.value == flow }
                        .value,
                ).last()
            end.y shouldBe carrier.origin.y

            val pools =
                listOf("pool_customer", "pool_supplier", "pool_carrier").map {
                    r.layout.groups
                        .getValue(GroupId(it))
                        .bounds
                }
            pools.map { it.origin.x }.distinct().size shouldBe 1
            pools.map { it.right() }.distinct().size shouldBe 1

            val supplier =
                r.layout.groups
                    .getValue(GroupId("pool_supplier"))
                    .bounds
            val lanes =
                listOf("pool_supplier_lane_1", "pool_supplier_lane_2").map {
                    r.layout.groups
                        .getValue(GroupId(it))
                        .bounds
                }
            lanes[0].origin.y shouldBe supplier.origin.y
            lanes[0].bottom() shouldBe lanes[1].origin.y
            abs(lanes[1].bottom() - supplier.bottom()) shouldBeLessThanOrEqual 0.01f
            lanes.forEach { it.origin.x shouldBe supplier.origin.x + 30f }
        }

        test("32: content and labels stay right of the title column") {
            val r = refine(examples.getValue("32").kumlScript)
            val supplier =
                r.layout.groups
                    .getValue(GroupId("pool_supplier"))
                    .bounds
            val inside =
                r.layout.nodes.filter { it.key.value.startsWith("p_supplier") }.flatMap { (_, n) ->
                    listOf(n.bounds) + n.labels.values
                }
            inside.forEach { it.origin.x shouldBeGreaterThanOrEqual supplier.origin.x + 58f - 0.01f }
        }
    })
