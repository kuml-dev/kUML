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
import kotlin.math.hypot

internal const val LABEL_BOX_HEIGHT_PX: Float = 14f
private const val LABEL_GAP_BELOW_PX: Float = 2f
private const val LABEL_GAP_SIDE_PX: Float = 4f
private const val LABEL_ARROW_DROP_PX: Float = 12f
private const val LABEL_STACK_PX: Float = 16f

/** Room an arrow head takes at the end of a route: its length along the last segment and half its width. */
private const val ARROW_HEAD_LENGTH_PX: Float = 12f
private const val ARROW_HEAD_HALF_PX: Float = 6f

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
 * The label rectangle of every labelled event, gateway, data store and data object, in the order of the layout nodes: below the symbol when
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
    val arrowHeads = arrowHeads(scene = scene, routes = layout.edges.mapKeys { it.key.value }.mapValues { it.value.points() })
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

        val centreY =
            bounds.top +
                when (symbol.shape) {
                    SymbolShape.GATEWAY -> GATEWAY_HALF_H_PX
                    SymbolShape.EVENT -> EVENT_CENTRE_Y_PX
                    SymbolShape.STORE -> STORE_SHAPE_H_PX / 2f
                    SymbolShape.DATA_OBJECT -> DATA_OBJECT_SHAPE_H_PX / 2f
                }
        val halfShape =
            when (symbol.shape) {
                SymbolShape.GATEWAY, SymbolShape.STORE, SymbolShape.DATA_OBJECT -> bounds.size.width / 2f
                SymbolShape.EVENT -> EVENT_RADIUS_PX
            }
        val size = Size(width = width, height = LABEL_BOX_HEIGHT_PX)
        val below = belowBox(symbol = symbol, bounds = bounds, width = width)
        val sideY = centreY - LABEL_BOX_HEIGHT_PX / 2f
        val right = Rect(origin = Point(x = bounds.cx + halfShape + LABEL_GAP_SIDE_PX, y = sideY), size = size)
        val left = Rect(origin = Point(x = bounds.cx - halfShape - LABEL_GAP_SIDE_PX - width, y = sideY), size = size)
        val dropped = if (symbol.nodeId in arrowBelow) below.lowered(LABEL_ARROW_DROP_PX) else below

        fun fits(box: Rect): Boolean = canHoldLabel(scene = scene, layout = layout, containerId = symbol.containerId, box = box)

        val boundary = boundaryCandidates(scene = scene, layout = layout, symbol = symbol, bounds = bounds, width = width)
        if (boundary != null) {
            fun headFree(box: Rect): Boolean = box.inflated(-0.5f).let { core -> arrowHeads.none { core.intersects(it) } }

            // Free of lines first, then a line behind the halo, and only as a last resort over an arrow head.
            val places = boundary.preferred + boundary.fallbacks
            placed[symbol.nodeId] =
                places.firstOrNull { free(it) && headFree(it) && fits(it) }
                    ?: places.firstOrNull { clearOfShapes(it) && headFree(it) && fits(it) }
                    ?: places.firstOrNull { clearOfShapes(it) && fits(it) }
                    ?: boundary.preferred.first()
            continue
        }

        // Fallbacks under the symbol, further down when a neighbour is in the way.
        val stacked = listOf(0f, 1f, 2f).map { dropped.copy(origin = dropped.origin.copy(y = dropped.origin.y + it * LABEL_STACK_PX)) }
        placed[symbol.nodeId] =
            listOf(below, right, left).firstOrNull { free(it) && fits(it) }
                ?: stacked.firstOrNull { clearOfShapes(it) && fits(it) }
                ?: dropped
    }
    return placed
}

private data class LabelCandidates(
    val preferred: List<Rect>,
    val fallbacks: List<Rect>,
)

/** Label places of a boundary event, all outside its host; null for every other symbol. */
private fun boundaryCandidates(
    scene: RefineScene,
    layout: LayoutResult,
    symbol: RefineSymbol,
    bounds: Rect,
    width: Float,
): LabelCandidates? {
    val hostId = scene.hostOf(symbol.nodeId) ?: return null
    val host = hostRect(layout = layout, hostId = hostId) ?: return null
    val cx = bounds.cx
    val cy = bounds.top + EVENT_CENTRE_Y_PX

    fun box(
        x: Float,
        y: Float,
    ) = Rect(origin = Point(x = x, y = y), size = Size(width = width, height = LABEL_BOX_HEIGHT_PX))

    fun shifted(
        base: Rect,
        step: Float,
    ) = listOf(1f, 2f).map { base.lowered(it * step) }
    return when (sideOf(host = host, p = Point(x = cx, y = cy))) {
        Side.BOTTOM -> {
            val under = box(x = cx - width / 2f, y = cy + 18f)
            LabelCandidates(
                preferred = listOf(box(x = cx + 20f, y = host.bottom + 4f), box(x = cx - 20f - width, y = host.bottom + 4f), under),
                fallbacks = shifted(base = under, step = LABEL_STACK_PX),
            )
        }
        Side.TOP -> {
            val over = box(x = cx - width / 2f, y = cy - 32f)
            LabelCandidates(
                preferred = listOf(box(x = cx + 20f, y = host.top - 18f), box(x = cx - 20f - width, y = host.top - 18f), over),
                fallbacks = shifted(base = over, step = -LABEL_STACK_PX),
            )
        }
        Side.RIGHT -> {
            val lower = box(x = host.right + 4f, y = cy + 18f)
            LabelCandidates(
                preferred = listOf(box(x = host.right + 4f, y = cy - 32f), lower, box(x = cx + 20f, y = cy - 7f)),
                fallbacks = shifted(base = lower, step = LABEL_STACK_PX),
            )
        }
        Side.LEFT -> {
            val lower = box(x = host.left - 4f - width, y = cy + 18f)
            LabelCandidates(
                preferred = listOf(box(x = host.left - 4f - width, y = cy - 32f), lower, box(x = cx - 20f - width, y = cy - 7f)),
                fallbacks = shifted(base = lower, step = LABEL_STACK_PX),
            )
        }
    }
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

/** The places of the arrow heads at the targets of all flows; associations of notes have none. */
private fun arrowHeads(
    scene: RefineScene,
    routes: Map<String, List<Point>>,
): List<Rect> =
    routes.mapNotNull { (id, pts) ->
        if (pts.size < 2 || scene.edgeEnds[id]?.first in scene.noteIds) return@mapNotNull null
        val tip = pts.last()
        val previous = pts[pts.size - 2]
        val length = hypot(tip.x - previous.x, tip.y - previous.y)
        if (!(length > 0f)) return@mapNotNull null
        val ux = (tip.x - previous.x) / length
        val uy = (tip.y - previous.y) / length
        val base = Point(x = tip.x - ux * ARROW_HEAD_LENGTH_PX, y = tip.y - uy * ARROW_HEAD_LENGTH_PX)
        val halfX = abs(uy) * ARROW_HEAD_HALF_PX
        val halfY = abs(ux) * ARROW_HEAD_HALF_PX
        rectOf(
            left = minOf(tip.x, base.x) - halfX,
            top = minOf(tip.y, base.y) - halfY,
            right = maxOf(tip.x, base.x) + halfX,
            bottom = maxOf(tip.y, base.y) + halfY,
        )
    }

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
            val width = name.length * BpmnLayoutRefinement.LABEL_CHAR_PX
            val boundary = boundaryCandidates(scene = scene, layout = layout, symbol = symbol, bounds = bounds, width = width)
            if (boundary != null) {
                put(symbol.nodeId, boundary.preferred.first())
                continue
            }
            val below = belowBox(symbol = symbol, bounds = bounds, width = width)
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
