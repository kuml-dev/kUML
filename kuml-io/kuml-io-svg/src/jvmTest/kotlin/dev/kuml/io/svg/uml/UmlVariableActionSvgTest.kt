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
import dev.kuml.layout.bridge.uml.UmlVariableActionGeometry
import dev.kuml.layout.elk.ElkLayoutEngine
import dev.kuml.renderer.theme.core.ElegantTheme
import dev.kuml.renderer.theme.core.KumlBrandTheme
import dev.kuml.renderer.theme.core.KumlColor
import dev.kuml.renderer.theme.core.KumlTheme
import dev.kuml.renderer.theme.core.PlainTheme
import dev.kuml.renderer.theme.core.PlayfulTheme
import dev.kuml.uml.UmlActivityNode
import dev.kuml.uml.UmlActivityNodeKind
import dev.kuml.uml.isVariableAction
import io.kotest.assertions.withClue
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.comparables.shouldBeGreaterThanOrEqualTo
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.string.shouldNotContain

/**
 * Wave D4: the four variable actions and the variables line of the frame in SVG, through DSL, layout bridge, ELK and
 * renderer. The structure is checked, not the bytes; the sample output is for the visual review (PNG next to the SVG).
 */
class UmlVariableActionSvgTest :
    FunSpec({
        fun diagram(): KumlDiagram =
            activityDiagram(name = "Variable actions") {
                lateinit var start: UmlActivityNode
                lateinit var add: UmlActivityNode
                lateinit var drop: UmlActivityNode
                lateinit var replace: UmlActivityNode
                lateinit var read: UmlActivityNode
                lateinit var clear: UmlActivityNode
                activity(name = "Checkout") {
                    val items = variable(name = "items", type = "Item", multiplicity = "0..*", ordered = true, unique = false)
                    val total = variable(name = "total<x>&y", type = "Integer")
                    start = initial()
                    add = addVariableValue(variable = items, insertAt = true, name = "Add item")
                    drop = removeVariableValue(variable = items, removeDuplicates = true)
                    replace = addVariableValue(variable = total, replaceAll = true)
                    read = readVariable(variable = total)
                    clear = clearVariable(variable = items, name = "Empty the cart")
                }
                edge(from = start, to = add)
                edge(from = add, to = drop)
                edge(from = drop, to = replace)
                edge(from = replace, to = read)
                edge(from = read, to = clear)
            }

        fun escaped(s: String): String = s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;")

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

        test("each variable action has data-kuml-action, data-kuml-variable, rx=12 and a keyword line") {
            val d = diagram()
            val svg = render(d)
            SampleOutput.write(filename = "uml-waveD4/variable-actions.svg", content = svg)
            val nodes = d.elements.filterIsInstance<UmlActivityNode>().filter { it.kind.isVariableAction }
            nodes.size shouldBe 5
            for (n in nodes) {
                val g = nodeGroup(svg, n.id)
                g shouldContain "data-kuml-action=\"${UmlVariableActionGeometry.dataAttribute(n.kind)}\""
                g shouldContain "data-kuml-variable=\"${escaped(n.variableId.orEmpty())}\""
                g shouldContain "rx=\"12\""
                g shouldContain "class=\"kuml-keyword\""
                g shouldContain UmlVariableActionGeometry.keyword(n.kind)
                g shouldNotContain "<polygon"
            }
        }

        test("the variable line shows the variable and the flag; an own action name comes first") {
            val d = diagram()
            val svg = render(d)
            val nodes = d.elements.filterIsInstance<UmlActivityNode>().filter { it.kind.isVariableAction }
            val replace = nodes.single { it.isReplaceAll }
            nodeGroup(svg, replace.id) shouldContain "total&lt;x&gt;&amp;y {replaceAll}"
            val drop = nodes.single { it.isRemoveDuplicates }
            nodeGroup(svg, drop.id) shouldContain "items {removeDuplicates}"
            val clear = nodes.single { it.kind == UmlActivityNodeKind.CLEAR_VARIABLE }
            val g = nodeGroup(svg, clear.id)
            g shouldContain "Empty the cart"
            Regex(">\\s*items\\s*<").containsMatchIn(g) shouldBe true
            // Without an action name the variable line is the title and nothing is shown twice.
            val read = nodes.single { it.kind == UmlActivityNodeKind.READ_VARIABLE }
            Regex(">\\s*total&lt;x&gt;&amp;y\\s*<").findAll(nodeGroup(svg, read.id)).count() shouldBe 1
        }

        test("pins sit left for input and right for output") {
            val d = diagram()
            val svg = render(d)
            val nodes = d.elements.filterIsInstance<UmlActivityNode>()
            nodeGroup(svg, nodes.single { it.kind == UmlActivityNodeKind.READ_VARIABLE }.id) shouldContain "data-pin-direction=\"out\""
            val add = nodes.first { it.kind == UmlActivityNodeKind.ADD_VARIABLE_VALUE }
            nodeGroup(svg, add.id) shouldContain "data-pin-direction=\"in\""
            nodeGroup(svg, add.id) shouldNotContain "data-pin-direction=\"out\""
            nodeGroup(svg, nodes.single { it.kind == UmlActivityNodeKind.CLEAR_VARIABLE }.id) shouldNotContain "data-pin-direction"
        }

        test("the frame header lists the variables on a second line") {
            val svg = render(diagram())
            svg shouldContain "class=\"kuml-small kuml-activity-frame-variables\""
            svg shouldContain "variables: items : Item [0..*] {ordered, nonunique}, total&lt;x&gt;&amp;y : Integer"
        }

        test("special characters are escaped exactly once") {
            val svg = render(diagram())
            svg shouldContain "total&lt;x&gt;&amp;y"
            svg shouldNotContain "&amp;lt;"
            svg shouldNotContain "&amp;amp;"
        }

        test("no keyword is wider than its node, also for the longest one") {
            val d = diagram()
            val layout = layoutOf(d)
            val nodes = d.elements.filterIsInstance<UmlActivityNode>().filter { it.kind.isVariableAction }
            for (n in nodes) {
                val width =
                    layout.nodes
                        .getValue(NodeId(n.id))
                        .bounds.size.width
                val keyword = UmlVariableActionGeometry.keyword(n.kind)
                withClue("${n.kind}: width $width for ${keyword.length} characters") {
                    // 12 px italic text is at most about 6.5 px per character; the node adds its 8 px padding on both sides.
                    width shouldBeGreaterThanOrEqualTo keyword.length * 6.5f + 16f
                }
            }
            UmlVariableActionGeometry.keyword(UmlActivityNodeKind.REMOVE_VARIABLE_VALUE).length shouldBe 21
        }

        test("a diagram without variables has no variables line and no data-kuml-variable") {
            val d =
                activityDiagram(name = "Plain") {
                    lateinit var a: UmlActivityNode
                    activity(name = "A") { a = action(name = "Work") }
                    edge(from = a, to = a)
                }
            val svg = render(d)
            svg shouldNotContain "activity-frame-variables"
            svg shouldNotContain "data-kuml-variable"
        }

        test("every theme renders, and the keyword and the action text keep 4.5:1 against the real fill of kuml-action") {
            val themes = listOf(PlainTheme(), ElegantTheme(), PlayfulTheme(), KumlBrandTheme())
            for (theme in themes) {
                val svg = render(diagram(), theme)
                svg shouldContain "data-kuml-action=\"remove-variable-value\""

                fun colour(re: Regex): KumlColor = KumlColor(re.find(svg)!!.groupValues[1].toInt(16))
                val fill = colour(Regex("\\.kuml-action \\{ fill: #([0-9A-Fa-f]{6})"))
                val keyword = colour(Regex("\\.kuml-keyword \\{[^}]*fill: #([0-9A-Fa-f]{6})"))
                val title = colour(Regex("\\.kuml-title \\{[^}]*fill: #([0-9A-Fa-f]{6})"))
                val body = colour(Regex("\\.kuml-body \\{[^}]*fill: #([0-9A-Fa-f]{6})"))
                withClue("${theme.name}: keyword on action fill") {
                    NoteTones.contrastRatio(a = keyword, b = fill) shouldBeGreaterThanOrEqualTo 4.5
                }
                withClue("${theme.name}: title on action fill") {
                    NoteTones.contrastRatio(a = title, b = fill) shouldBeGreaterThanOrEqualTo
                        4.5
                }
                withClue("${theme.name}: body text on action fill") {
                    NoteTones.contrastRatio(a = body, b = fill) shouldBeGreaterThanOrEqualTo 4.5
                }
            }
        }
    })
