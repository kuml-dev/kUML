package dev.kuml.io.svg.uml

import dev.kuml.core.dsl.activityDiagram
import dev.kuml.core.model.KumlDiagram
import dev.kuml.io.svg.KumlSvgRenderer
import dev.kuml.io.svg.SampleOutput
import dev.kuml.layout.bridge.UmlContentSizeProvider
import dev.kuml.layout.bridge.UmlLayoutBridge
import dev.kuml.layout.elk.ElkLayoutEngine
import dev.kuml.renderer.theme.core.PlainTheme
import dev.kuml.uml.UmlActivityNode
import dev.kuml.uml.UmlInterruptibleRegion
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.string.shouldNotContain

/** Wave D1: data store node and exception handler in SVG, through DSL, layout bridge, ELK and renderer. */
class UmlDataStoreHandlerSvgTest :
    FunSpec({
        fun payment(types: List<String> = listOf("PaymentDeclined")): KumlDiagram =
            activityDiagram(name = "Payment") {
                lateinit var start: UmlActivityNode
                lateinit var pay: UmlActivityNode
                lateinit var ship: UmlActivityNode
                lateinit var fail: UmlActivityNode
                lateinit var orders: UmlActivityNode
                lateinit var end: UmlActivityNode
                activity(name = "Checkout") {
                    start = initial()
                    pay = action("Charge card")
                    ship = action("Ship order")
                    orders = dataStore("Orders")
                    fail = action(name = "Cancel order") { inputPin(name = "error", type = "PaymentError") }
                    end = activityFinal()
                    exceptionHandler(protectedNode = pay, handlerBody = fail, exceptionTypes = types)
                }
                edge(from = start, to = pay)
                edge(from = pay, to = ship)
                edge(from = ship, to = orders, objectFlow = true)
                edge(from = orders, to = end, objectFlow = true)
            }

        fun render(d: KumlDiagram): String {
            val graph = UmlLayoutBridge.toLayoutGraph(diagram = d, sizeProvider = UmlContentSizeProvider(diagram = d))
            val layout = ElkLayoutEngine().layout(graph = graph, hints = dev.kuml.layout.LayoutHints.DEFAULT)
            return KumlSvgRenderer.toSvg(diagram = d, layoutResult = layout, theme = PlainTheme())
        }

        test("a data store is a rectangle with the stereotype line and a node marker") {
            val svg = render(payment())
            SampleOutput.write(filename = "uml-waveD1/datastore-handler.svg", content = svg)
            svg shouldContain """data-kuml-node="datastore""""
            Regex(">\\s*«datastore»\\s*</text>").containsMatchIn(svg) shouldBe true
            Regex(">\\s*Orders\\s*</text>").containsMatchIn(svg) shouldBe true
        }

        test("a handler is a zigzag path with an arrowhead, a title and the type as label; no bolt") {
            val svg = render(payment())
            svg shouldContain "kuml-exception-handler "
            svg shouldContain "kuml-exception-handler-arrow"
            svg shouldContain "id=\"umlHandler:handler:"
            Regex(
                "<title>\\s*exception handler: Charge card -&gt; Cancel order \\(PaymentDeclined\\)\\s*</title>",
            ).containsMatchIn(svg) shouldBe
                true
            Regex(">\\s*PaymentDeclined\\s*</text>").containsMatchIn(svg) shouldBe true
            svg shouldNotContain "kuml-interrupt-bolt"
            // The zigzag adds points: more than the two or three of a plain edge.
            val d = Regex("""class="kuml-exception-handler kuml-edge"""").find(svg)
            (d != null) shouldBe true
            val path = Regex("""<path d="([^"]*)" fill="none" class="kuml-exception-handler kuml-edge"""").find(svg)!!.groupValues[1]
            (path.count { it == 'L' } >= 6) shouldBe true
        }

        test("a long type list is shortened in the label and complete in the title") {
            val types = listOf("A".repeat(30), "B".repeat(30))
            val svg = render(payment(types))
            svg shouldContain "Charge card -&gt; Cancel order (${types.joinToString(", ")})"
            svg shouldContain ("A".repeat(30) + ", " + "B".repeat(7) + "…")
        }

        test("a diagram without handlers and data stores draws neither") {
            val svg = render(activityDiagram(name = "Plain") { action("A") })
            svg shouldNotContain "kuml-exception-handler"
            svg shouldNotContain "datastore"
        }

        test("a handler and an interrupting edge in one diagram: bolt and zigzag are both there and distinct") {
            lateinit var region: UmlInterruptibleRegion
            val d =
                activityDiagram(name = "Both") {
                    lateinit var start: UmlActivityNode
                    lateinit var work: UmlActivityNode
                    lateinit var cancel: UmlActivityNode
                    lateinit var closed: UmlActivityNode
                    lateinit var fail: UmlActivityNode
                    activity(name = "A") {
                        start = initial()
                        region =
                            region(name = "R") {
                                work = action("Work")
                                cancel = acceptEvent(signal = "Cancel")
                            }
                        closed = action("Closed")
                        fail = action(name = "Recover") { inputPin(name = "e") }
                        exceptionHandler(protectedNode = work, handlerBody = fail, exceptionTypes = listOf("Failure"))
                    }
                    edge(from = start, to = work)
                    edge(from = work, to = closed)
                    interrupts(region = region, edge = edge(from = cancel, to = closed))
                }
            val svg = render(d)
            SampleOutput.write(filename = "uml-waveD1/handler-and-bolt.svg", content = svg)
            svg shouldContain "kuml-interrupt-bolt"
            svg shouldContain "kuml-exception-handler "
            (svg.indexOf("kuml-exception-handler ") < svg.indexOf("kuml-interrupt-bolt")) shouldBe true
        }
    })
