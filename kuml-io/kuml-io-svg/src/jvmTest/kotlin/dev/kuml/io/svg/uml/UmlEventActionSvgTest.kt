package dev.kuml.io.svg.uml

import dev.kuml.core.dsl.activityDiagram
import dev.kuml.core.model.KumlDiagram
import dev.kuml.io.svg.KumlSvgRenderer
import dev.kuml.io.svg.SampleOutput
import dev.kuml.layout.bridge.UmlContentSizeProvider
import dev.kuml.layout.bridge.UmlLayoutBridge
import dev.kuml.layout.bridge.uml.UmlEventActionGeometry
import dev.kuml.layout.elk.ElkLayoutEngine
import dev.kuml.renderer.theme.core.PlainTheme
import dev.kuml.uml.UmlActivityNode
import dev.kuml.uml.UmlInterruptibleRegion
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.collections.shouldContain
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain

/**
 * UML conformance wave 79: send signal (convex pentagon), accept event (notch on the left) and accept time event
 * (hourglass) in SVG, through DSL, layout bridge, ELK and renderer. The structure is checked, not the bytes; the sample
 * output is for the visual review (PNG next to the SVG).
 */
class UmlEventActionSvgTest :
    FunSpec({
        fun diagram(): KumlDiagram =
            activityDiagram(name = "Order") {
                lateinit var start: UmlActivityNode
                lateinit var handle: UmlActivityNode
                lateinit var cancel: UmlActivityNode
                lateinit var timeout: UmlActivityNode
                lateinit var notify: UmlActivityNode
                lateinit var cancelled: UmlActivityNode
                lateinit var end: UmlActivityNode
                lateinit var region: UmlInterruptibleRegion
                activity(name = "Process order") {
                    start = initial()
                    region =
                        region(name = "R") {
                            handle = action("Handle order")
                            cancel = acceptEvent(signal = "Cancel order")
                            timeout = acceptTimeEvent(name = "Timeout", time = "after 30 days")
                        }
                    notify = sendSignal(name = "Notify customer", signal = "OrderClosed")
                    cancelled = action("Close order")
                    end = activityFinal()
                }
                edge(from = start, to = handle)
                edge(from = handle, to = notify)
                interrupts(region = region, edge = edge(from = cancel, to = cancelled))
                interrupts(region = region, edge = edge(from = timeout, to = cancelled))
                edge(from = cancelled, to = notify)
                edge(from = notify, to = end)
            }

        fun render(d: KumlDiagram): String {
            val graph = UmlLayoutBridge.toLayoutGraph(diagram = d, sizeProvider = UmlContentSizeProvider(diagram = d))
            val layout = ElkLayoutEngine().layout(graph = graph, hints = dev.kuml.layout.LayoutHints.DEFAULT)
            return KumlSvgRenderer.toSvg(diagram = d, layoutResult = layout, theme = PlainTheme())
        }

        fun String.hasText(text: String): Boolean = Regex(">\\s*" + Regex.escape(text) + "\\s*</text>").containsMatchIn(this)

        fun polygon(
            svg: String,
            action: String,
        ): List<Pair<Float, Float>> {
            val tag = Regex("""<polygon [^>]*data-kuml-action="$action"[^>]*>""").find(svg)!!.value
            val points = Regex(""" points="([^"]*)"""").find(tag)!!.groupValues[1]
            return points.split(" ").map { p -> p.split(",").let { it[0].toFloat() to it[1].toFloat() } }
        }

        test("send signal is a convex pentagon with the tip on the right; the signal follows the name") {
            val svg = render(diagram())
            SampleOutput.write(filename = "uml-wave79/event-actions.svg", content = svg)
            val p = polygon(svg, "send-signal")
            p.size shouldBe 5
            val w = p.maxOf { it.first }
            val h = p.maxOf { it.second }
            // The tip: the only point on the right edge, at half height.
            p.filter { it.first == w } shouldBe listOf(w to h / 2f)
            svg.hasText("Notify customer") shouldBe true
            svg.hasText("OrderClosed") shouldBe true
        }

        test("accept event has a notch on the left and shows the signal when it has no own name") {
            val svg = render(diagram())
            val p = polygon(svg, "accept-event")
            p.size shouldBe 5
            val h = p.maxOf { it.second }
            p shouldContain (UmlEventActionGeometry.NOTCH to h / 2f)
            p.count { it.first == 0f } shouldBe 2
            svg.hasText("Cancel order") shouldBe true
        }

        test("accept time event is an hourglass with name and time expression below it") {
            val svg = render(diagram())
            val top = polygon(svg, "accept-time-event")
            top.size shouldBe 3
            svg shouldContain """data-part="hourglass-bottom""""
            svg.hasText("Timeout") shouldBe true
            svg.hasText("after 30 days") shouldBe true
        }

        test("a diagram without event actions renders no event shapes") {
            val d = activityDiagram(name = "Plain") { action("A") }
            render(d).contains("data-kuml-action") shouldBe false
        }
    })
