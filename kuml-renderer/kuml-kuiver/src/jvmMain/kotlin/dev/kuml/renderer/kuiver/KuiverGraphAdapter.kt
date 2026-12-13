package dev.kuml.renderer.kuiver

import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.dp
import com.dk.kuiver.model.Kuiver
import com.dk.kuiver.model.KuiverEdge
import com.dk.kuiver.model.KuiverNode
import com.dk.kuiver.model.NodeDimensions
import com.dk.kuiver.model.buildKuiver
import com.dk.kuiver.model.layout.LayoutConfig
import dev.kuml.layout.LayoutResult
import dev.kuml.layout.NodeId
import dev.kuml.layout.bridge.uml.UmlActivityFrameGeometry

/**
 * Adapts a [LayoutResult] into the data structures required by Kuiver.
 *
 * This object is plain Kotlin (no Compose runtime) and can therefore be
 * tested without an active composition.
 *
 * **Deviations from spec:**
 * - `LayoutResult.nodes` is `Map<NodeId, NodeLayout>` (not a `List`).
 *   `NodeLayout.bounds` is a `Rect(origin: Point, size: Size)` — so
 *   position is `bounds.origin.x/y` and dimensions are `bounds.size.width/height`.
 * - `LayoutResult.edges` is `Map<EdgeId, EdgeRoute>` — source/target IDs are
 *   resolved via a separate `LayoutGraph`, but the renderer only needs positions
 *   for the `LayoutConfig.Custom` provider. Edge IDs are passed through directly.
 * - `KuiverNode.dimensions` uses `Dp`, not raw `Float`. Values from the
 *   `LayoutResult` are in abstract pixels; they are wrapped in `.dp` so Kuiver
 *   treats them as density-independent points. `KuiverNode.position` is
 *   `DpOffset` (not `androidx.compose.ui.geometry.Offset`) — both axes are
 *   converted via `.dp` individually, same as the dimensions above.
 * - `LayoutConfig.Custom` accepts a `(Kuiver, LayoutConfig) -> Kuiver` provider
 *   (not `(Kuiver) -> Map<id, Offset>`). The provider returns a *new* Kuiver
 *   with node positions already set — our positions come from the `LayoutResult`.
 *   Since kuiver 0.4.1, `Kuiver` itself is immutable: the mutable `addNode`/
 *   `addEdge` pair now lives on `com.dk.kuiver.model.KuiverBuilder` (the
 *   `buildKuiver { }` lambda receiver, used in [toKuiver] below), while code
 *   that already holds a `Kuiver` instance builds the updated graph functionally
 *   via `withNodes`/`withEdges` — nodes first, because `withEdge`/`withEdges`
 *   validate that both endpoints already exist and throw `IllegalArgumentException`
 *   otherwise.
 */
internal object KuiverGraphAdapter {
    private const val NARY_NODE_SUFFIX: String = "#nary"

    /**
     * Converts a [LayoutResult] into a [Kuiver] graph with absolute positions
     * and dimensions taken from the layout result.
     *
     * Only nodes are populated with positions/dimensions; edges carry IDs only.
     * The Kuiver layout step is bypassed by [layoutConfig].
     *
     * UML-0081: each drawable plan in [frames] becomes a synthetic node (`"<activityId>#activity-frame"`) added before
     * all element nodes, so the frame is drawn below its content. With the default empty list nothing changes.
     *
     * UML-0087: UML edge IDs are element IDs, not `source--target`, so such edges had no Kuiver edge at all. An edge whose
     * ID is a key of [edgeEndpoints] (activity edges, `id -> (sourceId, targetId)`) is added with those endpoints, if
     * both nodes exist; a pair is added once. With the default empty map nothing changes.
     */
    internal fun toKuiver(
        layoutResult: LayoutResult,
        frames: List<UmlActivityFrameGeometry.Plan> = emptyList(),
        edgeEndpoints: Map<String, Pair<String, String>> = emptyMap(),
    ): Kuiver =
        buildKuiver {
            val addedPairs = HashSet<Pair<String, String>>()
            for ((frameId, plan) in KuiverActivityFrames.index(frames)) {
                addNode(
                    KuiverNode(
                        id = frameId,
                        dimensions = NodeDimensions(width = plan.frame.size.width.dp, height = plan.frame.size.height.dp),
                        position = DpOffset(x = plan.frame.origin.x.dp, y = plan.frame.origin.y.dp),
                    ),
                )
            }
            // UML-0091: the swimlanes of the partitions, over the frame and under the element nodes.
            for ((laneId, entry) in KuiverActivityFrames.laneIndex(frames)) {
                val r = entry.lane.rect
                addNode(
                    KuiverNode(
                        id = laneId,
                        dimensions = NodeDimensions(width = r.size.width.dp, height = r.size.height.dp),
                        position = DpOffset(x = r.origin.x.dp, y = r.origin.y.dp),
                    ),
                )
            }
            // UML-0093: regions over the lanes; structured nodes are the element nodes themselves (see below).
            for ((regionId, region) in KuiverActivityFrames.regionIndex(frames)) {
                val r = region.rect
                addNode(
                    KuiverNode(
                        id = regionId,
                        dimensions = NodeDimensions(width = r.size.width.dp, height = r.size.height.dp),
                        position = DpOffset(x = r.origin.x.dp, y = r.origin.y.dp),
                    ),
                )
            }
            // A structured node is drawn before its children (outer before inner), every other node in layout order.
            val structuredFirst = KuiverActivityFrames.structuredIndex(frames).keys.toList()
            val orderedNodes =
                layoutResult.nodes.entries.sortedBy { e -> structuredFirst.indexOf(e.key.value).let { if (it < 0) Int.MAX_VALUE else it } }
            orderedNodes.forEach { (nodeId, nodeLayout) ->
                // UML-0053: the diamond of an n-ary association is not drawn by this renderer (documented limit).
                if (nodeId.value.endsWith(NARY_NODE_SUFFIX)) return@forEach
                addNode(
                    KuiverNode(
                        id = nodeId.value,
                        dimensions =
                            NodeDimensions(
                                width = nodeLayout.bounds.size.width.dp,
                                height = nodeLayout.bounds.size.height.dp,
                            ),
                        position =
                            DpOffset(
                                x = nodeLayout.bounds.origin.x.dp,
                                y = nodeLayout.bounds.origin.y.dp,
                            ),
                    ),
                )
            }
            // UML-0093: the bolts over the element nodes (bolt size and colour as in the SVG output).
            for ((boltId, mark) in KuiverActivityFrames.boltIndex(frames)) {
                addNode(
                    KuiverNode(
                        id = boltId,
                        dimensions =
                            NodeDimensions(
                                width = UmlActivityFrameGeometry.BOLT_W.dp,
                                height = UmlActivityFrameGeometry.BOLT_H.dp,
                            ),
                        position =
                            DpOffset(
                                x = (mark.center.x - UmlActivityFrameGeometry.BOLT_W / 2f).dp,
                                y = (mark.center.y - UmlActivityFrameGeometry.BOLT_H / 2f).dp,
                            ),
                    ),
                )
            }
            layoutResult.edges.forEach { (edgeId, edgeRoute) ->
                // Edge IDs encode "sourceId--targetId" by convention from the Layout-Bridge.
                // In V1 we add the edge only if both node IDs are present; the display
                // positions come from the EdgeRoute, not from Kuiver routing.
                val endpoints = edgeEndpoints[edgeId.value]
                if (endpoints != null) {
                    val known = layoutResult.nodes.keys
                    if (NodeId(endpoints.first) in known && NodeId(endpoints.second) in known && addedPairs.add(endpoints)) {
                        addEdge(KuiverEdge(fromId = endpoints.first, toId = endpoints.second))
                    }
                    return@forEach
                }
                val parts = edgeId.value.split("--", limit = 2)
                if (parts.size == 2) {
                    addEdge(KuiverEdge(fromId = parts[0], toId = parts[1]))
                }
            }
        }

    /**
     * Returns a [LayoutConfig.Custom] that reproduces the positions already stored
     * in the provided [LayoutResult] exactly — i.e. it is a no-op layout pass.
     *
     * The provider receives the measured [Kuiver] (post-measurement) and returns it
     * unchanged; Kuiver then uses the positions already set via [toKuiver].
     */
    internal fun layoutConfig(
        layoutResult: LayoutResult,
        frames: List<UmlActivityFrameGeometry.Plan> = emptyList(),
    ): LayoutConfig.Custom {
        val frameRects = KuiverActivityFrames.index(frames).mapValues { it.value.frame }
        return LayoutConfig.Custom(
            provider = { kuiver, _ ->
                // Positions are already baked into the KuiverNodes by toKuiver().
                // We only need to apply the LayoutResult positions onto the measured
                // graph (which may have had null dimensions filled in by Kuiver).
                // Kuiver is immutable since 0.4.1, so the updated graph is built
                // functionally instead of via the old addNode/addEdge mutation —
                // nodes before edges, since withEdges validates both endpoints exist.
                val positionedNodes =
                    kuiver.nodes.map { (id, node) ->
                        val nodeId = dev.kuml.layout.NodeId(id)
                        val nodeLayout = layoutResult.nodes[nodeId]
                        if (nodeLayout != null) {
                            node.copy(
                                position =
                                    DpOffset(
                                        x = nodeLayout.bounds.origin.x.dp,
                                        y = nodeLayout.bounds.origin.y.dp,
                                    ),
                            )
                        } else {
                            frameRects[id]?.let { frame ->
                                node.copy(position = DpOffset(x = frame.origin.x.dp, y = frame.origin.y.dp))
                            } ?: node
                        }
                    }
                Kuiver().withNodes(positionedNodes).withEdges(kuiver.edges)
            },
        )
    }
}
