package dev.kuml.io.svg.uml

import dev.kuml.core.dsl.activityDiagram
import dev.kuml.core.model.KumlDiagram
import dev.kuml.io.svg.KumlSvgRenderer
import dev.kuml.io.svg.SampleOutput
import dev.kuml.layout.LayoutHints
import dev.kuml.layout.bridge.UmlContentSizeProvider
import dev.kuml.layout.bridge.UmlEmbeddedActionView
import dev.kuml.layout.bridge.UmlLayoutBridge
import dev.kuml.layout.elk.ElkLayoutEngine
import dev.kuml.renderer.theme.core.PlainTheme
import dev.kuml.uml.UmlActivityNode
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.string.shouldNotContain
import javax.xml.parsers.DocumentBuilderFactory

/** Wave D8: value pins and action input pins in SVG through DSL, layout bridge, ELK and renderer. */
class UmlValuePinSvgTest :
    FunSpec({
        fun build(
            rate: String = "0.1",
            extra: (dev.kuml.uml.dsl.ActionPinScope.() -> Unit)? = null,
        ): KumlDiagram =
            activityDiagram(name = "Pricing") {
                lateinit var start: UmlActivityNode
                lateinit var discount: UmlActivityNode
                lateinit var end: UmlActivityNode
                activity(name = "Price order") {
                    val subtotal = variable(name = "subtotal", type = "Money")
                    val shipping = variable(name = "shipping", type = "Money")
                    start = initial()
                    discount =
                        action(name = "Apply discount") {
                            valuePin(name = "rate", value = rate, type = "Real")
                            actionInputPin(name = "total", type = "Money") {
                                action(name = "Add") {
                                    actionInputPin(name = "a", type = "Money") { readVariable(variable = subtotal) }
                                    actionInputPin(name = "b", type = "Money") { readVariable(variable = shipping) }
                                    outputPin(name = "sum", type = "Money")
                                }
                            }
                            outputPin(name = "price", type = "Money")
                            extra?.invoke(this)
                        }
                    end = activityFinal()
                }
                edge(from = start, to = discount)
                edge(from = discount, to = end)
            }

        fun render(d: KumlDiagram): String {
            val graph = UmlLayoutBridge.toLayoutGraph(diagram = d, sizeProvider = UmlContentSizeProvider(diagram = d))
            val layout =
                ElkLayoutEngine().layout(
                    graph = graph,
                    hints = LayoutHints.DEFAULT.copy(direction = UmlLayoutBridge.expansionFlowOf(d)),
                )
            return KumlSvgRenderer.toSvg(diagram = d, layoutResult = layout, theme = PlainTheme())
        }

        test("value and action input pins are drawn with their expression and kind") {
            val svg = render(build())
            DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(svg.byteInputStream())
            svg shouldContain "rate : Real = 0.1"
            svg shouldContain "total : Money = Add(subtotal, shipping)"
            svg shouldContain "data-pin-kind=\"value\""
            svg shouldContain "data-pin-kind=\"action-input\""
            svg shouldContain "kuml-value-pin"
            svg shouldContain "kuml-action-input-pin"
            SampleOutput.write(filename = "uml-value-pins/value-pins.svg", content = svg)
        }

        test("the owned actions are not drawn on their own") {
            val d = build()
            val svg = render(d)
            val owned = d.elements.filterIsInstance<UmlActivityNode>().filter { it.kind != dev.kuml.uml.UmlActivityNodeKind.INITIAL }
            svg shouldContain "Apply discount"
            // the Add action and the two variable reads have no shape: only their text in the pin label shows
            Regex("<g id=\"[^\"]*read[^\"]*\"").findAll(svg).count() shouldBe 0
            Regex("<g id=\"[^\"]*Add[^\"]*\"").findAll(svg).count() shouldBe 0
            (owned.size >= 4) shouldBe true
            UmlEmbeddedActionView
                .apply(d)
                .elements
                .filterIsInstance<UmlActivityNode>()
                .size shouldBe 4 - 3 + 2
        }

        test("a long value is shortened and the tooltip keeps the full text") {
            val svg = render(build(rate = "x".repeat(120)))
            svg shouldContain "rate : Real = " + "x".repeat(39) + "\u2026"
            Regex("<title>\\s*rate : Real = x{120}\\s*</title>").containsMatchIn(svg) shouldBe true
        }

        test("a hostile value is escaped exactly once") {
            val svg = render(build(rate = "<script>alert('x')</script> & \"q\""))
            DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(svg.byteInputStream())
            svg shouldNotContain "<script>"
            svg shouldNotContain "&amp;amp;"
            svg shouldNotContain "&amp;lt;"
            svg shouldContain "&lt;script&gt;"
        }

        test("the owner action grows with the pin label") {
            fun width(svg: String): Double {
                val g = svg.indexOf("Apply discount")
                check(g >= 0)
                val rect =
                    Regex("<rect[^>]*class=\"kuml-action kuml-shape\"[^>]*").find(svg) ?: Regex("<rect[^>]*width=\"([0-9.]+)\"").find(svg)!!
                return Regex("width=\"([0-9.]+)\"").find(rect.value)!!.groupValues[1].toDouble()
            }
            val plain =
                activityDiagram(name = "P") {
                    activity(name = "A") { action(name = "Apply discount") { outputPin(name = "price", type = "Money") } }
                }
            // the same action with a value pin is at least as wide as without
            val withPin =
                activityDiagram(name = "P") {
                    activity(name = "A") {
                        action(name = "Apply discount") {
                            valuePin(name = "rate", value = "0.123456789", type = "Real")
                            outputPin(name = "price", type = "Money")
                        }
                    }
                }
            (width(render(withPin)) >= width(render(plain))) shouldBe true
        }
    })
