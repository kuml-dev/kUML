package dev.kuml.io.svg.uml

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
import dev.kuml.uml.UmlActivity
import dev.kuml.uml.UmlActivityEdge
import dev.kuml.uml.UmlActivityNode
import dev.kuml.uml.UmlActivityNodeKind
import dev.kuml.uml.UmlActivityPartition
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.string.shouldNotContain

/**
 * UML-0082 / UML-0091: activity partitions are drawn as swimlanes and the edge weight as `{weight = n}`. Without
 * partitions and weight the SVG does not change.
 */
class UmlActivityPartitionSvgTest :
    FunSpec({
        fun layoutOf(ids: List<String>): LayoutResult =
            LayoutResult(
                engineId = LayoutEngineId("test"),
                seed = null,
                canvas = Size(width = 400f, height = 100f + 140f * ids.size),
                nodes =
                    ids
                        .withIndex()
                        .associate { (i, id) ->
                            NodeId(id) to
                                NodeLayout(
                                    bounds = Rect(origin = Point(x = 40f, y = 40f + 140f * i), size = Size(width = 160f, height = 60f)),
                                )
                        },
                edges =
                    ids.zipWithNext().associate { (a, b) ->
                        val i = ids.indexOf(a)
                        EdgeId("$a-$b") to
                            EdgeRoute.Direct(
                                source = Point(x = 120f, y = 100f + 140f * i),
                                target =
                                    Point(
                                        x = 120f,
                                        y =
                                            40f + 140f * (i + 1),
                                    ),
                            )
                    },
                groups = emptyMap(),
            )

        fun render(
            partitions: List<UmlActivityPartition> = emptyList(),
            members: Map<String, List<String>> = emptyMap(),
            weights: Map<String, String> = emptyMap(),
            guards: Map<String, String> = emptyMap(),
            ids: List<String> = listOf("a", "b", "c"),
        ): String {
            val elements: List<KumlElement> =
                listOf<KumlElement>(UmlActivity(id = "A", name = "A", partitions = partitions)) +
                    ids.map {
                        UmlActivityNode(
                            id = it,
                            name = it,
                            kind = UmlActivityNodeKind.ACTION,
                            partitionIds = members[it].orEmpty(),
                        )
                    } +
                    ids.zipWithNext().map { (a, b) ->
                        UmlActivityEdge(id = "$a-$b", sourceId = a, targetId = b, weight = weights["$a-$b"], guard = guards["$a-$b"])
                    }
            val svg =
                KumlSvgRenderer.toSvg(
                    diagram = KumlDiagram(name = "D", type = DiagramType.ACTIVITY, elements = elements),
                    layoutResult = layoutOf(ids),
                    theme = PlainTheme(),
                )
            // Only the drawing, without the style sheet (it names every class and `font-weight`); text without the pretty-print breaks.
            return svg.substring(svg.indexOf("<g id=\"nodes\">")).replace(Regex(">\\s+"), ">").replace(Regex("\\s+<"), "<")
        }

        fun lane(name: String) = UmlActivityPartition(id = "A.$name", name = name)

        val lanes = listOf(lane("Customer"), lane("Shop"))
        val members = mapOf("a" to listOf("A.Customer"), "b" to listOf("A.Shop"), "c" to listOf("A.Shop", "A.Customer"))

        test("each partition gets a lane with an outline, a header band and its name") {
            val svg = render(partitions = lanes, members = members)
            svg shouldContain "umlActivityPartition:A.Customer"
            svg shouldContain "umlActivityPartition:A.Shop"
            svg shouldContain "class=\"kuml-lane\""
            svg shouldContain "class=\"kuml-lane-header-band\""
            svg shouldContain "umlActivityPartitionHeader:A.Customer"
            svg shouldContain ">Customer<"
            svg shouldContain ">Shop<"
        }

        test("the lanes lie below the nodes and the names after the edges") {
            val svg = render(partitions = lanes, members = members)
            (svg.indexOf("umlActivityPartition:A.Customer") < svg.indexOf("id=\"a\"")) shouldBe true
            (svg.indexOf("umlActivityPartitionHeader:A.Customer") > svg.indexOf("id=\"edges\"")) shouldBe true
        }

        test("the node lists all of its partitions, the lane is the first one") {
            val svg = render(partitions = lanes, members = members)
            svg shouldContain "data-kuml-partitions=\"A.Shop A.Customer\""
            svg shouldContain "data-kuml-partitions=\"A.Customer\""
        }

        test("an empty partition is not drawn") {
            val svg = render(partitions = lanes + lane("Empty"), members = members)
            svg shouldNotContain "umlActivityPartition:A.Empty"
            svg shouldNotContain ">Empty<"
        }

        test("a node without a partition gets no attribute and no lane") {
            val svg = render(partitions = lanes, members = mapOf("a" to listOf("A.Customer")))
            svg shouldContain "umlActivityPartition:A.Customer"
            svg shouldNotContain "umlActivityPartition:A.Shop"
        }

        test("the weight is drawn next to the guard") {
            render(weights = mapOf("a-b" to "3")) shouldContain "{weight = 3}"
            render(weights = mapOf("a-b" to "*")) shouldContain "{weight = *}"
            render(weights = mapOf("a-b" to "1")) shouldContain "{weight = 1}"
            val both = render(weights = mapOf("a-b" to "2"), guards = mapOf("a-b" to "ok"))
            both shouldContain "[ok] {weight = 2}"
        }

        test("a guard without a weight is the text it always was") {
            val svg = render(guards = mapOf("a-b" to "ok"))
            svg shouldContain "[ok]"
            svg shouldNotContain "weight"
        }

        test("names with markup characters are escaped once") {
            val svg =
                render(
                    partitions = listOf(UmlActivityPartition(id = "A.x", name = "R&D <it> 'x'")),
                    members =
                        mapOf(
                            "a" to listOf("A.x"),
                        ),
                )
            svg shouldContain "R&amp;D &lt;it&gt; &apos;x&apos;"
            svg shouldNotContain "&amp;apos;"
            svg shouldNotContain "&amp;amp;"
        }

        test("a long lane name is wrapped and never shortened") {
            val long = "Customer service department of the regional warehouse operations"
            val svg =
                render(
                    partitions = listOf(UmlActivityPartition(id = "A.l", name = long)),
                    members =
                        mapOf(
                            "a" to listOf("A.l"),
                            "b" to listOf("A.l"),
                        ),
                )
            svg shouldNotContain "…"
            long.split(" ").forEach { svg shouldContain it }
        }

        test("without partitions and weight the SVG is the same as with empty partitions") {
            render() shouldBe render(partitions = listOf(lane("E1"), lane("E2")))
            render() shouldNotContain "kuml-lane"
            render() shouldNotContain "data-kuml-partitions"
        }
        test("a super partition is drawn as a band over its sub-partitions (UML-0090)") {
            val out =
                render(
                    partitions =
                        listOf(
                            UmlActivityPartition(id = "A.Company", name = "Company"),
                            UmlActivityPartition(id = "A.Sales", name = "Sales", superPartitionId = "A.Company"),
                            UmlActivityPartition(id = "A.Ship", name = "Ship", superPartitionId = "A.Company"),
                        ),
                    members = mapOf("a" to listOf("A.Sales"), "b" to listOf("A.Ship"), "c" to listOf("A.Company")),
                )
            out shouldContain "umlActivityPartition:A.Company\""
            out shouldContain "umlActivityPartition:A.Company#own\""
            out shouldContain "umlActivityPartitionHeader:A.Sales\""
            out shouldContain ">Company<"
        }

        // ── UML-0090: isExternal and isDimension ───────────────────────────────────────

        fun flagged(
            dimension: Boolean,
            external: Boolean,
            sub: Boolean,
        ): String {
            val top = UmlActivityPartition(id = "A.T", name = "Top", isDimension = dimension, isExternal = external)
            val partitions =
                if (sub) listOf(top, UmlActivityPartition(id = "A.S", name = "Sub", superPartitionId = "A.T")) else listOf(top)
            val lane = if (sub) "A.S" else "A.T"
            return render(partitions = partitions, members = mapOf("a" to listOf(lane), "b" to listOf(lane)))
        }

        fun outlineCount(svg: String) = Regex("class=\"kuml-lane\"").findAll(svg).count()

        fun header(svg: String) = svg.substringAfter("umlActivityPartitionHeader:A.T").substringBefore("</g>")

        test("an external partition has the keyword above its name") {
            val text = header(flagged(dimension = false, external = true, sub = false))
            text shouldContain "class=\"kuml-keyword\""
            text shouldContain "y=\"18\">«external»<"
            text shouldContain "y=\"34\">Top<"
        }

        test("a dimension name is italic, others keep the old style") {
            header(flagged(dimension = true, external = false, sub = false)) shouldContain "font-style:italic"
            val plain = header(flagged(dimension = false, external = false, sub = false))
            plain shouldContain "font-size:13px;font-weight:600;font-style:normal"
            plain shouldNotContain "kuml-keyword"
        }

        test("only a dimension with sub-partitions has no outline") {
            outlineCount(flagged(dimension = false, external = false, sub = true)) shouldBe 2
            outlineCount(flagged(dimension = true, external = false, sub = true)) shouldBe 1
            outlineCount(flagged(dimension = true, external = false, sub = false)) shouldBe 1
            flagged(dimension = true, external = false, sub = true) shouldContain "class=\"kuml-lane-header-band\""
        }
    })
