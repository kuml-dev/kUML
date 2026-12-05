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
import kotlin.math.hypot

/** UML-0002: generalization sets bundle their members per set, also without mergeEdges. */
class PerGroupBundleTest :
    FunSpec(body = {
        fun node(id: String) = LayoutNode(id = NodeId(id), intrinsicSize = Size(width = 120f, height = 60f))

        fun edge(
            id: String,
            source: String,
            target: String,
            key: String,
            always: Boolean = false,
        ) = LayoutEdge(
            id = EdgeId(id),
            source = EndpointRef(nodeId = NodeId(source)),
            target = EndpointRef(nodeId = NodeId(target)),
            hints = EdgeHints(bundleKey = key, bundleAlways = always),
        )

        fun routes(
            mergeEdges: Boolean,
            vararg edges: LayoutEdge,
        ): Map<String, Pair<Point, Point>> =
            ElkLayoutEngine()
                .layout(
                    graph =
                        LayoutGraph(
                            nodes = edges.flatMap { listOf(it.source.nodeId.value, it.target.nodeId.value) }.distinct().map(::node),
                            edges = edges.toList(),
                            groups = emptyList(),
                        ),
                    hints = LayoutHints.DEFAULT.copy(mergeEdges = mergeEdges),
                ).edges
                .map { (id, route) ->
                    id.value to
                        when (route) {
                            is EdgeRoute.Direct -> route.source to route.target
                            is EdgeRoute.OrthogonalRounded -> route.source to route.target
                            else -> error("unexpected route $route")
                        }
                }.toMap()

        fun distance(
            a: Point,
            b: Point,
        ): Float = hypot(x = a.x - b.x, y = a.y - b.y)

        val none = EdgeHints.BUNDLE_NONE
        val generalization = EdgeHints.BUNDLE_GENERALIZATION

        test(name = "bundleAlways joins only the members of the group without mergeEdges") {
            val ends =
                routes(
                    mergeEdges = false,
                    edge(id = "s1", source = "One", target = "Base", key = "gset:a", always = true),
                    edge(id = "s2", source = "Two", target = "Base", key = "gset:a", always = true),
                    edge(id = "g", source = "Three", target = "Base", key = generalization),
                    edge(id = "x", source = "Left", target = "Base", key = none),
                )
            val stem = ends.getValue("s1").second
            check(distance(a = stem, b = ends.getValue("s2").second) < 0.5f) { "$ends" }
            check(distance(a = stem, b = ends.getValue("g").second) > 1f) { "$ends" }
            check(distance(a = stem, b = ends.getValue("x").second) > 1f) { "$ends" }
        }

        test(name = "bundleAtSource joins the source ends of reversed edges") {
            fun reversed(
                id: String,
                target: String,
            ) = edge(id = id, source = "Base", target = target, key = "gset:a", always = true)
                .let { it.copy(hints = it.hints.copy(bundleAtSource = true)) }

            val ends = routes(mergeEdges = false, reversed(id = "s1", target = "One"), reversed(id = "s2", target = "Two"))
            check(distance(a = ends.getValue("s1").first, b = ends.getValue("s2").first) < 0.5f) { "$ends" }
        }

        test(name = "bundleAlways shares no source port without mergeEdges") {
            val ends =
                routes(
                    mergeEdges = false,
                    edge(id = "s1", source = "Child", target = "Base", key = "gset:a", always = true),
                    edge(id = "s2", source = "Child", target = "Base", key = "gset:a", always = true),
                )
            check(distance(a = ends.getValue("s1").first, b = ends.getValue("s2").first) > 1f) { "$ends" }
        }

        test(name = "two groups at one target keep two points") {
            val ends =
                routes(
                    mergeEdges = false,
                    edge(id = "a1", source = "One", target = "Base", key = "gset:a", always = true),
                    edge(id = "a2", source = "Two", target = "Base", key = "gset:a", always = true),
                    edge(id = "b1", source = "Three", target = "Base", key = "gset:b", always = true),
                    edge(id = "b2", source = "Four", target = "Base", key = "gset:b", always = true),
                )
            check(distance(a = ends.getValue("a1").second, b = ends.getValue("a2").second) < 0.5f) { "$ends" }
            check(distance(a = ends.getValue("b1").second, b = ends.getValue("b2").second) < 0.5f) { "$ends" }
            check(distance(a = ends.getValue("a1").second, b = ends.getValue("b1").second) > 1f) { "$ends" }
        }

        test(name = "BUNDLE_NONE keeps set members apart even with mergeEdges") {
            val ends =
                routes(
                    mergeEdges = true,
                    edge(id = "s1", source = "One", target = "Base", key = none),
                    edge(id = "s2", source = "Two", target = "Base", key = none),
                )
            check(distance(a = ends.getValue("s1").second, b = ends.getValue("s2").second) > 1f) { "$ends" }
        }
    })
