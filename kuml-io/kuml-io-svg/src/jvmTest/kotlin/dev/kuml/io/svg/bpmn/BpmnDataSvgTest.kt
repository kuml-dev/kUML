package dev.kuml.io.svg.bpmn

import dev.kuml.bpmn.dsl.ProcessBuilder
import dev.kuml.bpmn.dsl.bpmnModel
import dev.kuml.bpmn.model.ProcessDiagram
import dev.kuml.bpmn.model.renderableElements
import dev.kuml.core.model.DiagramType
import dev.kuml.core.model.KumlDiagram
import dev.kuml.io.svg.KumlSvgRenderer
import dev.kuml.io.svg.SampleOutput
import dev.kuml.layout.LayoutHints
import dev.kuml.layout.bridge.bpmn.BpmnContentSizeProvider
import dev.kuml.layout.bridge.bpmn.BpmnLayoutBridge
import dev.kuml.layout.elk.ElkLayoutEngine
import dev.kuml.renderer.theme.core.PlainTheme
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.floats.shouldBeGreaterThanOrEqual
import io.kotest.matchers.floats.shouldBeLessThanOrEqual
import io.kotest.matchers.ints.shouldBeGreaterThan
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain

/** Wave L1d: data associations and data stores in process diagrams. */
class BpmnDataSvgTest :
    FunSpec({
        fun render(block: ProcessBuilder.() -> Unit): Pair<String, List<String>> {
            val model =
                bpmnModel(name = "m") {
                    dataStore(name = "Ledger", id = "ledger")
                    process(id = "p", name = "P", block = block)
                }
            val diagram = ProcessDiagram(name = "d", processId = "p")
            val graph = BpmnLayoutBridge.toLayoutGraph(model = model, diagram = diagram, sizeProvider = BpmnContentSizeProvider(model))
            val layout = ElkLayoutEngine().layout(graph = graph, hints = LayoutHints.DEFAULT)
            val elements = model.renderableElements(diagram)
            val svg =
                KumlSvgRenderer.toSvg(
                    diagram = KumlDiagram(name = "d", type = DiagramType.BPMN_PROCESS, elements = elements),
                    layoutResult = layout,
                )
            val process = model.processes.single()
            return svg to process.dataAssociations.map { it.id } + process.dataObjects.map { it.id } + "ledger"
        }

        fun count(
            svg: String,
            label: String,
        ) = Regex(""">\s*$label\s*</text>""").findAll(svg).count()

        test("a read from a data object and a store is drawn dotted, with arrow heads and labels above the edges") {
            val (svg, ids) =
                render {
                    val start = startEvent()
                    val work = task(name = "Check")
                    sequenceFlow(from = start, to = work)
                    val doc = dataObject(name = "Order")
                    dataAssociation(from = doc, to = work)
                    dataAssociation(from = "ledger", to = work)
                }
            SampleOutput.write(filename = "bpmn/data-read.svg", content = svg)
            ids.forEach { svg shouldContain "id=\"$it\"" }
            svg shouldContain "stroke-dasharray=\"2,3\""
            val edge = PlainTheme().colors.edge.toHex()
            val markers = Regex("""<marker id="bpmn-data-arrow-[^"]*"[^>]*>(.*?)</marker>""").findAll(svg).toList()
            markers.size shouldBe 2
            markers.forEach { it.groupValues[1] shouldContain "stroke=\"$edge\"" }

            val viewBox =
                Regex("""viewBox="([^"]*)"""")
                    .find(svg)!!
                    .groupValues[1]
                    .split(" ")
                    .map { it.toFloat() }
            val lastEdge = svg.lastIndexOf("stroke-dasharray=\"2,3\"")
            for (label in listOf("Order", "Ledger")) {
                // Halo and text, once each: the node renderer must not draw a second label.
                count(svg = svg, label = label) shouldBe 2
                Regex(""">\s*$label\s*</text>""").find(svg)!!.range.first shouldBeGreaterThan lastEdge
                val x =
                    Regex("""<text [^>]*x="([0-9.-]+)"[^>]*>\s*$label\s*</text>""")
                        .find(svg)!!
                        .groupValues[1]
                        .toFloat()
                x shouldBeGreaterThanOrEqual viewBox[0]
                x shouldBeLessThanOrEqual viewBox[0] + viewBox[2]
            }
        }

        test("a boundary event writing to a store") {
            val (svg, ids) =
                render {
                    val start = startEvent()
                    val work = task(name = "Work")
                    val end = endEvent()
                    val late = boundaryEvent(attachedTo = work, name = "Late")
                    val escalate = task(name = "Escalate")
                    sequenceFlow(from = start, to = work)
                    sequenceFlow(from = work, to = end)
                    sequenceFlow(from = late, to = escalate)
                    dataAssociation(from = late, to = "ledger")
                }
            SampleOutput.write(filename = "bpmn/data-boundary.svg", content = svg)
            ids.forEach { svg shouldContain "id=\"$it\"" }
            count(svg = svg, label = "Ledger") shouldBe 2
        }
    })
