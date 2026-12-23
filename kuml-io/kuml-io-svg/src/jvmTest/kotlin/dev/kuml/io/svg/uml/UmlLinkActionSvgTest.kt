package dev.kuml.io.svg.uml

import dev.kuml.core.dsl.activityDiagram
import dev.kuml.core.model.KumlDiagram
import dev.kuml.io.svg.KumlSvgRenderer
import dev.kuml.io.svg.NoteTones
import dev.kuml.io.svg.SampleOutput
import dev.kuml.layout.LayoutHints
import dev.kuml.layout.LayoutResult
import dev.kuml.layout.NodeId
import dev.kuml.layout.bridge.UmlContentSizeProvider
import dev.kuml.layout.bridge.UmlLayoutBridge
import dev.kuml.layout.bridge.uml.UmlLinkActionGeometry
import dev.kuml.layout.elk.ElkLayoutEngine
import dev.kuml.renderer.theme.core.ElegantTheme
import dev.kuml.renderer.theme.core.KumlBrandTheme
import dev.kuml.renderer.theme.core.KumlColor
import dev.kuml.renderer.theme.core.KumlTheme
import dev.kuml.renderer.theme.core.PlainTheme
import dev.kuml.renderer.theme.core.PlayfulTheme
import dev.kuml.uml.UmlActivityNode
import dev.kuml.uml.UmlActivityNodeKind
import dev.kuml.uml.isAssociationAction
import io.kotest.assertions.withClue
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.comparables.shouldBeGreaterThanOrEqualTo
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.string.shouldNotContain

/** Wave D6: the four association actions in SVG, through DSL, layout bridge, ELK and renderer; structure, escaping and contrast. */
class UmlLinkActionSvgTest :
    FunSpec({
        fun diagram(): KumlDiagram =
            activityDiagram(name = "Link actions") {
                lateinit var start: UmlActivityNode
                lateinit var create: UmlActivityNode
                lateinit var read: UmlActivityNode
                lateinit var destroy: UmlActivityNode
                lateinit var clear: UmlActivityNode
                activity(name = "Order ownership") {
                    start = initial()
                    create =
                        createLink(association = "Places<&>", name = "Place order") {
                            end(endName = "order", type = "Order", insertAt = true)
                            end(endName = "customer", type = "Customer", replaceAll = true)
                        }
                    read =
                        readLink(
                            association = "Places",
                            open = "customer",
                            openType = "Customer",
                        ) { end(endName = "order", type = "Order") }
                    destroy =
                        destroyLink(association = "Places") {
                            end(endName = "order")
                            end(endName = "customer", destroyDuplicates = true)
                        }
                    clear = clearAssociation(association = "A".repeat(150) + "Tail", objectType = "Customer", name = "Forget")
                }
                edge(from = start, to = create)
                edge(from = create, to = read)
                edge(from = read, to = destroy)
                edge(from = destroy, to = clear)
            }

        fun layoutOf(d: KumlDiagram): LayoutResult {
            val graph = UmlLayoutBridge.toLayoutGraph(diagram = d, sizeProvider = UmlContentSizeProvider(diagram = d))
            return ElkLayoutEngine().layout(graph = graph, hints = LayoutHints.DEFAULT)
        }

        fun render(
            d: KumlDiagram,
            theme: KumlTheme = PlainTheme(),
        ): String = KumlSvgRenderer.toSvg(diagram = d, layoutResult = layoutOf(d), theme = theme)

        fun nodeGroup(
            svg: String,
            nodeId: String,
        ): String {
            val start = svg.indexOf("<g id=\"$nodeId\"")
            check(start >= 0) { "no group for $nodeId" }
            return svg.substring(start, svg.indexOf("</g>", start))
        }

        fun actions(d: KumlDiagram) = d.elements.filterIsInstance<UmlActivityNode>().filter { it.kind.isAssociationAction }

        test("each action has data-kuml-action, data-kuml-association, rx=12, a keyword line and pins") {
            val d = diagram()
            val svg = render(d)
            SampleOutput.write(filename = "uml-waveD6/link-actions.svg", content = svg)
            actions(d).size shouldBe 4
            for (n in actions(d)) {
                val g = nodeGroup(svg, n.id)
                g shouldContain "data-kuml-action=\"${UmlLinkActionGeometry.dataAttribute(n.kind)}\""
                g shouldContain "data-kuml-association=\""
                g shouldContain "rx=\"12\""
                g shouldContain "class=\"kuml-keyword\""
                g shouldContain UmlLinkActionGeometry.keyword(n.kind)
                g shouldNotContain "<polygon"
            }
            nodeGroup(svg, actions(d).first { it.kind == UmlActivityNodeKind.READ_LINK }.id) shouldContain "data-pin-direction=\"out\""
        }

        test("the association line shows the name, flags and the open end; link ends are in an attribute, unshortened and escaped") {
            val d = diagram()
            val svg = render(d)
            val create = actions(d).first { it.kind == UmlActivityNodeKind.CREATE_LINK }
            val g = nodeGroup(svg, create.id)
            g shouldContain "Place order"
            g shouldContain "Places&lt;&amp;&gt; {customer: replaceAll}"
            g shouldContain
                "data-kuml-link-ends=\"order=${create.id}.order@${create.id}.order.insertAt;customer=${create.id}.customer!replaceAll\""
            g shouldContain "data-kuml-association=\"Places&lt;&amp;&gt;\""
            nodeGroup(svg, actions(d).first { it.kind == UmlActivityNodeKind.READ_LINK }.id) shouldContain "Places::customer"
            nodeGroup(svg, actions(d).first { it.kind == UmlActivityNodeKind.CLEAR_ASSOCIATION }.id) shouldNotContain "data-kuml-link-ends"
        }

        test("a long association name is shortened in the text but not in the attribute") {
            val d = diagram()
            val svg = render(d)
            val clear = actions(d).first { it.kind == UmlActivityNodeKind.CLEAR_ASSOCIATION }
            val g = nodeGroup(svg, clear.id)
            g shouldContain "data-kuml-association=\"${"A".repeat(150)}Tail\""
            g shouldContain "…"
        }

        test("special characters are escaped exactly once") {
            val svg = render(diagram())
            svg shouldNotContain "&amp;lt;"
            svg shouldNotContain "&amp;amp;"
            svg shouldNotContain "Places<&>"
        }

        test("nodes do not overlap and the keyword is not wider than its node") {
            val d = diagram()
            val layout = layoutOf(d)
            val rects = actions(d).map { layout.nodes.getValue(NodeId(it.id)).bounds }
            for (i in rects.indices) {
                for (j in i + 1 until rects.size) {
                    val a = rects[i]
                    val b = rects[j]
                    val overlap =
                        a.origin.x < b.origin.x + b.size.width &&
                            b.origin.x < a.origin.x + a.size.width &&
                            a.origin.y < b.origin.y + b.size.height &&
                            b.origin.y < a.origin.y + a.size.height
                    withClue("nodes $i and $j") { overlap shouldBe false }
                }
            }
            for (n in actions(d)) {
                val width =
                    layout.nodes
                        .getValue(NodeId(n.id))
                        .bounds.size.width
                val keyword = UmlLinkActionGeometry.keyword(n.kind)
                withClue("${n.kind}: width $width for ${keyword.length} characters") {
                    width shouldBeGreaterThanOrEqualTo keyword.length * 6.5f + 16f
                }
            }
        }

        test("a diagram without association actions has no data-kuml-association") {
            val d =
                activityDiagram(name = "Plain") {
                    lateinit var a: UmlActivityNode
                    activity(name = "A") { a = action(name = "Work") }
                    edge(from = a, to = a)
                }
            render(d) shouldNotContain "data-kuml-association"
        }

        test("every theme renders, and keyword and text keep 4.5:1 against the real fill of kuml-action") {
            for (theme in listOf(PlainTheme(), ElegantTheme(), PlayfulTheme(), KumlBrandTheme())) {
                val svg = render(diagram(), theme)
                svg shouldContain "data-kuml-action=\"destroy-link\""

                fun colour(re: Regex): KumlColor = KumlColor(re.find(svg)!!.groupValues[1].toInt(16))
                val fill = colour(Regex("\\.kuml-action \\{ fill: #([0-9A-Fa-f]{6})"))
                val keyword = colour(Regex("\\.kuml-keyword \\{[^}]*fill: #([0-9A-Fa-f]{6})"))
                val title = colour(Regex("\\.kuml-title \\{[^}]*fill: #([0-9A-Fa-f]{6})"))
                val body = colour(Regex("\\.kuml-body \\{[^}]*fill: #([0-9A-Fa-f]{6})"))
                withClue("${theme.name}: keyword") { NoteTones.contrastRatio(a = keyword, b = fill) shouldBeGreaterThanOrEqualTo 4.5 }
                withClue("${theme.name}: title") { NoteTones.contrastRatio(a = title, b = fill) shouldBeGreaterThanOrEqualTo 4.5 }
                withClue("${theme.name}: body") { NoteTones.contrastRatio(a = body, b = fill) shouldBeGreaterThanOrEqualTo 4.5 }
            }
        }

        test("a hostile node with 8 ends and a 200-character association renders") {
            val long = "C".repeat(200)
            val d =
                activityDiagram(name = "Hostile") {
                    activity(name = "A") {
                        repeat(20) {
                            createLink(association = long) {
                                (1..8).forEach { i -> end(endName = "e$i" + "x".repeat(100), insertAt = true) }
                            }
                        }
                    }
                }
            render(d) shouldContain "data-kuml-action=\"create-link\""
        }
    })
