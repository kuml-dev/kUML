package dev.kuml.layout.bridge.bpmn

import dev.kuml.layout.GroupId
import dev.kuml.layout.LayoutResult
import dev.kuml.layout.NodeId
import dev.kuml.layout.Point
import dev.kuml.layout.Rect
import dev.kuml.layout.Size
import dev.kuml.layout.bridge.note.BpmnNotePlacement
import dev.kuml.layout.bridge.note.TitleBand
import dev.kuml.layout.bridge.note.bottom
import dev.kuml.layout.bridge.note.cx
import dev.kuml.layout.bridge.note.inflated
import dev.kuml.layout.bridge.note.intersects
import dev.kuml.layout.bridge.note.left
import dev.kuml.layout.bridge.note.rectOf
import dev.kuml.layout.bridge.note.right
import dev.kuml.layout.bridge.note.segmentIntersectsRect
import dev.kuml.layout.bridge.note.top
import kotlin.math.abs

internal const val LABEL_BOX_HEIGHT_PX: Float = 14f
private const val LABEL_GAP_BELOW_PX: Float = 2f
private const val LABEL_GAP_SIDE_PX: Float = 4f
private const val LABEL_ARROW_DROP_PX: Float = 12f
private const val LABEL_STACK_PX: Float = 16f

/** Where the title of an expanded sub-process is drawn: centred, from 8 to 24 px below its top. */
internal fun subProcessTitle(
    frame: Rect,
    title: String,
): Rect {
    val width = title.length * BpmnLayoutRefinement.LABEL_CHAR_PX
    return rectOf(left = frame.cx - width / 2f, top = frame.top + 8f, right = frame.cx + width / 2f, bottom = frame.top + 24f)
}

private fun titleObstacle(
    container: RefineContainer,
    frame: Rect,
): Rect? =
    when (container.kind) {
        ContainerKind.SUBPROCESS -> container.title?.let { subProcessTitle(frame = frame, title = it) }
        ContainerKind.POOL -> TitleBand(width = BpmnNotePlacement.POOL_BAND_PX, horizontal = container.horizontal).outer(frame)
        ContainerKind.LANE -> TitleBand(width = BpmnNotePlacement.LANE_BAND_PX, horizontal = container.horizontal).outer(frame)
    }

/**
 * The label rectangle of every labelled event and gateway, in the order of the layout nodes: below the symbol when
 * nothing crosses that place, else right, else left, else below with the line running behind it (halo). [maxWidth]
 * caps the width used for container growth.
 */
internal fun symbolLabelBoxes(
    scene: RefineScene,
    layout: LayoutResult,
    maxWidth: Float = Float.MAX_VALUE,
): Map<String, Rect> {
    val placed = LinkedHashMap<String, Rect>()
    val routes = layout.edges.values.map { it.points() }
    val groupIds =
        layout.groups.keys
            .map { it.value }
            .toSet()
    val nodeRects =
        layout.nodes.entries
            .filter { it.key.value !in groupIds && (it.value.bounds.size.width > 0f || it.value.bounds.size.height > 0f) }
            .associate { it.key.value to it.value.bounds }
    val frames =
        scene.containers.mapNotNull { c -> layout.groups[GroupId(c.id)]?.let { c to it.bounds } }
    val arrowBelow = symbolsWithArrowBelow(scene = scene, layout = layout)
    for (symbol in scene.symbols) {
        val name = symbol.label?.takeIf { it.isNotBlank() } ?: continue
        val bounds = layout.nodes[NodeId(symbol.nodeId)]?.bounds ?: continue
        val width = minOf(name.length * BpmnLayoutRefinement.LABEL_CHAR_PX, maxWidth)
        val chain = scene.chainOf(symbol.containerId)

        /** No node, label or frame in the way; lines are allowed (the halo covers them). */
        fun clearOfShapes(box: Rect): Boolean {
            val core = box.inflated(-0.5f)
            return nodeRects.none { (id, r) -> id != symbol.nodeId && core.intersects(r) } &&
                placed.values.none { core.intersects(it) } &&
                frames.none { (c, frame) ->
                    (titleObstacle(container = c, frame = frame)?.intersects(core) == true) || (c.id !in chain && core.intersects(frame))
                }
        }

        fun free(box: Rect): Boolean {
            val core = box.inflated(-0.5f)
            val crossed =
                routes.any { pts -> (0 until pts.size - 1).any { segmentIntersectsRect(a = pts[it], b = pts[it + 1], r = core) } }
            return !crossed && clearOfShapes(box)
        }

        val centreY = if (symbol.isGateway) bounds.top + GATEWAY_HALF_H_PX else bounds.top + EVENT_CENTRE_Y_PX
        val halfShape = if (symbol.isGateway) bounds.size.width / 2f else EVENT_RADIUS_PX
        val size = Size(width = width, height = LABEL_BOX_HEIGHT_PX)
        val below = belowBox(symbol = symbol, bounds = bounds, width = width)
        val sideY = centreY - LABEL_BOX_HEIGHT_PX / 2f
        val right = Rect(origin = Point(x = bounds.cx + halfShape + LABEL_GAP_SIDE_PX, y = sideY), size = size)
        val left = Rect(origin = Point(x = bounds.cx - halfShape - LABEL_GAP_SIDE_PX - width, y = sideY), size = size)
        val dropped = if (symbol.nodeId in arrowBelow) below.lowered(LABEL_ARROW_DROP_PX) else below

        fun fits(box: Rect): Boolean = canHoldLabel(scene = scene, layout = layout, containerId = symbol.containerId, box = box)

        // Fallbacks under the symbol, further down when a neighbour is in the way.
        val stacked = listOf(0f, 1f, 2f).map { dropped.copy(origin = dropped.origin.copy(y = dropped.origin.y + it * LABEL_STACK_PX)) }
        placed[symbol.nodeId] =
            listOf(below, right, left).firstOrNull { free(it) && fits(it) }
                ?: stacked.firstOrNull { clearOfShapes(it) && fits(it) }
                ?: dropped
    }
    return placed
}

private fun belowBox(
    symbol: RefineSymbol,
    bounds: Rect,
    width: Float,
): Rect =
    Rect(
        origin = Point(x = bounds.cx - width / 2f, y = shapeBottom(symbol = symbol, bounds = bounds) + LABEL_GAP_BELOW_PX),
        size = Size(width = width, height = LABEL_BOX_HEIGHT_PX),
    )

private fun Rect.lowered(by: Float): Rect = copy(origin = origin.copy(y = origin.y + by))

/** Ids of the nodes where an arrow head arrives at the lower side or a message flow leaves there. */
private fun symbolsWithArrowBelow(
    scene: RefineScene,
    layout: LayoutResult,
): Set<String> =
    buildSet {
        for ((id, route) in layout.edges) {
            val ends = scene.edgeEnds[id.value] ?: continue
            val pts = route.points()
            if (pts.size < 2) continue

            // The side is told by the direction of the end segment, so it is the same before and after contour clipping.
            fun below(
                end: Point,
                next: Point,
            ) = next.y > end.y && abs(next.y - end.y) >= abs(next.x - end.x)
            if (below(end = pts.last(), next = pts[pts.size - 2])) add(ends.second)
            if (id.value in scene.messageFlowIds && below(end = pts.first(), next = pts[1])) add(ends.first)
        }
    }

/** Label placement for diagrams above the refinement limits: below the symbol, without looking for obstacles. */
internal fun simpleLabelBoxes(
    scene: RefineScene,
    layout: LayoutResult,
): Map<String, Rect> {
    val arrowBelow = symbolsWithArrowBelow(scene = scene, layout = layout)
    return buildMap {
        for (symbol in scene.symbols) {
            val name = symbol.label?.takeIf { it.isNotBlank() } ?: continue
            val bounds = layout.nodes[NodeId(symbol.nodeId)]?.bounds ?: continue
            val below = belowBox(symbol = symbol, bounds = bounds, width = name.length * BpmnLayoutRefinement.LABEL_CHAR_PX)
            put(symbol.nodeId, if (symbol.nodeId in arrowBelow) below.lowered(LABEL_ARROW_DROP_PX) else below)
        }
    }
}

/** Writes the label rectangles into [dev.kuml.layout.NodeLayout.labels], always computed from the geometry. */
internal fun placeSymbolLabels(
    scene: RefineScene,
    layout: LayoutResult,
    boxes: Map<String, Rect> = symbolLabelBoxes(scene = scene, layout = layout),
): LayoutResult {
    val symbolIds = scene.symbols.map { it.nodeId }.toSet()
    return layout.copy(
        nodes =
            layout.nodes.mapValues { (id, node) ->
                if (id.value !in symbolIds) return@mapValues node
                val box = boxes[id.value]
                val labels = node.labels - BpmnLayoutRefinement.NODE_LABEL_KEY
                node.copy(labels = if (box == null) labels else labels + (BpmnLayoutRefinement.NODE_LABEL_KEY to box))
            },
    )
}
