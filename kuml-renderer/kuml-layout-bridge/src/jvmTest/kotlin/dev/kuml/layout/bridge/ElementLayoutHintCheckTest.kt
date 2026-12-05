package dev.kuml.layout.bridge

import dev.kuml.layout.LayoutCapabilities
import dev.kuml.layout.LayoutEngineId
import dev.kuml.layout.LayoutGraph
import dev.kuml.layout.LayoutNode
import dev.kuml.layout.NodeHints
import dev.kuml.layout.NodeId
import dev.kuml.layout.RelativeConstraint
import dev.kuml.layout.Size
import dev.kuml.layout.grid.GridLayoutEngine
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.collections.shouldHaveSize
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.string.shouldNotContain

/** UML-0021: `KUML-LAYOUT-W015` for element layout hints that have no effect. */
class ElementLayoutHintCheckTest :
    FunSpec({
        val gridCapabilities = GridLayoutEngine().capabilities
        val elkLike: LayoutCapabilities =
            gridCapabilities.copy(respectsGridHints = false, respectsRelativeConstraints = false)

        fun node(
            id: String,
            hints: NodeHints = NodeHints.NONE,
        ) = LayoutNode(id = NodeId(id), intrinsicSize = Size(width = 100f, height = 50f), hints = hints)

        fun graph(vararg nodes: LayoutNode) = LayoutGraph(nodes = nodes.toList(), edges = emptyList())

        fun elk(
            g: LayoutGraph,
            kind: SpecDiagramKind = SpecDiagramKind.UML_COMPONENT,
        ) = ElementLayoutHintCheck.findings(graph = g, engineId = LayoutEngineId("elk.layered"), capabilities = elkLike, kind = kind)

        fun grid(
            g: LayoutGraph,
            kind: SpecDiagramKind = SpecDiagramKind.UML_COMPONENT,
        ) = ElementLayoutHintCheck.findings(graph = g, engineId = LayoutEngineId("kuml.grid"), capabilities = gridCapabilities, kind = kind)

        val placed = NodeHints(gridCol = 0, gridRow = 0)
        val rightOfA = listOf(RelativeConstraint.RightOf(NodeId("A")))

        test("a layered engine reports each kind of element hint") {
            val cases =
                mapOf(
                    "col/row" to placed,
                    "colSpan/rowSpan" to NodeHints(gridColSpan = 2),
                    "pinned" to NodeHints(pinned = true),
                    "relative" to NodeHints(relative = rightOfA),
                )
            for ((label, hints) in cases) {
                val finding = elk(graph(node("A"), node("B", hints))).single()
                finding.code shouldBe "KUML-LAYOUT-W015"
                finding.isError shouldBe false
                finding.message shouldContain "'elk.layered'"
                finding.message shouldContain "($label)"
                finding.message shouldContain "on: B."
                finding.message shouldContain "--layout grid"
            }
        }

        test("no element hints, or only hints the bridges set, give no finding") {
            val g =
                graph(
                    node("A", NodeHints(rail = true, initialState = true, bandable = true, layerIndex = 2)),
                    node("B"),
                )
            elk(g).shouldBeEmpty()
            grid(g, SpecDiagramKind.UML_CLASS).shouldBeEmpty()
        }

        test("kuml.grid is silent for hints it honours") {
            grid(
                graph(
                    node("A", placed),
                    node("B", NodeHints(gridCol = 1, gridRow = 0, pinned = true, gridColSpan = 2)),
                    node("C", NodeHints(relative = rightOfA)),
                    node("D", NodeHints(gridRowSpan = 2)),
                ),
            ).shouldBeEmpty()
        }

        test("kuml.grid reports the combinations it does not honour") {
            grid(graph(node("A", NodeHints(gridCol = 1)))).single().message shouldContain "needs both col and row"
            grid(graph(node("A", NodeHints(pinned = true)))).single().message shouldContain "pinned alone has no effect"
            grid(graph(node("A"), node("B", NodeHints(relative = rightOfA)))).single().message shouldContain
                "not placed before it"
            grid(
                graph(node("A", placed), node("B", NodeHints(gridCol = 1, gridRow = 1, relative = rightOfA))),
            ).single().message shouldContain "already have col and row"
        }

        test("kuml.grid reports hinted classifiers of the edgeless band of a class diagram") {
            val connected =
                dev.kuml.layout.LayoutEdge(
                    id = dev.kuml.layout.EdgeId("e"),
                    source = dev.kuml.layout.EndpointRef(nodeId = NodeId("A")),
                    target = dev.kuml.layout.EndpointRef(nodeId = NodeId("B")),
                )
            val g =
                LayoutGraph(
                    nodes =
                        listOf(
                            node("A", NodeHints(bandable = true)),
                            node("B", NodeHints(bandable = true)),
                            node("C", placed.copy(bandable = true)),
                        ),
                    edges = listOf(connected),
                )
            val finding = grid(g, SpecDiagramKind.UML_CLASS).single()
            finding.message shouldContain "band below the diagram"
            finding.message shouldContain ": C."
            grid(g, SpecDiagramKind.UML_COMPONENT).shouldBeEmpty()
        }

        test("C4 gets no grid advice and the id list is capped") {
            val nodes = (10..21).map { node("n$it", placed) }.toTypedArray()
            val message = elk(graph(*nodes), SpecDiagramKind.C4).single().message
            message shouldContain "there is currently no way"
            message shouldNotContain "kuml.grid"
            message shouldContain "n19 and 2 more"
            message shouldNotContain "n20"
        }

        test("the anchor analysis matches the deferred constraints of the grid engine") {
            fun rel(anchor: String) = NodeHints(relative = listOf(RelativeConstraint.RightOf(NodeId(anchor))))
            val graphs =
                listOf(
                    graph(node("A"), node("B", rel("A"))),
                    graph(node("A", placed), node("B", rel("A")), node("C", rel("B"))),
                    graph(node("B", rel("C")), node("C", rel("A")), node("A", placed)),
                    graph(node("A", rel("A"))),
                    graph(node("A", NodeHints(gridCol = 1)), node("B", rel("A"))),
                )
            for (g in graphs) {
                val deferred =
                    GridLayoutEngine()
                        .layout(graph = g, hints = dev.kuml.layout.LayoutHints.DEFAULT)
                        .warnings
                        .filter { it.code == "hint.deferred.relativeConstraint" }
                        .flatMap { it.affectedNodes }
                        .map { it.value }
                        .distinct()
                        .sorted()
                val reported = grid(g).filter { "not placed before it" in it.message }
                reported shouldHaveSize (if (deferred.isEmpty()) 0 else 1)
                if (deferred.isNotEmpty()) reported.single().message shouldContain "affected: ${deferred.joinToString(", ")}."
            }
        }
    })
