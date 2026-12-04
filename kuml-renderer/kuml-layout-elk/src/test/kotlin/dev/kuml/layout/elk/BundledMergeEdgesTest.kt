package dev.kuml.layout.elk

import dev.kuml.layout.EdgeHints
import dev.kuml.layout.EdgeId
import dev.kuml.layout.EdgeRoute
import dev.kuml.layout.EndpointRef
import dev.kuml.layout.LayoutEdge
import dev.kuml.layout.LayoutGraph
import dev.kuml.layout.LayoutHints
import dev.kuml.layout.LayoutNode
import dev.kuml.layout.NodeId
import dev.kuml.layout.Point
import dev.kuml.layout.Size
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import kotlin.math.hypot

/** UML-0014: with mergeEdges only edges of the same bundle share a docking point. */
class BundledMergeEdgesTest :
    FunSpec({

        fun node(id: String) = LayoutNode(id = NodeId(id), intrinsicSize = Size(width = 120f, height = 60f))

        fun edge(
            id: String,
            source: String,
            target: String,
            key: String?,
        ) = LayoutEdge(
            id = EdgeId(id),
            source = EndpointRef(nodeId = NodeId(source)),
            target = EndpointRef(nodeId = NodeId(target)),
            hints = EdgeHints(bundleKey = key),
        )

        fun graph(vararg edges: LayoutEdge): LayoutGraph =
            LayoutGraph(
                nodes = edges.flatMap { listOf(it.source.nodeId.value, it.target.nodeId.value) }.distinct().map(::node),
                edges = edges.toList(),
                groups = emptyList(),
            )

        fun targets(
            graph: LayoutGraph,
            mergeEdges: Boolean,
        ): Map<String, Point> =
            ElkLayoutEngine()
                .layout(graph = graph, hints = LayoutHints.DEFAULT.copy(mergeEdges = mergeEdges))
                .edges
                .map { (id, route) ->
                    id.value to
                        when (route) {
                            is EdgeRoute.Direct -> route.target
                            is EdgeRoute.OrthogonalRounded -> route.target
                            else -> error("unexpected route $route")
                        }
                }.toMap()

        fun distance(
            a: Point,
            b: Point,
        ): Float = hypot(a.x - b.x, a.y - b.y)

        val generalization = EdgeHints.BUNDLE_GENERALIZATION
        val realization = EdgeHints.BUNDLE_REALIZATION
        val none = EdgeHints.BUNDLE_NONE

        test("generalizations share one point, associations keep their own") {
            val ends =
                targets(
                    graph =
                        graph(
                            edge("g1", "One", "Base", generalization),
                            edge("g2", "Two", "Base", generalization),
                            edge("g3", "Three", "Base", generalization),
                            edge("a1", "Left", "Base", none),
                            edge("a2", "Right", "Base", none),
                        ),
                    mergeEdges = true,
                )
            val stem = ends.getValue("g1")
            check(distance(stem, ends.getValue("g2")) < 0.5f) { "$ends" }
            check(distance(stem, ends.getValue("g3")) < 0.5f) { "$ends" }
            check(distance(ends.getValue("a1"), ends.getValue("a2")) > 1f) { "$ends" }
            check(distance(stem, ends.getValue("a1")) > 1f) { "$ends" }
            check(distance(stem, ends.getValue("a2")) > 1f) { "$ends" }
        }

        test("generalization and realization to the same target stay apart") {
            val ends =
                targets(
                    graph =
                        graph(
                            edge("g1", "A", "Shape", generalization),
                            edge("r1", "B", "Shape", realization),
                            edge("r2", "C", "Shape", realization),
                        ),
                    mergeEdges = true,
                )
            check(distance(ends.getValue("r1"), ends.getValue("r2")) < 0.5f) { "$ends" }
            check(distance(ends.getValue("g1"), ends.getValue("r1")) > 1f) { "$ends" }
        }

        test("without mergeEdges the bundle key changes nothing") {
            val keyed = graph(edge("g1", "One", "Base", generalization), edge("a1", "Left", "Base", none))
            val unkeyed = graph(edge("g1", "One", "Base", null), edge("a1", "Left", "Base", null))
            targets(graph = keyed, mergeEdges = false) shouldBe targets(graph = unkeyed, mergeEdges = false)
        }

        test("edges without a bundle key still merge as before") {
            val ends = targets(graph = graph(edge("e1", "One", "Base", null), edge("e2", "Two", "Base", null)), mergeEdges = true)
            check(distance(ends.getValue("e1"), ends.getValue("e2")) < 0.5f) { "$ends" }
        }
    })
