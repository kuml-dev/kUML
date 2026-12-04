package dev.kuml.layout.bridge

import dev.kuml.core.model.note.NotePlacement
import dev.kuml.layout.EdgeRoute
import dev.kuml.layout.LayoutGraph
import dev.kuml.layout.LayoutResult
import dev.kuml.layout.NodeId
import dev.kuml.layout.NoteRoom
import dev.kuml.layout.Point
import dev.kuml.layout.Size
import dev.kuml.layout.bridge.note.DefaultNoteMeasure
import dev.kuml.layout.bridge.note.NotePlacementConfig
import dev.kuml.sysml2.IbdDiagram
import dev.kuml.sysml2.Sysml2Model
import dev.kuml.sysml2.projection.sysml2IbdProjection
import kotlin.math.abs
import kotlin.math.hypot

/**
 * Note room of an IBD (PAL Welle Y4): which `ABOVE` / `BELOW` notes may reserve room above or below their part box in the
 * ELK layout, and how much. The layout bridge (room per node) and the note placement glue (home of the note) both derive
 * their data from here, so they cannot drift apart, like [ReqNoteRoom] does for requirement groups.
 *
 * Only a note with exactly one anchor that is a top-level part box is eligible. Notes on ports, nested parts or with several
 * anchors keep the general placement. A note on a connector between two top-level parts is eligible through
 * [eligibleConnectors] (PAL Welle Y14), which reserves the room at both end parts.
 */
internal object IbdNoteRoom {
    /** Gap between stacked notes. */
    const val GAP_PX: Float = 12f

    /** Gap the placer keeps between the box and the note ([NotePlacementConfig.candidateGap]). */
    const val ANCHOR_GAP_PX: Float = 24f

    /** Clearance the placer wants between the note and the part (or line) on the far side; measured: 13 px fails, 17 px fits. */
    const val CLEARANCE_PX: Float = 16f

    /** At most this many notes per side of a node reserve room; further notes take the general placement. */
    const val MAX_PER_SIDE: Int = 2

    /** Upper bound of the room of one side (denial of service guard). */
    const val CAP_PX: Float = 200f

    /** At most this many nodes of one diagram reserve room. */
    const val MAX_NODES: Int = 16

    /** The notes (id and measured size) of one side of one node, in declaration order. */
    class Reserved(
        val nodeId: String,
        val side: NotePlacement,
        val notes: List<Pair<String, Size>>,
    )

    /**
     * The eligible notes, grouped per node and side. [onlyNoteIds] restricts them to the notes that missed their hint in a
     * first run (`null` = all eligible notes).
     */
    fun eligible(
        model: Sysml2Model,
        diagram: IbdDiagram,
        onlyNoteIds: Set<String>? = null,
    ): List<Reserved> {
        if (model.comments.isEmpty()) return emptyList()
        val projection = sysml2IbdProjection(model = model, diagram = diagram)
        val partIds = projection.partNodes.map { it.id }.toSet()
        if (partIds.isEmpty()) return emptyList()
        val shown = model.notesVisibleIn(diagram = diagram, visibleNodeIds = partIds)
        val maxWidth = NotePlacementConfig().maxNoteWidth
        val groups = LinkedHashMap<Pair<String, NotePlacement>, MutableList<Pair<String, Size>>>()
        for (c in shown.comments) {
            // a pinned note has its position and never reserves room
            if (c.note.pin != null) continue
            val side = c.note.placement
            if (side != NotePlacement.ABOVE && side != NotePlacement.BELOW) continue
            if (onlyNoteIds != null && c.id !in onlyNoteIds) continue
            val targets =
                model.commentLinks
                    .filter { it.link.noteId == c.id }
                    .map { it.link.targetId }
                    .distinct()
            val anchor = targets.singleOrNull() ?: continue
            if (anchor !in partIds) continue
            val size = DefaultNoteMeasure.measure(body = c.note.body, maxWidth = maxWidth, kind = c.note.kind)
            val list = groups.getOrPut(anchor to side) { ArrayList() }
            if (list.size < MAX_PER_SIDE) list += c.id to size
        }
        return groups.entries
            .map { (key, notes) -> Reserved(nodeId = key.first, side = key.second, notes = notes) }
            .let { all ->
                val nodes =
                    all
                        .map { it.nodeId }
                        .distinct()
                        .take(MAX_NODES)
                        .toSet()
                all.filter { it.nodeId in nodes }
            }
    }

    /**
     * Height of the room for [notes]: the gap to the box, the notes with a gap between them and the clearance to what lies
     * beyond, capped at [CAP_PX]. ELK adds its own layer spacing on top, so the notes always fit.
     */
    fun heightOf(notes: List<Pair<String, Size>>): Float =
        minOf(
            CAP_PX,
            ANCHOR_GAP_PX + notes.sumOf { it.second.height.toDouble() }.toFloat() + GAP_PX * (notes.size - 1) + CLEARANCE_PX,
        )

    /** The room per node: [NoteRoom.top] for the ABOVE notes, [NoteRoom.bottom] for the BELOW notes. */
    fun rooms(reserved: List<Reserved>): Map<NodeId, NoteRoom> {
        val out = LinkedHashMap<NodeId, NoteRoom>()
        for (r in reserved) {
            val id = NodeId(r.nodeId)
            val old = out[id] ?: NoteRoom()
            val h = heightOf(r.notes)
            out[id] = if (r.side == NotePlacement.ABOVE) old.copy(top = maxOf(old.top, h)) else old.copy(bottom = maxOf(old.bottom, h))
        }
        return out
    }

    /**
     * PAL Welle Y14: the notes on a connector between two top-level parts, as room at both end parts (the part the line starts
     * at and the part it ends at), grouped per part and side. A note qualifies when it has exactly one anchor (a connector),
     * an `ABOVE` / `BELOW` hint, and the connector of the first layout [layout] has a horizontal middle segment (so that
     * above and below mean the same on the page as in the hint). [onlyNoteIds] restricts them to the notes that missed their
     * hint in the first run (`null` = all). At most [MAX_PER_SIDE] notes per connector and side and [MAX_NODES] connectors.
     */
    fun eligibleConnectors(
        model: Sysml2Model,
        diagram: IbdDiagram,
        graph: LayoutGraph,
        layout: LayoutResult,
        onlyNoteIds: Set<String>? = null,
    ): List<Reserved> {
        if (model.comments.isEmpty()) return emptyList()
        val projection = sysml2IbdProjection(model = model, diagram = diagram)
        val partIds = projection.partNodes.map { it.id }.toSet()
        if (partIds.isEmpty()) return emptyList()
        val wireIds = projection.connections.map { it.usage.id }.toSet()
        val shown = model.notesVisibleIn(diagram = diagram, isAnchorVisible = { it in partIds || it in wireIds })
        val maxWidth = NotePlacementConfig().maxNoteWidth

        class Wire(
            val source: String,
            val target: String,
            val side: NotePlacement,
            val notes: MutableList<Pair<String, Size>>,
        )
        val wires = LinkedHashMap<Pair<String, NotePlacement>, Wire>()
        for (c in shown.comments) {
            // a pinned note has its position and never reserves room
            if (c.note.pin != null) continue
            val side = c.note.placement
            if (side != NotePlacement.ABOVE && side != NotePlacement.BELOW) continue
            if (onlyNoteIds != null && c.id !in onlyNoteIds) continue
            val anchor =
                model.commentLinks
                    .filter { it.link.noteId == c.id }
                    .map { it.link.targetId }
                    .distinct()
                    .singleOrNull() ?: continue
            val edge = graph.edges.firstOrNull { it.id.value == "conn:$anchor" || it.id.value == anchor } ?: continue
            val from = edge.source.nodeId.value
            val to = edge.target.nodeId.value
            if (from !in partIds || to !in partIds || from == to) continue
            val route = layout.edges[edge.id] ?: continue
            if (!hasHorizontalMiddle(route)) continue
            val size = DefaultNoteMeasure.measure(body = c.note.body, maxWidth = maxWidth, kind = c.note.kind)
            val wire = wires.getOrPut(edge.id.value to side) { Wire(from, to, side, ArrayList()) }
            if (wire.notes.size < MAX_PER_SIDE) wire.notes += c.id to size
        }
        return wires.values
            .take(MAX_NODES)
            .flatMap { w ->
                listOf(w.source, w.target).map { Reserved(nodeId = it, side = w.side, notes = w.notes.toList()) }
            }
    }

    /** True when the segment of [route] that holds its middle (by length) is horizontal (less than 1 px off). */
    internal fun hasHorizontalMiddle(route: EdgeRoute): Boolean {
        val pts: List<Point> =
            when (route) {
                is EdgeRoute.Direct -> listOf(route.source, route.target)
                is EdgeRoute.OrthogonalRounded -> listOf(route.source) + route.waypoints + route.target
                is EdgeRoute.TreeRounded -> listOf(route.source) + route.waypoints + route.target
                is EdgeRoute.Bezier -> return false
            }
        val segments = pts.zipWithNext()
        val total = segments.sumOf { (p, q) -> hypot((q.x - p.x).toDouble(), (q.y - p.y).toDouble()) }
        var run = 0.0
        for ((p, q) in segments) {
            val len = hypot((q.x - p.x).toDouble(), (q.y - p.y).toDouble())
            if (run + len >= total / 2) return abs(q.y - p.y) < 1f
            run += len
        }
        return false
    }
}
