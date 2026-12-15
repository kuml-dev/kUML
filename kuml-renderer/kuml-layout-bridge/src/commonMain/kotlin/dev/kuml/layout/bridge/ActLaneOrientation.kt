package dev.kuml.layout.bridge

import dev.kuml.core.model.layout.LayoutFlow
import dev.kuml.layout.EdgeId
import dev.kuml.layout.EdgeRoute
import dev.kuml.layout.GroupLayout
import dev.kuml.layout.LayoutResult
import dev.kuml.layout.NodeId
import dev.kuml.layout.Point
import dev.kuml.layout.Rect
import dev.kuml.layout.Size
import dev.kuml.uml.UmlActivityNode
import dev.kuml.uml.UmlActivityNodeKind

/*
 * Swimlanes for every flow direction (UML-0092). The lane pass and the router only know one orientation: flow downwards,
 * lanes as columns. For `Right` and `Left` they run in a transposed space (x and y swapped, lanes become rows), for `Up`
 * and `Left` the finished flow is mirrored along its axis. The helpers here do these transformations; lane and group
 * rectangles are only ever transposed, never mirrored.
 */

/** Extra room of a node along the flow axis: before it (towards the predecessors) and after it, px. */
internal class ActAxisPad(
    val lead: Float,
    val trail: Float,
)

internal fun Rect.transposed(): Rect = Rect(origin = origin.transposed(), size = Size(width = size.height, height = size.width))

internal fun Point.transposed(): Point = Point(x = y, y = x)

internal fun EdgeRoute.mapPoints(f: (Point) -> Point): EdgeRoute =
    when (this) {
        is EdgeRoute.Direct -> copy(source = f(source), target = f(target))
        is EdgeRoute.OrthogonalRounded -> copy(source = f(source), target = f(target), waypoints = waypoints.map(f))
        is EdgeRoute.TreeRounded -> copy(source = f(source), target = f(target), waypoints = waypoints.map(f))
        is EdgeRoute.Bezier -> copy(source = f(source), target = f(target), controlPoints = controlPoints.map(f))
    }

/** Fork and join are bars across the flow: their box keeps its width and height, only the centre is transposed. */
private fun isBar(node: UmlActivityNode): Boolean = node.kind == UmlActivityNodeKind.FORK || node.kind == UmlActivityNodeKind.JOIN

/**
 * The boxes of [members] in transposed space, grown by their [pads] along the flow axis (which is y there). Every other
 * part of [layout] stays as it is; the result is only the input of the lane pass.
 */
internal fun transposedInput(
    layout: LayoutResult,
    members: List<UmlActivityNode>,
    pads: Map<String, ActAxisPad>,
): LayoutResult {
    val nodes = LinkedHashMap(layout.nodes)
    for (n in members) {
        val id = NodeId(n.id)
        val old = layout.nodes.getValue(id)
        val b = old.bounds
        val w = if (isBar(n)) b.size.width else b.size.height
        val h = if (isBar(n)) b.size.height else b.size.width
        val cx = b.origin.y + b.size.height / 2f
        val cy = b.origin.x + b.size.width / 2f
        val pad = pads.getValue(n.id)
        nodes[id] =
            old.copy(
                bounds =
                    Rect(
                        origin = Point(x = cx - w / 2f, y = cy - h / 2f - pad.lead),
                        size = Size(width = w, height = h + pad.lead + pad.trail),
                    ),
            )
    }
    return layout.copy(nodes = nodes)
}

/** The input of the lane pass for `Down` and `Up`: the boxes of the padded nodes grown along the flow axis. */
internal fun paddedInput(
    layout: LayoutResult,
    pads: Map<String, ActAxisPad>,
): LayoutResult {
    if (pads.isEmpty()) return layout
    val nodes = LinkedHashMap(layout.nodes)
    for ((key, pad) in pads) {
        val id = NodeId(key)
        val old = layout.nodes.getValue(id)
        val b = old.bounds
        nodes[id] =
            old.copy(
                bounds =
                    Rect(
                        origin = Point(x = b.origin.x, y = b.origin.y - pad.lead),
                        size = Size(width = b.size.width, height = b.size.height + pad.lead + pad.trail),
                    ),
            )
    }
    return layout.copy(nodes = nodes)
}

/** Removes the pads again, so the router and the corridor separation see the real node boxes. */
internal fun restoreCore(
    result: LayoutResult,
    pads: Map<String, ActAxisPad>,
): LayoutResult {
    val nodes = LinkedHashMap(result.nodes)
    for ((key, pad) in pads) {
        val id = NodeId(key)
        val old = result.nodes.getValue(id)
        val b = old.bounds
        nodes[id] =
            old.copy(
                bounds =
                    Rect(
                        origin = Point(x = b.origin.x, y = b.origin.y + pad.lead),
                        size = Size(width = b.size.width, height = b.size.height - pad.lead - pad.trail),
                    ),
            )
    }
    return result.copy(nodes = nodes)
}

/**
 * Turns the laid out lanes into the real orientation. Only the nodes in [memberIds] and the routes in [routedIds] are
 * transformed: they are mirrored between [mirrorA] and [mirrorB] for `Up` and `Left`, then transposed for `Right` and
 * `Left`. Every other node and route (parameter nodes, non-flow edges) is taken from [original] unchanged, ports and
 * labels too. All groups and the canvas of [result] are the lanes' and are transposed.
 */
@Suppress("LongParameterList")
internal fun toReal(
    result: LayoutResult,
    memberIds: Set<String>,
    routedIds: Set<EdgeId>,
    original: LayoutResult,
    flow: LayoutFlow,
    mirrorA: Float,
    mirrorB: Float,
): LayoutResult {
    val transposed = flow == LayoutFlow.Right || flow == LayoutFlow.Left
    val mirrored = flow == LayoutFlow.Up || flow == LayoutFlow.Left

    fun point(p: Point): Point {
        val m = if (mirrored) Point(x = p.x, y = mirrorA + mirrorB - p.y) else p
        return if (transposed) m.transposed() else m
    }

    fun box(r: Rect): Rect {
        val m = if (mirrored) r.copy(origin = Point(x = r.origin.x, y = mirrorA + mirrorB - r.origin.y - r.size.height)) else r
        return if (transposed) m.transposed() else m
    }

    val nodes = LinkedHashMap(original.nodes)
    for (key in memberIds) {
        val id = NodeId(key)
        val old = original.nodes.getValue(id)
        nodes[id] = old.copy(bounds = box(result.nodes.getValue(id).bounds))
    }
    val edges = LinkedHashMap(original.edges)
    for (id in routedIds) result.edges[id]?.let { edges[id] = it.mapPoints(::point) }
    val groups = if (transposed) result.groups.mapValues { GroupLayout(it.value.bounds.transposed()) } else result.groups
    val canvas = if (transposed) Size(width = result.canvas.height, height = result.canvas.width) else result.canvas
    return result.copy(nodes = nodes, edges = edges, groups = groups, canvas = canvas)
}
