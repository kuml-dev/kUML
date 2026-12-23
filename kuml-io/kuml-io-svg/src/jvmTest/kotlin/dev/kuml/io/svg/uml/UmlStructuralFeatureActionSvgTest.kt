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
import dev.kuml.layout.bridge.uml.UmlStructuralFeatureActionGeometry
import dev.kuml.layout.elk.ElkLayoutEngine
import dev.kuml.renderer.theme.core.ElegantTheme
import dev.kuml.renderer.theme.core.KumlBrandTheme
import dev.kuml.renderer.theme.core.KumlColor
import dev.kuml.renderer.theme.core.KumlTheme
import dev.kuml.renderer.theme.core.PlainTheme
import dev.kuml.renderer.theme.core.PlayfulTheme
import dev.kuml.uml.UmlActivityNode
import dev.kuml.uml.UmlActivityNodeKind
import dev.kuml.uml.isStructuralFeatureAction
import io.kotest.assertions.withClue
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.comparables.shouldBeGreaterThanOrEqualTo
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.string.shouldNotContain

/**
 * Wave D5: the four structural feature actions in SVG, through DSL, layout bridge, ELK and renderer. The structure is
 * checked, not the bytes; the sample output is for the visual review (PNG next to the SVG).
 */
class UmlStructuralFeatureActionSvgTest :
    FunSpec({
        fun diagram(): KumlDiagram =
            activityDiagram(name = "Structural feature actions") {
                lateinit var start: UmlActivityNode
                lateinit var add: UmlActivityNode
                lateinit var drop: UmlActivityNode
                lateinit var replace: UmlActivityNode
                lateinit var read: UmlActivityNode
                lateinit var clear: UmlActivityNode
                activity(name = "Checkout") {
                    start = initial()
                    add = addStructuralFeatureValue(feature = "Order::items", insertAt = true, name = "Add item")
                    drop = removeStructuralFeatureValue(feature = "Order::items", removeDuplicates = true)
                    replace = addStructuralFeatureValue(feature = "Order<x>::tot&l", replaceAll = true)
                    read = readStructuralFeature(feature = "Order::total")
                    clear = clearStructuralFeature(feature = "Order::items", result = true, name = "Empty the cart")
                }
                edge(from = start, to = add)
                edge(from = add, to = drop)
                edge(from = drop, to = replace)
                edge(from = replace, to = read)
                edge(from = read, to = clear)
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

        test("each action has data-kuml-action, data-kuml-feature, rx=12 and a keyword line") {
            val d = diagram()
            val svg = render(d)
            SampleOutput.write(filename = "uml-waveD5/structural-feature-actions.svg", content = svg)
            val nodes = d.elements.filterIsInstance<UmlActivityNode>().filter { it.kind.isStructuralFeatureAction }
            nodes.size shouldBe 5
            for (n in nodes) {
                val g = nodeGroup(svg, n.id)
                g shouldContain "data-kuml-action=\"${UmlStructuralFeatureActionGeometry.dataAttribute(n.kind)}\""
                g shouldContain "data-kuml-feature=\""
                g shouldContain "rx=\"12\""
                g shouldContain "class=\"kuml-keyword\""
                g shouldContain UmlStructuralFeatureActionGeometry.keyword(n.kind)
                g shouldNotContain "<polygon"
            }
        }

        test("the feature line shows Class::feature and the flag; an own action name comes first") {
            val d = diagram()
            val svg = render(d)
            val nodes = d.elements.filterIsInstance<UmlActivityNode>().filter { it.kind.isStructuralFeatureAction }
            nodeGroup(svg, nodes.single { it.isReplaceAll }.id) shouldContain "Order&lt;x&gt;::tot&amp;l {replaceAll}"
            nodeGroup(svg, nodes.single { it.isRemoveDuplicates }.id) shouldContain "Order::items {removeDuplicates}"
            val clear = nodes.single { it.kind == UmlActivityNodeKind.CLEAR_STRUCTURAL_FEATURE }
            val g = nodeGroup(svg, clear.id)
            g shouldContain "Empty the cart"
            g shouldContain "Order::items"
            // Without an action name the feature line is the title and nothing is shown twice.
            val read = nodes.single { it.kind == UmlActivityNodeKind.READ_STRUCTURAL_FEATURE }
            Regex(">\\s*Order::total\\s*<").findAll(nodeGroup(svg, read.id)).count() shouldBe 1
        }

        test("pins sit left for input and right for output") {
            val d = diagram()
            val svg = render(d)
            val nodes = d.elements.filterIsInstance<UmlActivityNode>()
            val read = nodes.single { it.kind == UmlActivityNodeKind.READ_STRUCTURAL_FEATURE }
            nodeGroup(svg, read.id) shouldContain "data-pin-direction=\"out\""
            nodeGroup(svg, read.id) shouldContain "data-pin-direction=\"in\""
            val add = nodes.first { it.kind == UmlActivityNodeKind.ADD_STRUCTURAL_FEATURE_VALUE }
            nodeGroup(svg, add.id) shouldContain "data-pin-direction=\"in\""
            nodeGroup(svg, add.id) shouldNotContain "data-pin-direction=\"out\""
        }

        test("special characters are escaped exactly once") {
            val svg = render(diagram())
            svg shouldContain "Order&lt;x&gt;::tot&amp;l"
            svg shouldNotContain "&amp;lt;"
            svg shouldNotContain "&amp;amp;"
        }

        test("the keyword is not wider than its node") {
            val d = diagram()
            val layout = layoutOf(d)
            val nodes = d.elements.filterIsInstance<UmlActivityNode>().filter { it.kind.isStructuralFeatureAction }
            for (n in nodes) {
                val width =
                    layout.nodes
                        .getValue(NodeId(n.id))
                        .bounds.size.width
                val keyword = UmlStructuralFeatureActionGeometry.keyword(n.kind)
                withClue("${n.kind}: width $width for ${keyword.length} characters") {
                    width shouldBeGreaterThanOrEqualTo keyword.length * 6.5f + 16f
                }
            }
        }

        test("a diagram without structural feature actions has no data-kuml-feature") {
            val d =
                activityDiagram(name = "Plain") {
                    lateinit var a: UmlActivityNode
                    activity(name = "A") { a = action(name = "Work") }
                    edge(from = a, to = a)
                }
            render(d) shouldNotContain "data-kuml-feature"
        }

        test("every theme renders, and keyword and text keep 4.5:1 against the real fill of kuml-action") {
            for (theme in listOf(PlainTheme(), ElegantTheme(), PlayfulTheme(), KumlBrandTheme())) {
                val svg = render(diagram(), theme)
                svg shouldContain "data-kuml-action=\"remove-structural-feature-value\""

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

        test("a hostile 100-node, 200-character feature diagram renders") {
            val long = "C".repeat(200) + "::" + "f".repeat(200)
            val d =
                activityDiagram(name = "Hostile") {
                    activity(name = "A") {
                        repeat(100) { readStructuralFeature(feature = long) }
                    }
                }
            render(d) shouldContain "data-kuml-action=\"read-structural-feature\""
        }
    })
