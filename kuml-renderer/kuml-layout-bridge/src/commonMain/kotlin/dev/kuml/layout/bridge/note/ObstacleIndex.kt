package dev.kuml.layout.bridge.note

import dev.kuml.layout.Point
import dev.kuml.layout.Rect

/** What an obstacle in the note placement model is. */
public enum class ObstacleKind {
    /** A diagram node (box, state, lifeline head). */
    NODE,

    /** The title strip of a composite (state, IBD frame, partition): title and entry text live here. */
    COMPOSITE_TITLE,

    /** The estimated rectangle of an edge label. */
    EDGE_LABEL,

    /** The estimated rectangle of a port label. */
    PORT_LABEL,

    /** A placed multiplicity label at an edge end (PAL wave 2B-b). */
    MULTIPLICITY,

    /** A placed role label at an edge end (PAL wave 2B-b). */
    ROLE,

    /** The stem of a lifeline (polyline). */
    LIFELINE,

    /** A combined fragment frame (polyline). */
    FRAGMENT,

    /** An already placed note. */
    NOTE,

    /**
     * A strip a note rectangle may never cover (Nacharbeit 55: the band around a requirement-group frame line). Routes
     * ignore it: an anchor line has to cross a frame line to reach a card inside.
     */
    KEEP_OUT,

    /** A drawn port square (rectangle); a route may touch it only at its anchor end. */
    PORT,

    /** A lane boundary (polyline); routes may cross it, never run along it. */
    LANE,

    /** The route of an already placed anchor line (polyline). */
    ANCHOR_ROUTE,

    /** A diagram edge (polyline). */
    EDGE,

    /** The square around an edge's arrow head (PAL wave 2C-b2): a label must not cover it. */
    ARROWHEAD,
}

/** True for the kinds that are placed text labels. */
internal val ObstacleKind.isLabel: Boolean
    get() =
        this == ObstacleKind.EDGE_LABEL ||
            this == ObstacleKind.PORT_LABEL ||
            this == ObstacleKind.MULTIPLICITY ||
            this == ObstacleKind.ROLE

/** Penalties of the placement cost model; all values are configuration, not code. */
public data class NoteCostModel(
    val nodeRect: Float = 50_000f,
    val labelRect: Float = 50_000f,
    val noteRect: Float = 50_000f,
    val titleRect: Float = 20_000f,
    val lineThroughRect: Float = 2_000f,
    val nodeRoute: Float = 20_000f,
    val labelRoute: Float = 10_000f,
    val noteRoute: Float = 8_000f,
    val titleRoute: Float = 8_000f,
    val lineRoute: Float = 2_000f,
    val anchorRouteCrossing: Float = 500f,
    val anchorRouteOverlap: Float = 3_000f,
    val bend: Float = 6f,
    /** Penalty for a route that crosses a lane line (not perpendicular crossings are forbidden separately). */
    val laneCrossing: Float = 400f,
    val portRect: Float = 50_000f,
    val portRoute: Float = 20_000f,
)

/**
 * Rectangles and polylines the placer must avoid. Label rectangles are inflated by the label halo
 * (2 px) plus 2 px, note rectangles by 8 px, so a note never touches a label halo and two notes keep a gap.
 */
public class ObstacleIndex {
    internal class RectObstacle(
        val kind: ObstacleKind,
        val rect: Rect,
        val ownerId: String?,
        /** The rectangle as drawn (without the clearance [rect] was inflated by). */
        val core: Rect = rect,
    )

    internal class LineObstacle(
        val kind: ObstacleKind,
        val points: List<Point>,
        val ownerId: String?,
    )

    internal val rects: MutableList<RectObstacle> = ArrayList()
    internal val lines: MutableList<LineObstacle> = ArrayList()

    /** Adds a rectangle obstacle. [ownerId] exempts it for routes that end at that owner. */
    public fun addRect(
        kind: ObstacleKind,
        r: Rect,
        ownerId: String? = null,
    ) {
        val inflated =
            when (kind) {
                ObstacleKind.EDGE_LABEL, ObstacleKind.PORT_LABEL, ObstacleKind.MULTIPLICITY, ObstacleKind.ROLE -> r.inflated(LABEL_INFLATE)
                ObstacleKind.NOTE -> r.inflated(NOTE_INFLATE)
                ObstacleKind.PORT -> r.inflated(PORT_INFLATE)
                else -> r
            }
        rects += RectObstacle(kind = kind, rect = inflated, ownerId = ownerId, core = r)
    }

    /** Adds a polyline obstacle (edge, lifeline stem, fragment frame, anchor route). */
    public fun addPolyline(
        kind: ObstacleKind,
        pts: List<Point>,
        ownerId: String? = null,
    ) {
        if (pts.size >= 2) lines += LineObstacle(kind = kind, points = pts, ownerId = ownerId)
    }

    /** True if [p] lies inside a label rectangle (including its halo). */
    internal fun insideLabel(p: Point): Boolean = rects.any { it.kind.isLabel && it.rect.contains(p) }

    /** Number of registered obstacles (rectangles and polylines). */
    public val size: Int get() = rects.size + lines.size

    /** True if [r] overlaps an already placed note (with its 8 px halo) or covers a part box: such a position is never acceptable (notes N2). */
    internal fun overlapsNote(r: Rect): Boolean =
        rects.any {
            (it.kind == ObstacleKind.NOTE && it.rect.intersects(r)) ||
                ((it.kind == ObstacleKind.NODE || it.kind == ObstacleKind.KEEP_OUT) && it.core.intersects(r))
        }

    /**
     * Hard clearance rule (Nacharbeit 25): true if [r] comes closer than [clearance] px to a part box or to a diagram
     * edge, or closer than [noteGap] px to an already placed note. Only the drawn edges count ([ObstacleKind.EDGE]); the
     * anchor lines of notes are planned afterwards and never block a candidate. Every test counts against [budget].
     */
    internal fun violatesClearance(
        r: Rect,
        clearance: Float,
        noteGap: Float,
        budget: Budget,
        hardLabels: Boolean = false,
        hardAnchorLines: Boolean = false,
    ): Boolean {
        for (o in rects) {
            budget.spend()
            val hit =
                when (o.kind) {
                    ObstacleKind.NODE -> o.core.inflated(clearance).intersects(r)
                    ObstacleKind.NOTE -> o.core.inflated(noteGap).intersects(r)
                    // Nacharbeit 29 (activity diagrams): labels and composite titles are hard obstacles like nodes.
                    ObstacleKind.PORT_LABEL, ObstacleKind.EDGE_LABEL, ObstacleKind.COMPOSITE_TITLE,
                    ObstacleKind.MULTIPLICITY, ObstacleKind.ROLE,
                    -> hardLabels && o.core.inflated(clearance).intersects(r)
                    else -> false
                }
            if (hit) return true
        }
        val zone = r.inflated(clearance)
        // Nacharbeit 38: the anchor lines of notes placed earlier are hard obstacles too (LINE_CLEARANCE px).
        val anchorZone = r.inflated(LINE_CLEARANCE)
        for (l in lines) {
            val z =
                when {
                    l.kind == ObstacleKind.EDGE -> zone
                    hardAnchorLines && l.kind == ObstacleKind.ANCHOR_ROUTE -> anchorZone
                    else -> continue
                }
            for (i in 0 until l.points.size - 1) {
                budget.spend()
                if (segmentIntersectsRect(a = l.points[i], b = l.points[i + 1], r = z)) return true
            }
        }
        return false
    }

    /**
     * N2 (placement hint, no edge clearance): true if [r] lies on something a hinted note must never cover: a part box
     * (with [partGap]), port, label, composite title, requirement-group band, placed note, or a drawn edge or anchor
     * line. Every test counts against [budget].
     */
    internal fun hitsHardObstacle(
        r: Rect,
        budget: Budget,
        partGap: Float,
    ): Boolean {
        for (o in rects) {
            budget.spend()
            val hit =
                when (o.kind) {
                    ObstacleKind.NODE -> o.core.inflated(partGap).intersects(r)
                    ObstacleKind.PORT, ObstacleKind.PORT_LABEL, ObstacleKind.EDGE_LABEL, ObstacleKind.MULTIPLICITY, ObstacleKind.ROLE,
                    ObstacleKind.NOTE,
                    -> o.rect.intersects(r)
                    ObstacleKind.COMPOSITE_TITLE, ObstacleKind.KEEP_OUT -> o.core.intersects(r)
                    else -> false
                }
            if (hit) return true
        }
        val zone = r.inflated(LINE_CLEARANCE)
        for (l in lines) {
            if (l.kind != ObstacleKind.EDGE && l.kind != ObstacleKind.ANCHOR_ROUTE) continue
            for (i in 0 until l.points.size - 1) {
                budget.spend()
                if (segmentIntersectsRect(a = l.points[i], b = l.points[i + 1], r = zone)) return true
            }
        }
        return false
    }

    /**
     * Owners of everything [r] covers (pinned notes, `KUML-NOTE-W007`): rectangles as drawn (nodes, notes, labels,
     * titles, keep-out bands, ports), lines (edges, anchor lines, arrow heads, frames) and the [groups] whose frame [r]
     * crosses (neither fully inside nor clear of it). Each owner once, in insertion order; every test counts against
     * [budget] and the search stops when it is spent.
     */
    internal fun coveredOwners(
        r: Rect,
        groups: List<Pair<String, Rect>>,
        budget: Budget,
    ): List<String> {
        val out = LinkedHashSet<String>()
        for (o in rects) {
            if (budget.exhausted) return out.toList()
            budget.spend()
            if (o.kind != ObstacleKind.LANE && o.core.intersects(r)) {
                out += o.ownerId ?: o.kind.name
                    .lowercase()
                    .replace('_', ' ')
            }
        }
        for (l in lines) {
            if (l.kind == ObstacleKind.LANE) continue
            for (i in 0 until l.points.size - 1) {
                if (budget.exhausted) return out.toList()
                budget.spend()
                if (segmentIntersectsRect(a = l.points[i], b = l.points[i + 1], r = r)) {
                    out += l.ownerId ?: l.kind.name
                        .lowercase()
                        .replace('_', ' ')
                    break
                }
            }
        }
        for ((id, frame) in groups) {
            if (budget.exhausted) break
            budget.spend()
            val inside = r.left >= frame.left && r.right <= frame.right && r.top >= frame.top && r.bottom <= frame.bottom
            if (!inside && r.intersects(frame)) out += id
        }
        return out.toList()
    }

    /**
     * PAL Welle Z1: ids of foreign elements an anchor line [pts] (note end first) runs over: rectangles it passes through
     * (not [ObstacleKind.LANE], not owned by [exemptOwners], not a rectangle that holds the line end [pts].last, i.e. a container
     * of the anchor) and lines it properly crosses (not within [CROSSING_END_EPS] of its own ends). Each owner once, insertion
     * order; counts against [budget]. Read-only.
     */
    internal fun crossedByLine(
        pts: List<Point>,
        exemptOwners: Set<String>,
        budget: Budget,
    ): List<String> {
        val out = LinkedHashSet<String>()
        if (pts.size < 2) return emptyList()
        val end = pts.last()
        for (o in rects) {
            if (budget.exhausted) return out.toList()
            if (o.kind == ObstacleKind.LANE || (o.ownerId != null && o.ownerId in exemptOwners)) continue
            val core = o.core
            if (core.contains(end)) continue
            val inner = core.inflated(-HIT_SHRINK_PX)
            if (inner.size.width <= 0f || inner.size.height <= 0f) continue
            for (i in 0 until pts.size - 1) {
                budget.spend()
                if (segmentIntersectsRect(a = pts[i], b = pts[i + 1], r = inner)) {
                    out += o.ownerId ?: o.kind.name
                        .lowercase()
                        .replace('_', ' ')
                    break
                }
            }
        }
        for (l in lines) {
            if (budget.exhausted) return out.toList()
            if (l.kind == ObstacleKind.LANE || (l.ownerId != null && l.ownerId in exemptOwners)) continue
            var hit = false
            for (i in 0 until pts.size - 1) {
                for (j in 0 until l.points.size - 1) {
                    budget.spend()
                    val c = l.points[j]
                    val d = l.points[j + 1]
                    if (!segmentsCross(a = pts[i], b = pts[i + 1], c = c, d = d)) continue
                    if (distanceToSegment(p = pts[i], a = c, b = d) < CROSSING_END_EPS ||
                        distanceToSegment(p = pts[i + 1], a = c, b = d) < CROSSING_END_EPS
                    ) {
                        continue
                    }
                    hit = true
                }
            }
            if (hit) {
                out += l.ownerId ?: l.kind.name
                    .lowercase()
                    .replace('_', ' ')
            }
        }
        return out.toList()
    }

    /** Number of notes placed so far. */
    internal fun noteCount(): Int = rects.count { it.kind == ObstacleKind.NOTE }

    /** Cost of a note rectangle [r]; [exempt] are anchor owners whose own box may be touched by the line but not covered by the note. */
    internal fun rectCost(
        r: Rect,
        costs: NoteCostModel,
        budget: Budget,
        partGap: Float = 0f,
    ): Float {
        var cost = 0f
        for (o in rects) {
            budget.spend()
            // PAL 2C-b2b: a note keeps [partGap] px away from every part box (a hard exclusion, never moves the part).
            val zone = if (o.kind == ObstacleKind.NODE && partGap > 0f) o.core.inflated(partGap) else o.rect
            if (!zone.intersects(r)) continue
            if (o.kind == ObstacleKind.NODE && partGap > 0f) {
                // Covering a part is excluded outright (more than a route that does not exist); only touching the gap is milder.
                cost += if (o.core.intersects(r)) PART_OVERLAP_PENALTY else PART_GAP_PENALTY
                continue
            }
            cost +=
                when (o.kind) {
                    ObstacleKind.NODE -> costs.nodeRect
                    ObstacleKind.EDGE_LABEL, ObstacleKind.PORT_LABEL, ObstacleKind.MULTIPLICITY, ObstacleKind.ROLE -> costs.labelRect
                    ObstacleKind.NOTE -> costs.noteRect
                    ObstacleKind.PORT -> costs.portRect
                    ObstacleKind.COMPOSITE_TITLE -> costs.titleRect
                    else -> costs.lineThroughRect
                }
        }
        val clear = r.inflated(LINE_CLEARANCE)
        for (l in lines) {
            budget.spend()
            var hit = false
            for (i in 0 until l.points.size - 1) {
                if (segmentIntersectsRect(a = l.points[i], b = l.points[i + 1], r = clear)) {
                    hit = true
                    break
                }
            }
            if (hit) {
                cost +=
                    when (l.kind) {
                        ObstacleKind.ANCHOR_ROUTE -> costs.anchorRouteCrossing
                        // A note on top of a lifeline stem hides it: as bad as covering a node.
                        ObstacleKind.LIFELINE -> costs.nodeRect
                        else -> costs.lineThroughRect
                    }
            }
        }
        return cost
    }

    /** Cost of the straight segment [a]-[b]; obstacles owned by [exemptOwners] are ignored. */
    internal fun segmentCost(
        a: Point,
        b: Point,
        exemptOwners: Set<String>,
        costs: NoteCostModel,
        budget: Budget,
        nearPenalty: Float = 0f,
    ): Float {
        var cost = 0f
        for (o in rects) {
            budget.spend()
            if (o.kind == ObstacleKind.KEEP_OUT) continue
            if (o.ownerId != null && o.ownerId in exemptOwners) continue
            // Nacharbeit 38: a soft band of 6..12 px around foreign boxes and ports.
            if (nearPenalty > 0f &&
                (o.kind == ObstacleKind.NODE || o.kind == ObstacleKind.PORT) &&
                segmentIntersectsRect(a = a, b = b, r = o.core.inflated(ANCHOR_NEAR_PX))
            ) {
                cost += nearPenalty
            }
            // Boxes count only with their interior: touching the border at the anchor end is fine.
            val hitRect =
                when (o.kind) {
                    ObstacleKind.NODE -> o.rect.inflated(-1.5f)
                    ObstacleKind.PORT -> o.core.inflated(-0.5f)
                    else -> o.rect
                }
            if (!segmentIntersectsRect(a = a, b = b, r = hitRect)) continue
            cost +=
                when (o.kind) {
                    ObstacleKind.NODE -> costs.nodeRoute
                    ObstacleKind.EDGE_LABEL, ObstacleKind.PORT_LABEL, ObstacleKind.MULTIPLICITY, ObstacleKind.ROLE -> costs.labelRoute
                    ObstacleKind.NOTE -> costs.noteRoute
                    ObstacleKind.PORT -> costs.portRoute
                    ObstacleKind.COMPOSITE_TITLE -> costs.titleRoute
                    else -> costs.lineRoute
                }
        }
        for (l in lines) {
            budget.spend()
            if (l.ownerId != null && l.ownerId in exemptOwners) continue
            var hits = 0
            var overlap = 0f
            for (i in 0 until l.points.size - 1) {
                val c = l.points[i]
                val d = l.points[i + 1]
                if (segmentsCross(a = a, b = b, c = c, d = d)) hits++
                overlap += collinearOverlap(a = a, b = b, c = c, d = d)
            }
            if (l.kind == ObstacleKind.LANE) {
                cost += hits * costs.laneCrossing
            } else if (l.kind == ObstacleKind.ANCHOR_ROUTE) {
                cost += hits * costs.anchorRouteCrossing
                if (overlap > OVERLAP_TOLERANCE) cost += costs.anchorRouteOverlap
            } else {
                cost += hits * costs.lineRoute
            }
        }
        return cost
    }

    /** True if a segment of [pts] crosses the inside of a part box or another note (PAL wave 2C-b2b); [exemptOwners] are the anchor's own targets. */
    internal fun routeCrossesBoxes(
        pts: List<Point>,
        exemptOwners: Set<String>,
        budget: Budget,
    ): Boolean {
        for (o in rects) {
            if (o.kind != ObstacleKind.NODE && o.kind != ObstacleKind.NOTE) continue
            if (o.ownerId != null && o.ownerId in exemptOwners) continue
            val inner = o.core.inflated(-1.5f)
            if (inner.size.width <= 0f || inner.size.height <= 0f) continue
            for (i in 0 until pts.size - 1) {
                budget.spend()
                if (segmentIntersectsRect(a = pts[i], b = pts[i + 1], r = inner)) return true
            }
        }
        return false
    }

    /**
     * Nacharbeit 26: true if no segment of [pts] crosses a node, a foreign note, an edge label, a foreign edge or the
     * anchor line of another note. [exemptOwners] are the anchor's own targets (state box, own edge and its label).
     * A ranking criterion only: a route that is not clean stays legal.
     */
    internal fun routeIsClean(
        pts: List<Point>,
        exemptOwners: Set<String>,
        budget: Budget,
    ): Boolean {
        for (o in rects) {
            if (o.kind != ObstacleKind.NODE && o.kind != ObstacleKind.NOTE && !o.kind.isLabel) continue
            if (o.ownerId != null && o.ownerId in exemptOwners) continue
            val inner = o.core.inflated(-1.5f)
            if (inner.size.width <= 0f || inner.size.height <= 0f) continue
            for (i in 0 until pts.size - 1) {
                budget.spend()
                if (segmentIntersectsRect(a = pts[i], b = pts[i + 1], r = inner)) return false
            }
        }
        for (l in lines) {
            if (l.kind != ObstacleKind.EDGE && l.kind != ObstacleKind.ANCHOR_ROUTE) continue
            if (l.ownerId != null && l.ownerId in exemptOwners) continue
            for (i in 0 until pts.size - 1) {
                for (j in 0 until l.points.size - 1) {
                    budget.spend()
                    if (segmentsCross(a = pts[i], b = pts[i + 1], c = l.points[j], d = l.points[j + 1])) return false
                }
            }
        }
        return true
    }

    /**
     * PAL Welle Q: the number of proper crossings between [pts] and foreign edges (kind [ObstacleKind.EDGE]). Edges owned by
     * [exemptOwners] (the anchor's own target) are skipped; crossings within [CROSSING_END_EPS] of a segment end of [pts] are not
     * counted. Anchor routes of other notes are not edges and do not count.
     */
    internal fun foreignEdgeCrossings(
        pts: List<Point>,
        exemptOwners: Set<String>,
        budget: Budget,
    ): Int {
        var n = 0
        for (l in lines) {
            if (l.kind != ObstacleKind.EDGE) continue
            if (l.ownerId != null && l.ownerId in exemptOwners) continue
            for (i in 0 until pts.size - 1) {
                for (j in 0 until l.points.size - 1) {
                    budget.spend()
                    if (!segmentsCross(a = pts[i], b = pts[i + 1], c = l.points[j], d = l.points[j + 1])) continue
                    val c = l.points[j]
                    val d = l.points[j + 1]
                    if (distanceToSegment(p = pts[i], a = c, b = d) < CROSSING_END_EPS ||
                        distanceToSegment(p = pts[i + 1], a = c, b = d) < CROSSING_END_EPS
                    ) {
                        continue
                    }
                    n++
                }
            }
        }
        return n
    }

    /**
     * PAL Welle X6: number of drawn edges ([ObstacleKind.EDGE], not the anchor lines of notes) that run through the interior of
     * [r] (shrunk by [HIT_SHRINK_PX]). Edges owned by [exemptOwners] (the anchor's own connection) are skipped. Counts against [budget].
     */
    internal fun foreignEdgesHitting(
        r: Rect,
        exemptOwners: Set<String>,
        budget: Budget,
    ): Int {
        val inner = r.inflated(-HIT_SHRINK_PX)
        if (inner.size.width <= 0f || inner.size.height <= 0f) return 0
        var n = 0
        for (l in lines) {
            if (l.kind != ObstacleKind.EDGE) continue
            if (l.ownerId != null && l.ownerId in exemptOwners) continue
            for (i in 0 until l.points.size - 1) {
                budget.spend()
                if (segmentIntersectsRect(a = l.points[i], b = l.points[i + 1], r = inner)) {
                    n++
                    break
                }
            }
        }
        return n
    }

    /** True if a segment of [pts] runs through a node, a foreign note or an edge label ([exemptOwners] are the anchor's own targets). */
    internal fun routeHitsRects(
        pts: List<Point>,
        exemptOwners: Set<String>,
        budget: Budget,
    ): Boolean {
        for (o in rects) {
            if (o.kind != ObstacleKind.NODE && o.kind != ObstacleKind.NOTE && !o.kind.isLabel) continue
            if (o.ownerId != null && o.ownerId in exemptOwners) continue
            val inner = o.core.inflated(-1.5f)
            if (inner.size.width <= 0f || inner.size.height <= 0f) continue
            for (i in 0 until pts.size - 1) {
                budget.spend()
                if (segmentIntersectsRect(a = pts[i], b = pts[i + 1], r = inner)) return true
            }
        }
        return false
    }

    /** Rectangles that block routes (nodes, composite titles, labels, notes), nearest first to the segment a-b. */
    internal fun blockingRects(
        a: Point,
        b: Point,
        exemptOwners: Set<String>,
        limit: Int,
    ): List<Rect> {
        val mid = Point(x = (a.x + b.x) / 2f, y = (a.y + b.y) / 2f)
        return rects
            .filter {
                (it.ownerId == null || it.ownerId !in exemptOwners) &&
                    (
                        it.kind == ObstacleKind.NODE ||
                            it.kind == ObstacleKind.COMPOSITE_TITLE ||
                            it.kind.isLabel ||
                            it.kind == ObstacleKind.NOTE ||
                            it.kind == ObstacleKind.PORT
                    ) &&
                    segmentIntersectsRect(a = a, b = b, r = it.rect)
            }.sortedBy { distance(a = mid, b = Point(x = it.rect.cx, y = it.rect.cy)) }
            .take(limit)
            .map { it.rect }
    }

    /**
     * True if the polyline [pts] runs along (closer than 3 px over more than 6 px) a border of a node, port or note,
     * or a registered line (lifeline, frame, lane, anchor route, edge), or one of [extraRects] / [extraLines]. The
     * last 4 px before the anchor end are exempt, so the line may meet its target. Perpendicular crossings are fine.
     */
    internal fun routeRunsAlong(
        pts: List<Point>,
        extraRects: List<Rect>,
        extraLines: List<List<Point>>,
        budget: Budget,
    ): Boolean {
        for (i in 0 until pts.size - 1) {
            val a = pts[i]
            val b = pts[i + 1]
            val last = i == pts.size - 2
            for (o in rects) {
                if (o.kind != ObstacleKind.NODE && o.kind != ObstacleKind.PORT && o.kind != ObstacleKind.NOTE) continue
                budget.spend()
                for ((c, d) in rectEdges(o.core)) if (runsAlong(a = a, b = b, c = c, d = d, tailFree = last)) return true
            }
            for (r in extraRects) {
                budget.spend()
                for ((c, d) in rectEdges(r)) if (runsAlong(a = a, b = b, c = c, d = d, tailFree = last)) return true
            }
            for (l in lines) {
                budget.spend()
                // PAL 2C-b2b: the anchors of different notes keep ANCHOR_SPACING px apart.
                val tol = if (l.kind == ObstacleKind.ANCHOR_ROUTE) ANCHOR_SPACING else RUN_ALONG_TOLERANCE
                for (j in 0 until l.points.size - 1) {
                    if (runsAlong(a = a, b = b, c = l.points[j], d = l.points[j + 1], tolerance = tol, tailFree = last)) return true
                }
            }
            for (l in extraLines) {
                budget.spend()
                for (j in 0 until l.size - 1) {
                    if (runsAlong(a = a, b = b, c = l[j], d = l[j + 1], tolerance = ANCHOR_SPACING, tailFree = last)) return true
                }
            }
            for (o in rects) {
                if (o.kind != ObstacleKind.PORT) continue
                // A port square may be touched at the anchor end only: no segment may enter its interior.
                if (segmentIntersectsRect(a = a, b = b, r = o.core.inflated(-0.5f))) return true
            }
        }
        return false
    }

    /** True if [p] lies within [tolerance] px of a diagram edge (connection, message). */
    internal fun nearEdge(
        p: Point,
        tolerance: Float,
    ): Boolean =
        lines.any { l ->
            l.kind == ObstacleKind.EDGE &&
                (0 until l.points.size - 1).any { distanceToSegment(p = p, a = l.points[it], b = l.points[it + 1]) <= tolerance }
        }

    /** Deterministic work counter that bounds the placement effort (no O(n^2) blow-up on hostile input). */
    internal class Budget(
        private var remaining: Long,
    ) {
        fun spend() {
            if (remaining > 0) remaining--
        }

        val exhausted: Boolean get() = remaining <= 0

        fun refill(n: Long) {
            remaining = n
        }
    }

    private companion object {
        const val LABEL_INFLATE: Float = 4f
        const val HIT_SHRINK_PX: Float = 1f
        const val CROSSING_END_EPS: Float = 0.5f
        const val NOTE_INFLATE: Float = 8f
        const val PORT_INFLATE: Float = 4f
        const val LINE_CLEARANCE: Float = 6f
        const val ANCHOR_NEAR_PX: Float = 12f
        const val OVERLAP_TOLERANCE: Float = 8f
        const val ANCHOR_SPACING: Float = 3f
        const val PART_OVERLAP_PENALTY: Float = 400_000f
        const val PART_GAP_PENALTY: Float = 100_000f
    }
}

/** Tolerance (px) of the owner test in [laneBorderCrossings]; mirrors the swimlane check of the measuring detector. */
internal const val LANE_OWNER_MARGIN: Float = 1.5f

/**
 * PAL Welle Y5: number of swimlanes whose border the polyline [pts] (an anchor line, note end first) crosses although they do
 * not hold [anchorRep]: a lane that contains the anchor point (grown by [margin]) is skipped, every other lane counts at most
 * once, however often the line touches its border. Touching counts, collinear contact does not (like the K2 detector).
 */
internal fun laneBorderCrossings(
    pts: List<Point>,
    anchorRep: Point,
    lanes: List<LaneRect>,
    margin: Float = LANE_OWNER_MARGIN,
): Int {
    var n = 0
    for (lane in lanes) {
        val r = lane.rect
        if (anchorRep.x > r.left - margin &&
            anchorRep.x < r.right + margin &&
            anchorRep.y > r.top - margin &&
            anchorRep.y < r.bottom + margin
        ) {
            continue
        }
        if (rectEdges(r).any { (c, d) -> (0 until pts.size - 1).any { segmentsTouch(a = pts[it], b = pts[it + 1], c = c, d = d) } }) n++
    }
    return n
}

/** Closed segment intersection; parallel segments (also collinear ones) do not intersect. */
private fun segmentsTouch(
    a: Point,
    b: Point,
    c: Point,
    d: Point,
): Boolean {
    val rx = b.x - a.x
    val ry = b.y - a.y
    val sx = d.x - c.x
    val sy = d.y - c.y
    val den = rx * sy - ry * sx
    if (kotlin.math.abs(den) < 1e-6f) return false
    val t = ((c.x - a.x) * sy - (c.y - a.y) * sx) / den
    val u = ((c.x - a.x) * ry - (c.y - a.y) * rx) / den
    return t >= 0f && t <= 1f && u >= 0f && u <= 1f
}

/**
 * PAL Welle Z1: how a pinned note [rect] relates to the frames (groups, lanes) around its anchor. [foreign] is the first frame
 * that holds the whole note but not [anchorCentre]; otherwise [outsideHome] is the smallest frame that holds [anchorCentre]
 * when the note neither touches nor lies in it ([LANE_OWNER_MARGIN] tolerance; a crossing stays `KUML-NOTE-W007`).
 * [anchorIsFrame] switches the home test off (the anchor is a pool, lane or boundary itself). Read-only, counts against [budget].
 */
internal class FrameRelation(
    val foreign: String?,
    val outsideHome: String?,
)

internal fun frameRelation(
    rect: Rect,
    frames: List<Pair<String, Rect>>,
    anchorCentre: Point,
    anchorIsFrame: Boolean,
    budget: ObstacleIndex.Budget,
): FrameRelation {
    val m = LANE_OWNER_MARGIN

    fun holds(
        f: Rect,
        p: Point,
    ) = p.x > f.left - m && p.x < f.right + m && p.y > f.top - m && p.y < f.bottom + m
    var foreign: String? = null
    var home: Pair<String, Rect>? = null
    for ((id, f) in frames) {
        if (budget.exhausted) break
        budget.spend()
        val anchorIn = holds(f = f, p = anchorCentre)
        val noteIn = rect.left >= f.left - m && rect.right <= f.right + m && rect.top >= f.top - m && rect.bottom <= f.bottom + m
        if (noteIn && !anchorIn && foreign == null) foreign = id
        if (anchorIn) {
            val area = f.size.width * f.size.height
            val best = home
            if (best == null || area < best.second.size.width * best.second.size.height) home = id to f
        }
    }
    if (foreign != null || anchorIsFrame) return FrameRelation(foreign = foreign, outsideHome = null)
    val h = home ?: return FrameRelation(foreign = null, outsideHome = null)
    val apart =
        rect.right < h.second.left - m || rect.left > h.second.right + m || rect.bottom < h.second.top - m || rect.top > h.second.bottom + m
    return FrameRelation(foreign = null, outsideHome = if (apart) h.first else null)
}
