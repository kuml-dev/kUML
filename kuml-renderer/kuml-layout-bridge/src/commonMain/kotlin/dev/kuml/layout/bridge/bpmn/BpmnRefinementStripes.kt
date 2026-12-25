package dev.kuml.layout.bridge.bpmn

import dev.kuml.layout.GroupId
import dev.kuml.layout.LayoutResult
import dev.kuml.layout.NodeId
import dev.kuml.layout.Rect
import dev.kuml.layout.bridge.note.BpmnNotePlacement
import dev.kuml.layout.bridge.note.bottom
import dev.kuml.layout.bridge.note.left
import dev.kuml.layout.bridge.note.rectOf
import dev.kuml.layout.bridge.note.right
import dev.kuml.layout.bridge.note.top

/**
 * Gives all horizontal pools the same left and right edge and turns the lanes of a pool into full-width stripes. A side
 * that would run over a foreign node or frame stays; lines may cross a pool, message flows do that anyway.
 */
internal fun stretchPoolsAndLanes(
    scene: RefineScene,
    layout: LayoutResult,
): LayoutResult {
    val pools = scene.containers.filter { it.kind == ContainerKind.POOL && it.horizontal }
    val frames = pools.mapNotNull { layout.groups[GroupId(it.id)]?.bounds }
    if (frames.isEmpty()) return layout
    val left = frames.minOf { it.left }
    val right = frames.maxOf { it.right }
    var current = layout
    for (pool in pools) {
        for (side in listOf(Side.LEFT, Side.RIGHT)) {
            val frame = current.groups[GroupId(pool.id)]?.bounds ?: continue
            val grown =
                if (side == Side.LEFT) {
                    rectOf(left = left, top = frame.top, right = frame.right, bottom = frame.bottom)
                } else {
                    rectOf(left = frame.left, top = frame.top, right = right, bottom = frame.bottom)
                }
            if (grown.size.width - frame.size.width <= GEOMETRY_EPS) continue
            val strip = stripOf(old = frame, new = grown, side = side)
            if (isBlocked(scene = scene, layout = current, containerId = pool.id, strip = strip, checkEdges = false)) continue
            current = withFrame(scene = scene, layout = current, containerId = pool.id, frame = grown)
        }
        current = stripeLanes(scene = scene, layout = current, pool = pool)
    }
    return current
}

/** The vertical extent of everything a lane holds, labels included; null for an empty lane. */
private fun memberSpan(
    scene: RefineScene,
    layout: LayoutResult,
    laneId: String,
    boxes: Map<String, Rect>,
): Pair<Float, Float>? {
    val rects =
        scene
            .subtreeMembersOf(laneId)
            .flatMap { id -> listOfNotNull(layout.nodes[NodeId(id)]?.bounds, boxes[id]) }
    if (rects.isEmpty()) return null
    return rects.minOf { it.top } to rects.maxOf { it.bottom }
}

/**
 * Every direct lane gets the pool's full width. If the pool's nodes all lie in lanes and the lanes' contents do not
 * interleave, the lanes also tile the pool's height; the boundaries are computed from the contents alone, so the pass
 * stays idempotent. Nested lanes keep their place.
 */
private fun stripeLanes(
    scene: RefineScene,
    layout: LayoutResult,
    pool: RefineContainer,
): LayoutResult {
    val frame = layout.groups[GroupId(pool.id)]?.bounds ?: return layout
    val lanes = scene.containers.filter { it.parentId == pool.id && layout.groups.containsKey(GroupId(it.id)) }
    if (lanes.isEmpty()) return layout
    val boxes = symbolLabelBoxes(scene = scene, layout = layout, maxWidth = MAX_GROWTH_LABEL_PX)
    val spans = lanes.mapNotNull { lane -> memberSpan(scene = scene, layout = layout, laneId = lane.id, boxes = boxes)?.let { lane to it } }
    val sorted = spans.sortedBy { it.second.first }
    val tiles =
        spans.size == lanes.size &&
            scene.memberOf.values.none { it == pool.id } &&
            lanes.none { it.hasLanes } &&
            (1 until sorted.size).all { sorted[it - 1].second.second <= sorted[it].second.first }

    val bounds = LinkedHashMap<String, Rect>()
    val laneLeft = frame.left + BpmnNotePlacement.POOL_BAND_PX
    if (tiles) {
        var top = frame.top
        for (i in sorted.indices) {
            val bottom = if (i == sorted.lastIndex) frame.bottom else (sorted[i].second.second + sorted[i + 1].second.first) / 2f
            bounds[sorted[i].first.id] = rectOf(left = laneLeft, top = top, right = frame.right, bottom = bottom)
            top = bottom
        }
    } else {
        for (lane in lanes.filter { !it.hasLanes }) {
            val own = layout.groups.getValue(GroupId(lane.id)).bounds
            val wide = rectOf(left = laneLeft, top = own.top, right = frame.right, bottom = own.bottom)
            val blocked = isBlocked(scene = scene, layout = layout, containerId = lane.id, strip = wide, checkEdges = false)
            // The new area contains the lane's own content; only foreign things count, which the check above excludes.
            if (!blocked) bounds[lane.id] = wide
        }
    }
    var current = layout
    for ((id, rect) in bounds) current = withFrame(scene = scene, layout = current, containerId = id, frame = rect)
    return current
}
