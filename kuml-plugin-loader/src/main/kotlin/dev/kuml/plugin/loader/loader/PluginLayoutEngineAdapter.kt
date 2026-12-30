package dev.kuml.plugin.loader.loader

import dev.kuml.layout.EdgeRoute
import dev.kuml.layout.KumlLayoutEngine
import dev.kuml.layout.LayoutCapabilities
import dev.kuml.layout.LayoutEngineId
import dev.kuml.layout.LayoutGraph
import dev.kuml.layout.LayoutHints
import dev.kuml.layout.LayoutResult
import dev.kuml.layout.NodeLayout
import dev.kuml.layout.Point
import dev.kuml.layout.Rect
import dev.kuml.plugin.loader.error.PluginExecutionException
import dev.kuml.plugin.loader.text.PluginDisplayText

/**
 * Runs a plugin layout engine with the plugin class loader as context class loader, turns its failures into
 * [PluginExecutionException] and checks that the result places every node and group and routes every edge, with finite
 * coordinates.
 */
internal class PluginLayoutEngineAdapter(
    private val delegate: KumlLayoutEngine,
) : KumlLayoutEngine {
    override val id: LayoutEngineId = delegate.id
    override val capabilities: LayoutCapabilities = delegate.capabilities

    override fun layout(
        graph: LayoutGraph,
        hints: LayoutHints,
    ): LayoutResult {
        val loader = delegate.javaClass.classLoader
        var problem: String? = null
        val result =
            try {
                withPluginContext(loader = loader) {
                    val result = delegate.layout(graph = graph, hints = hints)
                    // Reading the result can run plugin code (e.g. a map of its own).
                    problem = problemOf(graph = graph, result = result)
                    result
                }
            } catch (t: Throwable) {
                val root = PluginFaults.nonFatal(t)
                throw failure(detail = "failed (${PluginFaults.describe(t = root, loader = loader)})", cause = root)
            }
        problem?.let { throw failure(detail = it, cause = null) }
        return result
    }

    /**
     * The renderer silently skips an edge or group without layout, so an incomplete result has to be refused here:
     * every node and group of [graph], and every edge between them, needs finite geometry. Extra entries of the result
     * are drawn too, so they have to be finite as well.
     */
    private fun problemOf(
        graph: LayoutGraph,
        result: LayoutResult,
    ): String? {
        if (!result.canvas.width.isFinite() || !result.canvas.height.isFinite()) return "returned a canvas of invalid size"
        if (graph.nodes.any { it.id !in result.nodes }) return "returned no position for a node"
        if (graph.groups.any { it.id !in result.groups }) return "returned no bounds for a group"
        val endpoints = graph.nodes.map { it.id.value }.toSet() + graph.groups.map { it.id.value }
        val unrouted =
            graph.edges.any {
                it.source.nodeId.value in endpoints && it.target.nodeId.value in endpoints && it.id !in result.edges
            }
        if (unrouted) return "returned no route for an edge"
        if (result.nodes.values.any { node -> !isFinite(node) }) return "returned a position that is not a number"
        if (result.groups.values.any { !isFinite(it.bounds) }) return "returned group bounds that are not a number"
        if (result.edges.values.any { !isFinite(it) }) return "returned a route that is not a number"
        return null
    }

    private fun isFinite(node: NodeLayout): Boolean =
        isFinite(node.bounds) && node.ports.values.all { isFinite(it) } && node.labels.values.all { isFinite(it) }

    private fun isFinite(point: Point): Boolean = point.x.isFinite() && point.y.isFinite()

    private fun isFinite(rect: Rect): Boolean = isFinite(rect.origin) && rect.size.width.isFinite() && rect.size.height.isFinite()

    private fun isFinite(route: EdgeRoute): Boolean {
        val inner =
            when (route) {
                is EdgeRoute.Direct -> emptyList()
                is EdgeRoute.OrthogonalRounded -> route.waypoints
                is EdgeRoute.TreeRounded -> route.waypoints
                is EdgeRoute.Bezier -> route.controlPoints
            }
        val radius =
            when (route) {
                is EdgeRoute.OrthogonalRounded -> route.cornerRadiusPx
                is EdgeRoute.TreeRounded -> route.cornerRadiusPx
                else -> 0f
            }
        return radius.isFinite() && isFinite(route.source) && isFinite(route.target) && inner.all { isFinite(it) }
    }

    private fun failure(
        detail: String,
        cause: Throwable?,
    ) = PluginExecutionException(
        message = "Layout engine '${PluginDisplayText.sanitize(raw = id.value)}' $detail",
        cause = cause,
    )
}
