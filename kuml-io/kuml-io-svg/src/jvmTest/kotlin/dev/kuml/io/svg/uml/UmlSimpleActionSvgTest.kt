package dev.kuml.io.svg.uml

import dev.kuml.core.dsl.activityDiagram
import dev.kuml.core.model.KumlDiagram
import dev.kuml.io.svg.KumlSvgRenderer
import dev.kuml.io.svg.NoteTones
import dev.kuml.io.svg.SampleOutput
import dev.kuml.layout.LayoutHints
import dev.kuml.layout.bridge.UmlContentSizeProvider
import dev.kuml.layout.bridge.UmlLayoutBridge
import dev.kuml.layout.bridge.uml.UmlSimpleActionGeometry
import dev.kuml.layout.elk.ElkLayoutEngine
import dev.kuml.renderer.theme.core.ElegantTheme
import dev.kuml.renderer.theme.core.KumlBrandTheme
import dev.kuml.renderer.theme.core.KumlColor
import dev.kuml.renderer.theme.core.KumlTheme
import dev.kuml.renderer.theme.core.PlainTheme
import dev.kuml.renderer.theme.core.PlayfulTheme
import dev.kuml.uml.UmlActivityNode
import dev.kuml.uml.UmlActivityNodeKind
import io.kotest.assertions.withClue
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.comparables.shouldBeGreaterThanOrEqualTo
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.string.shouldNotContain

/**
 * Wave D3: the six simple actions in SVG, through DSL, layout bridge, ELK and renderer. The structure is checked, not the
 * bytes; the sample output is for the visual review (PNG next to the SVG).
 */
class UmlSimpleActionSvgTest :
    FunSpec({
        fun diagram(): KumlDiagram =
            activityDiagram(name = "Simple actions") {
                val start = initialNode()
                val create = createObject(classifier = "Order")
                val value = valueSpecification(value = "\"a<b>&c\"", type = "String")
                val self = readSelf(name = "This cart", type = "Cart")
                val broadcast =
                    broadcastSignal(signal = "OrderPlaced") {
                        argument(name = "order", type = "Order")
                        argument(name = "note", type = "String")
                    }
                val destroy = destroyObject(name = "Discard", targetType = "Order", destroyLinks = true, destroyOwnedObjects = true)
                val raise = raiseException(exceptionType = "Failure")
                edge(from = start, to = create)
                edge(from = create, to = value)
                edge(from = value, to = self)
                edge(from = self, to = broadcast)
                edge(from = broadcast, to = destroy)
                edge(from = destroy, to = raise)
            }

        fun render(
            d: KumlDiagram,
            theme: KumlTheme = PlainTheme(),
        ): String {
            val graph = UmlLayoutBridge.toLayoutGraph(diagram = d, sizeProvider = UmlContentSizeProvider(diagram = d))
            val layout = ElkLayoutEngine().layout(graph = graph, hints = LayoutHints.DEFAULT)
            return KumlSvgRenderer.toSvg(diagram = d, layoutResult = layout, theme = theme)
        }

        fun nodeGroup(
            svg: String,
            nodeId: String,
        ): String {
            val start = svg.indexOf("<g id=\"$nodeId\"")
            check(start >= 0) { "no group for $nodeId" }
            return svg.substring(start, svg.indexOf("</g>", start))
        }

        test("each simple action has data-kuml-action, rx=12, a keyword line and no polygon") {
            val d = diagram()
            val svg = render(d)
            SampleOutput.write(filename = "uml-waveD3/simple-actions.svg", content = svg)
            val nodes =
                d.elements.filterIsInstance<UmlActivityNode>().filter {
                    it.kind.ordinal >= UmlActivityNodeKind.CREATE_OBJECT.ordinal
                }
            nodes.size shouldBe 6
            for (n in nodes) {
                val g = nodeGroup(svg, n.id)
                g shouldContain "data-kuml-action=\"${UmlSimpleActionGeometry.dataAttribute(n.kind)}\""
                g shouldContain "rx=\"12\""
                g shouldContain "class=\"kuml-keyword\""
                g shouldContain UmlSimpleActionGeometry.keyword(n.kind)
                g shouldNotContain "<polygon"
            }
        }

        test("pins sit left for input and right for output, and the destroy flags are a body line") {
            val d = diagram()
            val svg = render(d)
            val destroy = d.elements.filterIsInstance<UmlActivityNode>().single { it.kind == UmlActivityNodeKind.DESTROY_OBJECT }
            val g = nodeGroup(svg, destroy.id)
            g shouldContain "data-pin-direction=\"in\""
            g shouldNotContain "data-pin-direction=\"out\""
            g shouldContain "{destroyLinks, destroyOwnedObjects}"
            val create = d.elements.filterIsInstance<UmlActivityNode>().single { it.kind == UmlActivityNodeKind.CREATE_OBJECT }
            nodeGroup(svg, create.id) shouldContain "data-pin-direction=\"out\""
        }

        test("special characters are escaped exactly once") {
            val svg = render(diagram())
            svg shouldContain "&quot;a&lt;b&gt;&amp;c&quot;"
            svg shouldNotContain "&amp;lt;"
            svg shouldNotContain "&amp;amp;"
        }

        test("every theme renders, and the keyword keeps 4.5:1 against the real fill of kuml-action") {
            val themes = listOf(PlainTheme(), ElegantTheme(), PlayfulTheme(), KumlBrandTheme())
            for (theme in themes) {
                val svg = render(diagram(), theme)
                svg shouldContain "data-kuml-action=\"broadcast-signal\""

                fun colour(re: Regex): KumlColor = KumlColor(re.find(svg)!!.groupValues[1].toInt(16))
                val fill = colour(Regex("\\.kuml-action \\{ fill: #([0-9A-Fa-f]{6})"))
                val keyword = colour(Regex("\\.kuml-keyword \\{[^}]*fill: #([0-9A-Fa-f]{6})"))
                withClue("${theme.name}: keyword on action fill") {
                    NoteTones.contrastRatio(a = keyword, b = fill) shouldBeGreaterThanOrEqualTo 4.5
                }
            }
        }
    })
