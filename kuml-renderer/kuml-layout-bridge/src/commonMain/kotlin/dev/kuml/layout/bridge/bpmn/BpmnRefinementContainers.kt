package dev.kuml.layout.bridge.bpmn

import dev.kuml.layout.EdgeId
import dev.kuml.layout.GroupId
import dev.kuml.layout.GroupLayout
import dev.kuml.layout.LayoutResult
import dev.kuml.layout.NodeId
import dev.kuml.layout.Point
import dev.kuml.layout.Rect
import dev.kuml.layout.bridge.note.BpmnNotePlacement
import dev.kuml.layout.bridge.note.bottom
import dev.kuml.layout.bridge.note.intersects
import dev.kuml.layout.bridge.note.left
import dev.kuml.layout.bridge.note.rectOf
import dev.kuml.layout.bridge.note.right
import dev.kuml.layout.bridge.note.segmentIntersectsRect
import dev.kuml.layout.bridge.note.top
import dev.kuml.layout.bridge.note.union
import kotlin.math.abs

/** Free space between the content of a container and its frame (or title band). */
private const val INNER_MARGIN_PX: Float = 4f

/** Upper bound of the label width that may grow a container (denial-of-service guard against huge names). */
internal const val MAX_GROWTH_LABEL_PX: Float = 2000f

internal enum class Side { LEFT, TOP, RIGHT, BOTTOM }

/** Grows containers so that member labels and child containers lie inside them; innermost containers first. */
internal fun growContainers(
    scene: RefineScene,
    layout: LayoutResult,
): LayoutResult {
    val boxes = symbolLabelBoxes(scene = scene, layout = layout, maxWidth = MAX_GROWTH_LABEL_PX)
    val footprints = boundaryFootprints(scene = scene, layout = layout)
    var current = layout
    for (container in scene.containers.sortedByDescending { scene.chainOf(it.id).size }) {
        current =
            growOne(scene = scene, layout = current, container = container, boxes = boxes, extra = footprints[container.id].orEmpty())
    }
    return current
}

private fun growOne(
    scene: RefineScene,
    layout: LayoutResult,
    container: RefineContainer,
    boxes: Map<String, Rect>,
    extra: List<Rect>,
): LayoutResult {
    val old = layout.groups[GroupId(container.id)]?.bounds ?: return layout

    // What the frame has to hold: labels (preferably with a margin) and child frames.
    val labels = scene.directMembers[container.id].orEmpty().mapNotNull { boxes[it] } + extra
    val children =
        scene.childrenOf[container.id]
            .orEmpty()
            .mapNotNull { layout.groups[GroupId(it.id)]?.bounds }
            .map { container.areaForChild(it) }

    fun needed(margin: Float): Rect? =
        (labels.map { container.areaForLabel(box = it, margin = margin) } + children)
            .filter { it.isFinite() }
            .reduceOrNull { a, b -> a.union(b) }
    val preferred = needed(INNER_MARGIN_PX) ?: return layout
    val flush = needed(0f) ?: return layout

    val frame =
        grownFrame(scene = scene, layout = layout, containerId = container.id, preferred = preferred, flush = flush) ?: return layout
    return if (frame == old) layout else withFrame(scene = scene, layout = layout, containerId = container.id, frame = frame)
}

/**
 * What boundary events need in their containers besides the labels: the event circles and the flows that lead to or
 * from them, each flow in the innermost container holding both of its ends.
 */
private fun boundaryFootprints(
    scene: RefineScene,
    layout: LayoutResult,
): Map<String, List<Rect>> {
    if (scene.placedIds.isEmpty()) return emptyMap()
    val out = HashMap<String, MutableList<Rect>>()
    for (id in scene.placedIds) {
        val container = scene.memberOf[id] ?: continue
        val bounds = layout.nodes[NodeId(id)]?.bounds ?: continue
        out.getOrPut(container) { mutableListOf() }.add(bounds)
    }
    for ((id, ends) in scene.edgeEnds) {
        if (ends.first !in scene.placedIds && ends.second !in scene.placedIds) continue
        val points = layout.edges[EdgeId(id)]?.points() ?: continue
        val container = scene.innermostCommon(a = ends.first, b = ends.second) ?: continue
        out.getOrPut(container) { mutableListOf() }.add(
            rectOf(
                left = points.minOf { it.x },
                top = points.minOf { it.y },
                right = points.maxOf { it.x },
                bottom = points.maxOf { it.y },
            ),
        )
    }
    return out
}

internal val RefineContainer.titleBandPx: Float
    get() =
        when (kind) {
            ContainerKind.POOL -> BpmnNotePlacement.POOL_BAND_PX
            ContainerKind.LANE -> BpmnNotePlacement.LANE_BAND_PX
            ContainerKind.SUBPROCESS -> 0f
        }

/**
 * The area this container's frame has to cover for a member label: the title band plus [margin] around [box]. A lane's
 * content may start right at its band, and a sub-process has no margin above its content; a pool with lanes therefore
 * starts its content at least 58 px right of the pool, without lanes 34 px.
 */
private fun RefineContainer.areaForLabel(
    box: Rect,
    margin: Float,
): Rect {
    val leftMargin = if (kind == ContainerKind.LANE) 0f else margin
    val topMargin = if (kind == ContainerKind.SUBPROCESS) 0f else margin
    return rectOf(
        left = box.left - (if (horizontal) titleBandPx else 0f) - leftMargin,
        top = box.top - (if (horizontal) 0f else titleBandPx) - topMargin,
        right = box.right + margin,
        bottom = box.bottom + margin,
    )
}

/** The area this container's frame has to cover for a child frame: flush, so that stripe lanes fill their pool. */
private fun RefineContainer.areaForChild(child: Rect): Rect =
    rectOf(
        left = child.left - (if (horizontal) titleBandPx else 0f),
        top = child.top - (if (horizontal) 0f else titleBandPx),
        right = child.right,
        bottom = child.bottom,
    )

/**
 * The frame of [containerId] after growing each side to [preferred], or only to [flush] where just the margin is
 * blocked. A side that is blocked even then keeps its place. Null if the container has no frame.
 */
private fun grownFrame(
    scene: RefineScene,
    layout: LayoutResult,
    containerId: String,
    preferred: Rect,
    flush: Rect,
): Rect? {
    var frame = layout.groups[GroupId(containerId)]?.bounds ?: return null
    // Checked here and not in the caller, so that canHoldLabel gives the same answer.
    if (scene.isFrozen(containerId)) return frame
    for (side in Side.entries) {
        for (needed in listOf(preferred, flush)) {
            val grown =
                when (side) {
                    Side.LEFT -> rectOf(left = minOf(frame.left, needed.left), top = frame.top, right = frame.right, bottom = frame.bottom)
                    Side.TOP -> rectOf(left = frame.left, top = minOf(frame.top, needed.top), right = frame.right, bottom = frame.bottom)
                    Side.RIGHT ->
                        rectOf(
                            left = frame.left,
                            top = frame.top,
                            right = maxOf(frame.right, needed.right),
                            bottom = frame.bottom,
                        )
                    Side.BOTTOM ->
                        rectOf(
                            left = frame.left,
                            top = frame.top,
                            right = frame.right,
                            bottom = maxOf(frame.bottom, needed.bottom),
                        )
                }
            if (grown.size.width - frame.size.width <= GEOMETRY_EPS && grown.size.height - frame.size.height <= GEOMETRY_EPS) break
            val strip = stripOf(old = frame, new = grown, side = side)
            if (!isBlocked(scene = scene, layout = layout, containerId = containerId, strip = strip)) {
                frame = grown
                break
            }
        }
    }
    return frame
}

/**
 * True if every frame around a symbol in [containerId] holds the label [box] already or can grow until it does,
 * with the same rules as [growContainers] (title bands, blocked sides), at least without margin.
 */
internal fun canHoldLabel(
    scene: RefineScene,
    layout: LayoutResult,
    containerId: String?,
    box: Rect,
): Boolean {
    var child: Rect? = null
    for (id in scene.chainOf(containerId)) {
        val container = scene.container(id) ?: continue
        val preferred: Rect
        val flush: Rect
        val inner = child
        if (inner == null) {
            preferred = container.areaForLabel(box = box, margin = INNER_MARGIN_PX)
            flush = container.areaForLabel(box = box, margin = 0f)
        } else {
            flush = container.areaForChild(inner)
            preferred = flush
        }
        val frame = grownFrame(scene = scene, layout = layout, containerId = id, preferred = preferred, flush = flush) ?: continue
        val holds =
            flush.left >= frame.left - GEOMETRY_EPS &&
                flush.top >= frame.top - GEOMETRY_EPS &&
                flush.right <= frame.right + GEOMETRY_EPS &&
                flush.bottom <= frame.bottom + GEOMETRY_EPS
        if (!holds) return false
        child = frame
    }
    return true
}

private fun Rect.isFinite(): Boolean = left.isFinite() && top.isFinite() && right.isFinite() && bottom.isFinite()

internal fun stripOf(
    old: Rect,
    new: Rect,
    side: Side,
): Rect =
    when (side) {
        Side.LEFT -> rectOf(left = new.left, top = new.top, right = old.left, bottom = new.bottom)
        Side.TOP -> rectOf(left = new.left, top = new.top, right = new.right, bottom = old.top)
        Side.RIGHT -> rectOf(left = old.right, top = new.top, right = new.right, bottom = new.bottom)
        Side.BOTTOM -> rectOf(left = new.left, top = old.bottom, right = new.right, bottom = new.bottom)
    }

/** Least distance between the left edge of a horizontal pool and its content (with lanes: two title bands). */
private const val POOL_CONTENT_LEFT_PX: Float = 34f
private const val LANED_POOL_CONTENT_LEFT_PX: Float = 58f

/**
 * Widens all horizontal pools to the left by the largest shortfall of their title column, so content and labels never
 * run into a title band. A pool whose left side is blocked keeps its place.
 */
internal fun alignPools(
    scene: RefineScene,
    layout: LayoutResult,
): LayoutResult {
    val boxes = symbolLabelBoxes(scene = scene, layout = layout, maxWidth = MAX_GROWTH_LABEL_PX)
    val pools = scene.containers.filter { it.kind == ContainerKind.POOL && it.horizontal }
    var deficit = 0f
    for (pool in pools) {
        val frame = layout.groups[GroupId(pool.id)]?.bounds ?: continue
        val members = scene.subtreeMembersOf(pool.id)
        val contentLeft =
            members
                .flatMap { id -> listOfNotNull(layout.nodes[NodeId(id)]?.bounds?.left, boxes[id]?.left) }
                .filter { it.isFinite() }
                .minOrNull() ?: continue
        val required = if (pool.hasLanes) LANED_POOL_CONTENT_LEFT_PX else POOL_CONTENT_LEFT_PX
        deficit = maxOf(deficit, minOf(frame.left + required - contentLeft, MAX_GROWTH_LABEL_PX))
    }
    if (deficit <= GEOMETRY_EPS) return layout

    var current = layout
    for (pool in pools) {
        val frame = current.groups[GroupId(pool.id)]?.bounds ?: continue
        val grown = rectOf(left = frame.left - deficit, top = frame.top, right = frame.right, bottom = frame.bottom)
        if (isBlocked(
                scene = scene,
                layout = current,
                containerId = pool.id,
                strip = stripOf(old = frame, new = grown, side = Side.LEFT),
            )
        ) {
            continue
        }
        current = withFrame(scene = scene, layout = current, containerId = pool.id, frame = grown)
        for (lane in scene.containers.filter { it.id != pool.id && it.id in scene.descendantsOf(pool.id) }) {
            val own = current.groups[GroupId(lane.id)]?.bounds ?: continue
            val moved = rectOf(left = own.left - deficit, top = own.top, right = own.right, bottom = own.bottom)
            current = withFrame(scene = scene, layout = current, containerId = lane.id, frame = moved)
        }
    }
    return current
}

/** True if the new area of a container would cover a foreign node, frame or line. */
internal fun isBlocked(
    scene: RefineScene,
    layout: LayoutResult,
    containerId: String,
    strip: Rect,
    checkEdges: Boolean = true,
): Boolean {
    val ancestors = scene.chainOf(containerId)
    val descendants = scene.descendantsOf(containerId)
    val members = scene.subtreeMembersOf(containerId)
    val groupIds =
        layout.groups.keys
            .map { it.value }
            .toSet()
    val foreignNode =
        layout.nodes.any { (id, node) ->
            id.value !in members &&
                id.value !in groupIds &&
                (node.bounds.size.width > 0f || node.bounds.size.height > 0f) &&
                strip.intersects(node.bounds)
        }
    if (foreignNode) return true
    val foreignFrame =
        layout.groups.any { (id, group) -> id.value !in ancestors && id.value !in descendants && strip.intersects(group.bounds) }
    if (foreignFrame) return true
    if (!checkEdges) return false

    fun own(id: String) = scene.anchor(id).let { it in members || it in ancestors }
    return layout.edges.any { (id, route) ->
        val ends = scene.edgeEnds[id.value]
        if (ends != null && (own(ends.first) || own(ends.second))) return@any false
        val pts = route.points()
        (0 until pts.size - 1).any { segmentIntersectsRect(a = pts[it], b = pts[it + 1], r = strip) }
    }
}

/** Replaces the frame of [containerId]; routes that end on a moved side of it move along. */
internal fun withFrame(
    scene: RefineScene,
    layout: LayoutResult,
    containerId: String,
    frame: Rect,
): LayoutResult {
    val id = GroupId(containerId)
    val old = layout.groups[id]?.bounds ?: return layout

    fun follow(p: Point): Point {
        val x =
            when {
                abs(p.x - old.left) <= 1f -> frame.left
                abs(p.x - old.right) <= 1f -> frame.right
                else -> p.x
            }
        val y =
            when {
                abs(p.y - old.top) <= 1f -> frame.top
                abs(p.y - old.bottom) <= 1f -> frame.bottom
                else -> p.y
            }
        return Point(x = x, y = y)
    }
    val edges =
        layout.edges.mapValues { (edgeId, route) ->
            val ends = scene.edgeEnds[edgeId.value] ?: return@mapValues route
            val atStart = scene.anchor(ends.first) == containerId
            val atEnd = scene.anchor(ends.second) == containerId
            if (!atStart && !atEnd) return@mapValues route
            val pts = route.points().toMutableList()
            if (atStart) pts[0] = follow(pts[0])
            if (atEnd) pts[pts.size - 1] = follow(pts[pts.size - 1])
            route.withPoints(pts)
        }
    return layout.copy(groups = layout.groups + (id to GroupLayout(bounds = frame)), edges = edges)
}
