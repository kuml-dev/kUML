package dev.kuml.io.svg.bpmn

import dev.kuml.bpmn.model.BpmnEvent
import dev.kuml.bpmn.model.BpmnTask
import dev.kuml.bpmn.model.EventPosition
import dev.kuml.bpmn.model.SequenceFlow
import dev.kuml.core.model.DiagramType
import dev.kuml.core.model.KumlDiagram
import dev.kuml.core.model.KumlElement
import dev.kuml.io.svg.KumlSvgRenderer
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
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.floats.shouldBeLessThanOrEqual
import io.kotest.matchers.ints.shouldBeGreaterThan
import io.kotest.matchers.shouldBe
import io.kotest.matchers.shouldNotBe
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.string.shouldNotContain

/** Wave L1b: event labels drawn above the edges and the condition of a sequence flow as its label. */
class BpmnSymbolLabelSvgTest :
    FunSpec({
        fun render(
            flows: List<SequenceFlow>,
            eventName: String = "Go",
            dark: Boolean = false,
        ): String {
            val elements: List<KumlElement> =
                listOf(BpmnEvent(id = "e", name = eventName, position = EventPosition.START), BpmnTask(id = "t", name = "T")) + flows
            val layout =
                LayoutResult(
                    engineId = LayoutEngineId("test"),
                    seed = null,
                    canvas = Size(width = 200f, height = 300f),
                    nodes =
                        mapOf(
                            NodeId("e") to
                                NodeLayout(bounds = Rect(origin = Point(x = 80f, y = 20f), size = Size(width = 36f, height = 56f))),
                            NodeId("t") to
                                NodeLayout(bounds = Rect(origin = Point(x = 48f, y = 200f), size = Size(width = 100f, height = 60f))),
                        ),
                    edges =
                        flows.associate {
                            EdgeId(it.id) to
                                EdgeRoute.Direct(source = Point(x = 98f, y = 76f), target = Point(x = 98f, y = 200f))
                        },
                    groups = emptyMap(),
                )
            val plain = PlainTheme()
            val theme =
                if (dark) {
                    plain.copy(
                        colors =
                            plain.colors.copy(
                                background = plain.colors.foreground,
                                foreground = plain.colors.background,
                                nodeFill = null,
                            ),
                    )
                } else {
                    plain
                }
            return KumlSvgRenderer.toSvg(
                diagram = KumlDiagram(name = "d", type = DiagramType.BPMN_PROCESS, elements = elements),
                layoutResult = layout,
                theme = theme,
            )
        }

        fun flow(
            name: String? = null,
            condition: String? = null,
        ) = SequenceFlow(id = "f", name = name, sourceRef = "e", targetRef = "t", conditionExpression = condition)

        fun labelGroup(svg: String) = svg.substring(svg.indexOf("""id="e-label"""")).substringBefore("</g>")

        test("the event label is drawn once, after the last edge, with a halo") {
            val svg = render(flows = listOf(flow()))
            svg.split("""id="e-label"""").size shouldBe 2
            svg.indexOf("""id="e-label"""") shouldBeGreaterThan svg.lastIndexOf("""id="f"""")
            Regex(""">\s*Go\s*</text>""").findAll(svg).count() shouldBe 2
            labelGroup(svg) shouldContain "stroke-width=\"3\""
        }

        test("the halo follows the theme") {
            val halo = Regex("""stroke="([^"]+)"""")
            val light = halo.find(labelGroup(render(flows = listOf(flow()))))!!.groupValues[1]
            val dark = halo.find(labelGroup(render(flows = listOf(flow()), dark = true)))!!.groupValues[1]
            dark shouldNotBe light
        }

        test("a condition without a name is shown, with a name only the name") {
            render(flows = listOf(flow(condition = "approved"))) shouldContain "approved"
            val both = render(flows = listOf(flow(name = "yes", condition = "approved")))
            both shouldContain "yes"
            both shouldNotContain "approved"
        }

        test("an edge label reaching past the layout stays inside the view box") {
            val svg = render(flows = listOf(flow(name = "A very long label of the only edge in this diagram")))
            val width = Regex("""viewBox="[^ ]+ [^ ]+ ([^ ]+) """).find(svg)!!.groupValues[1].toFloat()
            (102f + 50 * 7f) shouldBeLessThanOrEqual width
        }

        test("label and condition are escaped") {
            val svg = render(flows = listOf(flow(condition = "a < b && c == \"d\"")), eventName = "<script>&\"")
            svg shouldNotContain "<script>"
            svg shouldContain "&lt;script&gt;"
            svg shouldContain "a &lt; b &amp;&amp; c =="
        }
    })
