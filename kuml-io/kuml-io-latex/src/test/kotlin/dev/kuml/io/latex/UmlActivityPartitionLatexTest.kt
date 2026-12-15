package dev.kuml.io.latex

import dev.kuml.core.model.DiagramType
import dev.kuml.core.model.KumlDiagram
import dev.kuml.core.model.KumlElement
import dev.kuml.core.model.layout.LayoutFlow
import dev.kuml.core.model.layout.LayoutSpec
import dev.kuml.layout.EdgeId
import dev.kuml.layout.EdgeRoute
import dev.kuml.layout.LayoutEngineId
import dev.kuml.layout.LayoutResult
import dev.kuml.layout.NodeId
import dev.kuml.layout.NodeLayout
import dev.kuml.layout.Point
import dev.kuml.layout.Rect
import dev.kuml.layout.Size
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
 * UML-0082 / UML-0091: activity partitions are drawn as swimlanes in TikZ, the edge label as `[guard] {weight = n}`.
 * Without partitions, guard and weight the output does not change.
 */
class UmlActivityPartitionLatexTest :
    FunSpec(body = {
        fun tex(
            partitions: List<UmlActivityPartition> = emptyList(),
            members: Map<String, List<String>> = emptyMap(),
            weight: String? = null,
            guard: String? = null,
            direction: LayoutFlow? = null,
        ): String {
            val ids = listOf("a", "b")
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
                    UmlActivityEdge(id = "e", sourceId = "a", targetId = "b", weight = weight, guard = guard)
            val layout =
                LayoutResult(
                    engineId = LayoutEngineId("test"),
                    seed = 1L,
                    canvas = Size(width = 300f, height = 300f),
                    nodes =
                        mapOf(
                            NodeId("a") to
                                NodeLayout(bounds = Rect(origin = Point(x = 40f, y = 40f), size = Size(width = 160f, height = 60f))),
                            NodeId("b") to
                                NodeLayout(bounds = Rect(origin = Point(x = 40f, y = 200f), size = Size(width = 160f, height = 60f))),
                        ),
                    edges = mapOf(EdgeId("e") to EdgeRoute.Direct(source = Point(x = 120f, y = 100f), target = Point(x = 120f, y = 200f))),
                    groups = emptyMap(),
                )
            return KumlLatexRenderer.toLatex(
                diagram =
                    KumlDiagram(
                        name = "d",
                        type = DiagramType.ACTIVITY,
                        elements = elements,
                        layout = direction?.let { LayoutSpec(direction = it) },
                    ),
                layoutResult = layout,
                options = LatexRenderOptions.DEFAULT,
            )
        }

        fun lane(name: String) = UmlActivityPartition(id = "A.$name", name = name)

        val lanes = listOf(lane("Customer"), lane("Shop"))
        val members = mapOf("a" to listOf("A.Customer"), "b" to listOf("A.Shop"))

        test("each partition gets an outline, a header band and its name") {
            val out = tex(partitions = lanes, members = members)
            out shouldContain "\\fill[black!6]"
            out shouldContain "\\draw[line width=0.4pt]"
            out shouldContain "{Customer};"
            out shouldContain "{Shop};"
        }

        test("an empty partition is not drawn") {
            tex(partitions = lanes + lane("Empty"), members = members) shouldNotContain "Empty"
        }

        test("names are escaped, a TeX command in a name does not act") {
            val out =
                tex(
                    partitions = listOf(UmlActivityPartition(id = "A.x", name = "R_D & 50% \\input{evil}")),
                    members = mapOf("a" to listOf("A.x")),
                )
            out shouldContain "R\\_D \\& 50\\% \\textbackslash{}input\\{evil\\}"
            out shouldNotContain "\\input{evil}"
        }

        test("a long lane name is wrapped, not shortened") {
            val out =
                tex(
                    partitions =
                        listOf(
                            UmlActivityPartition(id = "A.l", name = "Customer service department of the regional warehouse operations"),
                        ),
                    members = mapOf("a" to listOf("A.l"), "b" to listOf("A.l")),
                )
            out shouldNotContain "…"
            out shouldContain "operations"
        }

        test("the weight is a label, escaped") {
            tex(weight = "3") shouldContain "\\{weight = 3\\}"
            tex(weight = "*") shouldContain "\\{weight = *\\}"
            tex(weight = "1") shouldContain "\\{weight = 1\\}"
            tex(weight = "2", guard = "ok") shouldContain "[ok] \\{weight = 2\\}"
        }

        test("without partitions and weight nothing is added") {
            val plain = tex()
            plain shouldBe tex(partitions = listOf(lane("E1"), lane("E2")))
            plain shouldNotContain "black!6"
            plain shouldNotContain "weight"
            tex(guard = "ok") shouldContain "[ok]"
        }
        test("a super partition is drawn as a band over its sub-partitions (UML-0090)") {
            val out =
                tex(
                    partitions =
                        listOf(
                            lane("Company"),
                            UmlActivityPartition(id = "A.S", name = "Sales_1", superPartitionId = "A.Company"),
                            UmlActivityPartition(id = "A.T", name = "Ship", superPartitionId = "A.Company"),
                        ),
                    members = mapOf("a" to listOf("A.S"), "b" to listOf("A.T")),
                )
            out shouldContain "{Company};"
            out shouldContain "{Sales\\_1};"
            out shouldContain "{Ship};"
            Regex("""\\fill\[black!6]""").findAll(out).count() shouldBe 3
        }

        // ── UML-0090: isExternal and isDimension ───────────────────────────────────────

        fun outlines(out: String) = Regex("\\\\draw\\[line width=0\\.4pt\\]").findAll(out).count()

        test("external writes the keyword line, a dimension sets each name line in italics") {
            val out =
                tex(
                    partitions = listOf(UmlActivityPartition(id = "A.C", name = "Customer", isExternal = true, isDimension = true)),
                    members = mapOf("a" to listOf("A.C")),
                )
            out shouldContain "\\guillemotleft{}external\\guillemotright{}}\\\\\\textit{Customer}};"
        }

        test("a hostile name stays escaped inside textit") {
            val out =
                tex(
                    partitions = listOf(UmlActivityPartition(id = "A.C", name = "}\\input{x}", isDimension = true)),
                    members = mapOf("a" to listOf("A.C")),
                )
            out shouldContain "\\textit{"
            out shouldNotContain "\\input{x}"
        }

        test("only a dimension with sub-partitions has no outline") {
            fun nested(dimension: Boolean) =
                tex(
                    partitions =
                        listOf(
                            UmlActivityPartition(id = "A.T", name = "Top", isDimension = dimension),
                            UmlActivityPartition(id = "A.S", name = "Sub", superPartitionId = "A.T"),
                        ),
                    members = mapOf("a" to listOf("A.S"), "b" to listOf("A.S")),
                )
            outlines(nested(dimension = true)) shouldBe outlines(nested(dimension = false)) - 1
        }

        test("two frames side by side write a lane header for every lane of both (UML-0092)") {
            val elements = mutableListOf<KumlElement>()
            val nodes = mutableMapOf<NodeId, NodeLayout>()
            for ((column, activity) in listOf("A", "B").withIndex()) {
                val partitions =
                    listOf("$activity.K", "$activity.L").take(if (activity == "A") 2 else 1).map {
                        UmlActivityPartition(id = it, name = "Lane $it")
                    }
                elements += UmlActivity(id = activity, name = activity, partitions = partitions)
                for ((row, p) in partitions.withIndex()) {
                    val id = "$activity$row"
                    elements +=
                        UmlActivityNode(
                            id = id,
                            name = id,
                            kind = UmlActivityNodeKind.ACTION,
                            partitionIds = listOf(p.id),
                            ownerActivityId = activity,
                        )
                    nodes[NodeId(id)] =
                        NodeLayout(
                            bounds =
                                Rect(
                                    origin = Point(x = 40f + 500f * column + 200f * row, y = 80f),
                                    size = Size(width = 160f, height = 60f),
                                ),
                        )
                }
            }
            val out =
                KumlLatexRenderer.toLatex(
                    diagram = KumlDiagram(name = "d", type = DiagramType.ACTIVITY, elements = elements),
                    layoutResult =
                        LayoutResult(
                            engineId = LayoutEngineId("test"),
                            seed = 1L,
                            canvas = Size(width = 900f, height = 300f),
                            nodes = nodes,
                            edges = emptyMap(),
                            groups = emptyMap(),
                        ),
                    options = LatexRenderOptions.DEFAULT,
                )
            // One title node per lane: two of the first frame, one of the second.
            Regex("\\{Lane [AB]\\.[KL]\\};").findAll(out).count() shouldBe 3
            out shouldContain "{Lane B.K};"
            out shouldNotContain "W016"
        }

        test("a row turns its name by 90 degrees and keeps escaping and keyword (UML-0092)") {
            val partitions = listOf(UmlActivityPartition(id = "A.C", name = "R_D & \\input{x}", isExternal = true))
            val inC = mapOf("a" to listOf("A.C"), "b" to listOf("A.C"))
            for (flow in listOf(LayoutFlow.Right, LayoutFlow.Left)) {
                val out = tex(partitions = partitions, members = inC, direction = flow)
                out shouldContain "\\node[rotate=90, font="
                out shouldContain "\\guillemotleft{}external\\guillemotright{}"
                out shouldContain "R\\_D \\&"
                out shouldNotContain "\\input{x}"
            }
            tex(partitions = partitions, members = inC) shouldNotContain "rotate="
        }
    })
