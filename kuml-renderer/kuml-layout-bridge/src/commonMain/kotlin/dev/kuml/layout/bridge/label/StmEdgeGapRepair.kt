package dev.kuml.layout.bridge.label

import dev.kuml.layout.Point
import dev.kuml.layout.Rect
import dev.kuml.layout.bridge.note.ObstacleIndex
import dev.kuml.layout.bridge.note.inflated
import dev.kuml.layout.bridge.note.intersects
import io.github.oshai.kotlinlogging.KotlinLogging
import kotlin.math.abs
import kotlin.math.sqrt

/**
 * PAL Welle Y2: local per-label repair of STM transition labels that sit closer than 6 px to their own line (E1).
 *
 * Runs after the whole-diagram X1 gate of [Sysml2DiagramLabelPlan.planStmLabels]. For each such label only that label
 * is moved to the first position (4 px raster along the line, offsets 6/8/10/14) that breaks no hard rule of
 * [StmLabelRepair.isViolation] and keeps 6 to 16 px from its own line. All other labels stay where they are (no rip-up, no
 * wrap change, no font change). The result is kept only when it leaves fewer labels outside the band and nothing gets
 * worse; otherwise the incoming plan is returned (same instance). Deterministic: fixed order, fixed candidate lists.
 *
 * PAL Welle Y15: a label that finds no free position alone gets one pair move: the single label that blocks its in-band
 * positions moves to another free in-band position and the target takes the freed one (no chains, no node or edge blockers).
 */
internal object StmEdgeGapRepair {
    private val logger = KotlinLogging.logger {}

    internal const val Y2_STEP_PX: Float = 4f
    internal const val Y2_MAX_FRACTION: Float = 0.45f
    internal const val Y2_MAX_STEPS: Int = 48
    internal const val Y2_MAX_CANDIDATES: Int = 800
    private const val PER_LABEL_BUDGET: Long = 400_000L

    // PAL Welle Y9: the search beyond the Y2 window (own constants; the Y2 values above stay untouched).
    internal const val Y9_MAX_STEPS: Int = 64
    internal const val Y9_MAX_FRACTION: Float = 0.5f
    internal const val Y9_MAX_CANDIDATES: Int = 1_000
    internal const val Y9_EDGE_MARGIN_PX: Float = 8f
    private const val Y9_ELBOW_MAX_PX: Float = 120f

    /** Offsets of the Y9 search: the Y2 offsets plus 12 px; 16 px stays out (band edge, 16.01 would read as too far). */
    internal val Y9_OFFSETS: List<Float> = listOf(6f, 8f, 10f, 12f, 14f)
    private const val MAX_PASSES: Int = 3
    private const val OVERALL_FACTOR: Long = 4L
    private const val DIAGNOSE_BUDGET: Long = 400_000L
    private const val MAX_LOG_BLOCKERS: Int = 3
    private const val MAX_LOG_ID: Int = 120

    /** Labels of [labels] closer than the band minimum to their own line (E1), nearest first, ties by id. */
    internal fun e1Labels(
        labels: Map<String, PlacedLabel>,
        polys: Map<String, List<Point>>,
    ): List<Pair<String, Float>> =
        labels
            .mapNotNull { (id, p) ->
                val pts = polys[id] ?: return@mapNotNull null
                if (pts.size < 2) return@mapNotNull null
                val d = LabelPlacer.rectDistanceToPolyline(r = p.rect, pts = pts)
                if (d < Sysml2DiagramLabelPlan.EDGE_GAP_MIN_PX - Sysml2DiagramLabelPlan.EDGE_GAP_EPS_PX) id to d else null
            }.sortedWith(compareBy<Pair<String, Float>>({ it.second }, { it.first }))

    fun repair(
        plan: Sysml2LabelPlanResult,
        requests: List<LabelRequest>,
        base: ObstacleIndex,
        polys: Map<String, List<Point>>,
        costs: LabelCostModel = Sysml2DiagramLabelPlan.STM_COSTS_Y2,
        pairWorkBudget: Long = PAIR_BUDGET,
    ): Sysml2LabelPlanResult {
        val targets = e1Labels(labels = plan.labels, polys = polys)
        if (targets.isEmpty()) return plan
        val offsets = costs.repairOffsets ?: return plan
        val reqs = requests.associateBy { it.id }
        val rects = LinkedHashMap<String, Rect>()
        for ((id, p) in plan.labels.entries.sortedBy { it.key }) rects[id] = p.rect
        // Own budgets (DoS guard): one per label, so a crowded label cannot starve the next, and one overall cap.
        val perLabel = costs.perRequestWorkBudget ?: PER_LABEL_BUDGET
        var overall = costs.totalWorkBudget * OVERALL_FACTOR
        val moved = LinkedHashMap<String, PlacedLabel>()
        var pending = targets
        var failed: List<Pair<String, Float>> = emptyList()
        // A label that found no spot may get one after a later label has moved away from it: repeat until nothing moves.
        var pass = 0
        while (pass++ < MAX_PASSES) {
            val failedNow = ArrayList<Pair<String, Float>>()
            for ((id, d0) in pending) {
                val base0 = reqs[id]
                val placed = plan.labels[id]
                val pts = polys[id]
                if (base0 == null || placed == null || pts == null) {
                    failedNow += id to d0
                    continue
                }
                val req = base0.copy(size = placed.rect.size)
                val cands =
                    StmLabelRepair.repairCandidates(
                        req = req,
                        offsets = offsets,
                        stepPx = Y2_STEP_PX,
                        maxFraction = Y2_MAX_FRACTION,
                        maxSteps = Y2_MAX_STEPS,
                        maxCandidates = Y2_MAX_CANDIDATES,
                    )
                val others = rects.filterKeys { it != id }
                val budget = StmLabelRepair.Budget(left = minOf(perLabel, overall))
                var found: StmLabelRepair.Cand? = null
                for (c in cands) {
                    if (budget.left <= 0L) break
                    // The cheap band test first: only positions inside the 6 to 16 px band cost a full obstacle check.
                    val d = LabelPlacer.rectDistanceToPolyline(r = c.rect, pts = pts)
                    if (d < Sysml2DiagramLabelPlan.EDGE_GAP_MIN_PX || d > Sysml2DiagramLabelPlan.EDGE_GAP_MAX_PX) continue
                    if (StmLabelRepair.isViolation(
                            req = req,
                            rect = c.rect,
                            others = others,
                            index = base,
                            costs = costs,
                            budget = budget,
                        )
                    ) {
                        continue
                    }
                    found = c
                    break
                }
                overall -= perLabel - budget.left
                if (found == null) {
                    failedNow += id to d0
                    continue
                }
                rects[id] = found.rect
                moved[id] = placed.copy(rect = found.rect, onLine = false, clean = true, segment = found.segment)
            }
            failed = failedNow
            if (failedNow.isEmpty() || failedNow.size == pending.size || overall <= 0L) break
            pending = failedNow
        }
        if (failed.isNotEmpty()) {
            val stillFailed = ArrayList<Pair<String, Float>>()
            var pairTotal = pairWorkBudget * OVERALL_FACTOR
            for ((id, d0) in failed) {
                val pairBudget = StmLabelRepair.Budget(left = minOf(pairWorkBudget, pairTotal))
                val pair =
                    tryPair(
                        id = id,
                        reqs = reqs,
                        plan = plan,
                        rects = rects,
                        base = base,
                        polys = polys,
                        costs = costs,
                        budget = pairBudget,
                    )
                pairTotal -= minOf(pairWorkBudget, pairTotal) - pairBudget.left
                if (pair == null) {
                    stillFailed += id to d0
                    continue
                }
                logger.debug {
                    "PAL-Y15 pair move: label=${Sysml2DiagramLabelPlan.logSafe(id).take(MAX_LOG_ID)} " +
                        "partner=${Sysml2DiagramLabelPlan.logSafe(pair.bId).take(MAX_LOG_ID)}"
                }
                rects[id] = pair.tRect
                rects[pair.bId] = pair.bRect
                moved[id] = plan.labels.getValue(id).copy(rect = pair.tRect, onLine = false, clean = true, segment = pair.tSeg)
                moved[pair.bId] = plan.labels.getValue(pair.bId).copy(rect = pair.bRect, onLine = false, clean = true, segment = pair.bSeg)
            }
            failed = stillFailed
        }
        for ((id, d0) in failed) {
            diagnose(
                id = id,
                d0 = d0,
                reqs = reqs,
                plan = plan,
                rects = rects,
                base = base,
                polys = polys,
                costs = costs,
            )
        }
        if (moved.isEmpty()) return plan
        val labels = LinkedHashMap(plan.labels)
        labels.putAll(moved)
        val repaired =
            plan.copy(
                labels = labels,
                unresolved = plan.unresolved - moved.keys,
                unresolvedReason = plan.unresolvedReason - moved.keys,
                unresolvedBlockers = plan.unresolvedBlockers - moved.keys,
            )
        val ok =
            Sysml2DiagramLabelPlan.edgeGapViolations(labels = repaired.labels, polys = polys) <
                Sysml2DiagramLabelPlan.edgeGapViolations(labels = plan.labels, polys = polys) &&
                plan.unresolved.toSet().containsAll(repaired.unresolved) &&
                plan.labels.none { (id, p) -> p.clean && repaired.labels[id]?.clean == false } &&
                repaired.labels.count { !it.value.clean } <= plan.labels.count { !it.value.clean } &&
                noNewOverlap(repaired = repaired.labels, moved = moved.keys) &&
                inBand(repaired = repaired.labels, moved = moved.keys, polys = polys)
        return if (ok) repaired else plan
    }

    /**
     * Y9 lever L1: positions along the whole line (up to [Y9_MAX_FRACTION] of its length either side of the middle, raster as in Y2),
     * but never closer to a line end than half the label extent along the line plus [Y9_EDGE_MARGIN_PX] (arrowhead and node border).
     */
    internal fun y9AlongCandidates(
        req: LabelRequest,
        offsets: List<Float> = Y9_OFFSETS,
    ): List<StmLabelRepair.Cand> {
        val pts = req.polyline
        if (pts.size < 2) return emptyList()
        val cum = FloatArray(pts.size)
        for (i in 1 until pts.size) cum[i] = cum[i - 1] + LabelPlacer.len(a = pts[i - 1], b = pts[i])
        val total = cum.last()
        if (total < 0.01f) return emptyList()
        return StmLabelRepair
            .repairCandidates(
                req = req,
                offsets = offsets,
                stepPx = Y2_STEP_PX,
                maxFraction = Y9_MAX_FRACTION,
                maxSteps = Y9_MAX_STEPS,
                maxCandidates = Y9_MAX_CANDIDATES,
            ).filter { c ->
                val seg = c.segment.coerceIn(0, pts.size - 2)
                val sl = cum[seg + 1] - cum[seg]
                val ux = if (sl > 0.01f) (pts[seg + 1].x - pts[seg].x) / sl else 1f
                val uy = if (sl > 0.01f) (pts[seg + 1].y - pts[seg].y) / sl else 0f
                val margin = abs(ux) * req.size.width / 2f + abs(uy) * req.size.height / 2f + Y9_EDGE_MARGIN_PX
                val s =
                    arcPosition(
                        pts = pts,
                        cum = cum,
                        cx = c.rect.origin.x + c.rect.size.width / 2f,
                        cy =
                            c.rect.origin.y + c.rect.size.height / 2f,
                    )
                s >= margin && s <= total - margin
            }
    }

    /**
     * Y9 lever L2: at each inner vertex the label sits on the outer bisector of the corner, [offsets] px from the line. Only for
     * corners whose two segments are both at least twice the margin long; straight (collinear) vertices are skipped.
     */
    internal fun y9ElbowCandidates(
        req: LabelRequest,
        offsets: List<Float> = Y9_OFFSETS,
    ): List<StmLabelRepair.Cand> {
        val pts = req.polyline
        if (pts.size < 3) return emptyList()
        val minSeg = 2f * (Y9_EDGE_MARGIN_PX + minOf(req.size.width, req.size.height) / 2f)
        val out = ArrayList<StmLabelRepair.Cand>()
        for (i in 1 until pts.size - 1) {
            val v = pts[i]
            val lenA = LabelPlacer.len(a = v, b = pts[i - 1])
            val lenB = LabelPlacer.len(a = v, b = pts[i + 1])
            if (lenA < minSeg || lenB < minSeg) continue
            val sx = (pts[i - 1].x - v.x) / lenA + (pts[i + 1].x - v.x) / lenB
            val sy = (pts[i - 1].y - v.y) / lenA + (pts[i + 1].y - v.y) / lenB
            val sl = sqrt(sx * sx + sy * sy)
            if (sl < 1e-3f) continue
            val ox = -sx / sl
            val oy = -sy / sl
            for (off in offsets) {
                // Walk the label centre out along the bisector until its rectangle is [off] px from the line (1 px raster).
                var t = 0f
                while (t <= Y9_ELBOW_MAX_PX) {
                    val r = LabelPlacer.centered(cx = v.x + ox * t, cy = v.y + oy * t, size = req.size)
                    if (LabelPlacer.rectDistanceToPolyline(r = r, pts = pts) >= off) {
                        out += StmLabelRepair.Cand(rect = r, segment = i - 1)
                        break
                    }
                    t += 1f
                }
            }
        }
        return out
    }

    /** All Y9 candidates in their fixed order: first L1 (along the line), then L2 (corners), at most [Y9_MAX_CANDIDATES]. */
    internal fun y9Candidates(
        req: LabelRequest,
        offsets: List<Float> = Y9_OFFSETS,
    ): List<StmLabelRepair.Cand> =
        (y9AlongCandidates(req = req, offsets = offsets) + y9ElbowCandidates(req = req, offsets = offsets)).take(Y9_MAX_CANDIDATES)

    /** Arc length position of the point on [pts] nearest to (cx, cy). */
    private fun arcPosition(
        pts: List<Point>,
        cum: FloatArray,
        cx: Float,
        cy: Float,
    ): Float {
        var bestD = Float.MAX_VALUE
        var bestS = 0f
        for (i in 0 until pts.size - 1) {
            val a = pts[i]
            val b = pts[i + 1]
            val dx = b.x - a.x
            val dy = b.y - a.y
            val l2 = dx * dx + dy * dy
            val t = if (l2 < 1e-6f) 0f else (((cx - a.x) * dx + (cy - a.y) * dy) / l2).coerceIn(0f, 1f)
            val px = a.x + t * dx
            val py = a.y + t * dy
            val d2 = (cx - px) * (cx - px) + (cy - py) * (cy - py)
            if (d2 < bestD) {
                bestD = d2
                bestS = cum[i] + t * sqrt(l2)
            }
        }
        return bestS
    }

    internal class PairMove(
        val tRect: Rect,
        val tSeg: Int,
        val bId: String,
        val bRect: Rect,
        val bSeg: Int,
    )

    internal const val PAIR_BUDGET: Long = 6_000_000L
    private const val PAIR_MAX_T: Int = 1_000
    private const val PAIR_MAX_B: Int = 400

    /**
     * Y15: moves the single label B that blocks the in-band positions of the E1 label [id], then puts [id] there. First hit in list order
     * (T candidates, then B candidates), deterministic. Null when no pair exists. [rects] is not changed.
     */
    private fun tryPair(
        id: String,
        reqs: Map<String, LabelRequest>,
        plan: Sysml2LabelPlanResult,
        rects: Map<String, Rect>,
        base: ObstacleIndex,
        polys: Map<String, List<Point>>,
        costs: LabelCostModel,
        budget: StmLabelRepair.Budget,
    ): PairMove? {
        val reqT = reqs[id]?.copy(size = plan.labels[id]?.rect?.size ?: return null) ?: return null
        val ptsT = polys[id] ?: return null
        val offsets = costs.repairOffsets ?: return null
        val tCands =
            (
                StmLabelRepair.repairCandidates(
                    req = reqT,
                    offsets = offsets,
                    stepPx = Y2_STEP_PX,
                    maxFraction = Y2_MAX_FRACTION,
                    maxSteps = Y2_MAX_STEPS,
                    maxCandidates = Y2_MAX_CANDIDATES,
                ) + y9Candidates(req = reqT)
            ).take(Y2_MAX_CANDIDATES + Y9_MAX_CANDIDATES)
        val othersT = rects.filterKeys { it != id }
        var tested = 0
        for (c in tCands) {
            if (budget.left <= 0L || tested >= PAIR_MAX_T) break
            val d = LabelPlacer.rectDistanceToPolyline(r = c.rect, pts = ptsT)
            if (d < Sysml2DiagramLabelPlan.EDGE_GAP_MIN_PX || d > Sysml2DiagramLabelPlan.EDGE_GAP_MAX_PX) continue
            val blockers = othersT.filter { (_, r) -> r.inflated(2f).intersects(c.rect) }.keys
            if (blockers.size != 1) continue
            val bId = blockers.first()
            val bPlaced = plan.labels[bId] ?: continue
            if (!bPlaced.clean) continue
            val reqB = reqs[bId]?.copy(size = bPlaced.rect.size) ?: continue
            val ptsB = polys[bId] ?: continue
            tested++
            val othersWithoutB = othersT.filterKeys { it != bId }
            if (StmLabelRepair.isViolation(
                    req = reqT,
                    rect = c.rect,
                    others = othersWithoutB,
                    index = base,
                    costs = costs,
                    budget = budget,
                )
            ) {
                continue
            }
            val othersB = othersWithoutB + (id to c.rect)
            val bCands =
                (
                    StmLabelRepair.repairCandidates(
                        req = reqB,
                        offsets = offsets,
                        stepPx = Y2_STEP_PX,
                        maxFraction = Y2_MAX_FRACTION,
                        maxSteps = Y2_MAX_STEPS,
                        maxCandidates = Y2_MAX_CANDIDATES,
                    ) + y9Candidates(req = reqB)
                )
            var triedB = 0
            for (cb in bCands) {
                if (budget.left <= 0L || triedB >= PAIR_MAX_B) break
                val db = LabelPlacer.rectDistanceToPolyline(r = cb.rect, pts = ptsB)
                if (db < Sysml2DiagramLabelPlan.EDGE_GAP_MIN_PX || db > Sysml2DiagramLabelPlan.EDGE_GAP_MAX_PX) continue
                triedB++
                if (StmLabelRepair.isViolation(
                        req = reqB,
                        rect = cb.rect,
                        others = othersB,
                        index = base,
                        costs = costs,
                        budget = budget,
                    )
                ) {
                    continue
                }
                return PairMove(tRect = c.rect, tSeg = c.segment, bId = bId, bRect = cb.rect, bSeg = cb.segment)
            }
        }
        return null
    }

    /** Y15: every moved label (target and partner) ends 6 to 16 px from its own line, so a partner never turns into an E1 or E2 label. */
    private fun inBand(
        repaired: Map<String, PlacedLabel>,
        moved: Set<String>,
        polys: Map<String, List<Point>>,
    ): Boolean =
        moved.all { id ->
            val rect = repaired[id]?.rect ?: return@all false
            val pts = polys[id] ?: return@all false
            val d = LabelPlacer.rectDistanceToPolyline(r = rect, pts = pts)
            d >= Sysml2DiagramLabelPlan.EDGE_GAP_MIN_PX - Sysml2DiagramLabelPlan.EDGE_GAP_EPS_PX &&
                d <= Sysml2DiagramLabelPlan.EDGE_GAP_MAX_PX + Sysml2DiagramLabelPlan.EDGE_GAP_EPS_PX
        }

    private fun noNewOverlap(
        repaired: Map<String, PlacedLabel>,
        moved: Set<String>,
    ): Boolean {
        for (m in moved) {
            val a = repaired[m]?.rect ?: continue
            for ((id, p) in repaired) if (id != m && a.intersects(p.rect)) return false
        }
        return true
    }

    private fun diagnose(
        id: String,
        d0: Float,
        reqs: Map<String, LabelRequest>,
        plan: Sysml2LabelPlanResult,
        rects: Map<String, Rect>,
        base: ObstacleIndex,
        polys: Map<String, List<Point>>,
        costs: LabelCostModel,
    ) {
        if (!logger.isDebugEnabled()) return
        val req = reqs[id]?.copy(size = plan.labels[id]?.rect?.size ?: return) ?: return
        val pts = polys[id] ?: return
        val budget = StmLabelRepair.Budget(left = DIAGNOSE_BUDGET)
        val counts = LinkedHashMap<String, Int>()
        val others = rects.filterKeys { it != id }
        val cands =
            StmLabelRepair.repairCandidates(
                req = req,
                offsets = costs.repairOffsets ?: return,
                stepPx = Y2_STEP_PX,
                maxFraction = Y2_MAX_FRACTION,
                maxSteps = Y2_MAX_STEPS,
                maxCandidates = Y2_MAX_CANDIDATES,
            )
        for (c in cands) {
            if (budget.left <= 0L) break
            val d = LabelPlacer.rectDistanceToPolyline(r = c.rect, pts = pts)
            val key =
                if (d < Sysml2DiagramLabelPlan.EDGE_GAP_MIN_PX) {
                    "own-near"
                } else if (d > Sysml2DiagramLabelPlan.EDGE_GAP_MAX_PX) {
                    "own-far"
                } else {
                    val b =
                        StmLabelRepair.violationBlocker(
                            req = req,
                            rect = c.rect,
                            others = others,
                            index = base,
                            costs = costs,
                            budget = budget,
                        )
                    if (b == null) "free" else "${b.kind} ${b.id.orEmpty()}".trim()
                }
            counts[key] = (counts[key] ?: 0) + 1
        }
        val top =
            counts.entries
                .sortedWith(compareBy<Map.Entry<String, Int>>({ -it.value }, { it.key }))
                .take(MAX_LOG_BLOCKERS)
                .joinToString(", ") { "${Sysml2DiagramLabelPlan.logSafe(it.key).take(MAX_LOG_ID)} x${it.value}" }
        logger.debug { "PAL-Y2 edge-gap: label=${Sysml2DiagramLabelPlan.logSafe(id).take(MAX_LOG_ID)} d=$d0 blockers=[$top]" }
    }
}
