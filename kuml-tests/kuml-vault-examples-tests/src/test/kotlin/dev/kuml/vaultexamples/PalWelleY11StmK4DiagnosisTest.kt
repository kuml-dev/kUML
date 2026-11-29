@file:Suppress("RequireNamedArguments")

package dev.kuml.vaultexamples

import io.kotest.core.spec.style.FunSpec
import java.io.File
import java.util.Locale
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min

/**
 * PAL Welle Y11 diagnosis (no production change): can a leader of an STM fixture that crosses a foreign edge (K4) be cured by
 * another note position without making anything else worse? Measures on the rendered SVG only. For every leader with K4 > 0
 * of the fixtures 50, 51, 53, 54, 57, 58 these candidate rectangles are tried, all straight lines from the note to the anchor:
 *
 * - mirror: the note centre mirrored at the line of every crossed foreign edge segment,
 * - project: the note moved along the leader towards the anchor, leaving 24 / 48 / 72 px to the anchor,
 * - offset: the note moved sideways (perpendicular to the leader) by 1 and 2 grid gaps (16 px), both directions.
 *
 * A candidate is valid when its rectangle (with 8 px clearance) overlaps no node, other note, edge label, edge or other leader, its leader hits no foreign node or
 * note (K1), crosses no label (K3), is not longer than today and has strictly fewer foreign edge crossings. A valid candidate
 * that leaves the drawing is "enlarging": only its area growth in percent is measured. Hints are not readable from the SVG.
 * The table goes to `build/sample-output/note-leaders-y11-stm-k4.txt`.
 */
class PalWelleY11StmK4DiagnosisTest :
    FunSpec({
        timeout = 900_000L

        val gridGap = 16.0
        val fixtures =
            listOf(
                "sysml2-stm-x1/50-tuerverriegelung-stm",
                "sysml2-stm-j2/51-rueckluftklappe-stm",
                "sysml2-stm-x1/53-stoermeldeklassen-stm",
                "sysml2-stm-x1/54-erhitzer-stm",
                "sysml2-stm-x1/57-betriebsart-vitec-stm",
                "sysml2-stm-x1/58-schleusentuer-stm",
            )

        fun resource(path: String): String =
            PalWelleY11StmK4DiagnosisTest::class.java
                .getResourceAsStream(path)!!
                .bufferedReader(Charsets.UTF_8)
                .readText()

        fun f(v: Double) = String.format(Locale.ROOT, "%.1f", v)

        class Candidate(
            val kind: String,
            val rect: SvgRect,
        )

        /** The leader line of a note rectangle: from the rectangle border towards [a] up to [a]. */
        fun leaderTo(
            rect: SvgRect,
            a: Pair<Double, Double>,
        ): List<Pair<Double, Double>> {
            val dx = a.first - rect.cx
            val dy = a.second - rect.cy
            val tx = if (abs(dx) < 1e-9) Double.MAX_VALUE else (rect.w / 2) / abs(dx)
            val ty = if (abs(dy) < 1e-9) Double.MAX_VALUE else (rect.h / 2) / abs(dy)
            val t = min(1.0, min(tx, ty))
            return listOf((rect.cx + dx * t) to (rect.cy + dy * t), a)
        }

        fun len(pts: List<Pair<Double, Double>>) = pts.zipWithNext().sumOf { (p, q) -> hypot(p.first - q.first, p.second - q.second) }

        fun properCrossings(
            pts: List<Pair<Double, Double>>,
            edges: Map<String, List<Pair<Double, Double>>>,
            target: String,
        ): Int {
            var n = 0
            for ((id, e) in edges) {
                if (NoteLeaderMetrics.sameEdge(id, target)) continue
                for (i in 0 until e.size - 1) {
                    for (k in 0 until pts.size - 1) {
                        val x = NoteLeaderMetrics.segIntersect(pts[k], pts[k + 1], e[i], e[i + 1]) ?: continue
                        val ends = listOf(pts[k], pts[k + 1], e[i], e[i + 1])
                        if (ends.any { hypot(it.first - x.first, it.second - x.second) < 0.5 }) continue
                        n++
                    }
                }
            }
            return n
        }

        fun candidates(
            note: SvgRect,
            anchor: Pair<Double, Double>,
            crossedSegments: List<Pair<Pair<Double, Double>, Pair<Double, Double>>>,
        ): List<Candidate> {
            val out = ArrayList<Candidate>()
            for ((c, d) in crossedSegments) {
                val ex = d.first - c.first
                val ey = d.second - c.second
                val l2 = ex * ex + ey * ey
                if (l2 < 1e-9) continue
                val t = ((note.cx - c.first) * ex + (note.cy - c.second) * ey) / l2
                val fx = c.first + t * ex
                val fy = c.second + t * ey
                val nx = 2 * fx - note.cx
                val ny = 2 * fy - note.cy
                out += Candidate("mirror", SvgRect(nx - note.w / 2, ny - note.h / 2, note.w, note.h))
            }
            val vx = note.cx - anchor.first
            val vy = note.cy - anchor.second
            val vl = hypot(vx, vy)
            if (vl > 1e-9) {
                val ux = vx / vl
                val uy = vy / vl
                val half =
                    min(
                        if (abs(ux) <
                            1e-9
                        ) {
                            Double.MAX_VALUE
                        } else {
                            note.w / 2 / abs(ux)
                        },
                        if (abs(uy) < 1e-9) Double.MAX_VALUE else note.h / 2 / abs(uy),
                    )
                for (gap in listOf(24.0, 48.0, 72.0)) {
                    val cx = anchor.first + ux * (gap + half)
                    val cy = anchor.second + uy * (gap + half)
                    out += Candidate("project$gap", SvgRect(cx - note.w / 2, cy - note.h / 2, note.w, note.h))
                }
                for (k in listOf(-2, -1, 1, 2)) {
                    out += Candidate("offset${k}g", note.translated(-uy * gridGap * k, ux * gridGap * k))
                }
            }
            return out
        }

        test("STM K4 residuals: candidate positions measured on the SVG (no production change)") {
            val out = StringBuilder()
            var k4Sum = 0
            var anyStrictBetter = false
            for (name in fixtures) {
                val svg = VaultExampleRenderer.render(script = resource("/$name.kuml.kts")).svg!!
                val rep = NoteLeaderMetrics.report(svg)
                k4Sum += rep.total.k4
                val notes = NoteLeaderMetrics.noteRects(svg)
                val nodes = NoteLeaderMetrics.nodeRects(svg)
                val labels = NoteLeaderMetrics.labelRects(svg)
                val edges = SvgGeometry.edgePolylines(svg)
                val vb =
                    Regex("""viewBox="([-0-9.]+) ([-0-9.]+) ([0-9.]+) ([0-9.]+)"""")
                        .find(svg)!!
                        .groupValues
                        .drop(1)
                        .map { it.toDouble() }
                val view = SvgRect(vb[0], vb[1], vb[2], vb[3])
                out.appendLine("$name  K4=${rep.total.k4}  area=${f(view.w * view.h)}")
                for (l in NoteLeaderMetrics.leaders(svg)) {
                    val cur = rep.perLeader.getValue(l.id)
                    if (cur.k4 == 0) continue
                    val note = notes.getValue(l.noteId)
                    val anchor = l.pts.last()
                    val crossed =
                        edges
                            .filterKeys { !NoteLeaderMetrics.sameEdge(it, l.targetId) }
                            .values
                            .flatMap { e ->
                                (0 until e.size - 1)
                                    .filter { i ->
                                        (0 until l.pts.size - 1).any { k ->
                                            NoteLeaderMetrics.segIntersect(l.pts[k], l.pts[k + 1], e[i], e[i + 1]) != null
                                        }
                                    }.map { e[it] to e[it + 1] }
                            }
                    var bestRegular: Pair<Candidate, Int>? = null
                    var bestEnlarging: Triple<Candidate, Int, Double>? = null
                    var tried = 0
                    for (c in candidates(note, anchor, crossed)) {
                        tried++
                        if (nodes.any { (id, r) -> id != l.targetId && c.rect.overlaps(r) }) continue
                        if (notes.any { (id, r) -> id != l.noteId && c.rect.overlaps(r) }) continue
                        if (labels.any { (_, r) -> c.rect.overlaps(r) }) continue
                        // The rectangle (grown by 8 px clearance) lies on no edge and on no other leader.
                        val grown = SvgRect(c.rect.x - 8.0, c.rect.y - 8.0, c.rect.w + 16.0, c.rect.h + 16.0)
                        if (edges.values.any { e -> NoteLeaderMetrics.crossesRect(e, grown, 0.0) }) continue
                        if (NoteLeaderMetrics.leaders(svg).any { o ->
                                o.id != l.id && NoteLeaderMetrics.crossesRect(o.pts, grown, 0.0)
                            }
                        ) {
                            continue
                        }
                        val pts = leaderTo(c.rect, anchor)
                        if (len(pts) > l.length + 0.5) continue
                        var k1 = 0
                        for ((id, r) in nodes) {
                            if (id == l.targetId) continue
                            if (anchor.first > r.x - 1.5 &&
                                anchor.first < r.right + 1.5 &&
                                anchor.second > r.y - 1.5 &&
                                anchor.second < r.bottom + 1.5
                            ) {
                                continue
                            }
                            if (NoteLeaderMetrics.crossesRect(pts, r)) k1++
                        }
                        for ((id, r) in notes) if (id != l.noteId && NoteLeaderMetrics.crossesRect(pts, r)) k1++
                        if (k1 > cur.k1) continue
                        if (labels.any { (_, r) -> NoteLeaderMetrics.crossesRect(pts, r, 0.0) }) continue
                        val k4 = properCrossings(pts, edges, l.targetId)
                        if (k4 >= cur.k4) continue
                        val inside = c.rect.x >= view.x && c.rect.y >= view.y && c.rect.right <= view.right && c.rect.bottom <= view.bottom
                        if (inside) {
                            if (bestRegular == null || k4 < bestRegular.second) bestRegular = c to k4
                        } else {
                            val gx = max(view.right, c.rect.right) - min(view.x, c.rect.x)
                            val gy = max(view.bottom, c.rect.bottom) - min(view.y, c.rect.y)
                            val growth = (gx * gy / (view.w * view.h) - 1.0) * 100.0
                            if (bestEnlarging == null || k4 < bestEnlarging.second) bestEnlarging = Triple(c, k4, growth)
                        }
                    }
                    if (bestRegular != null) anyStrictBetter = true
                    out.appendLine(
                        "    ${l.id} K4=${cur.k4} L=${f(l.length)} tried=$tried" +
                            "  inside=${bestRegular?.let { "${it.first.kind} K4=${it.second}" } ?: "none"}" +
                            "  enlarging=${bestEnlarging?.let { "${it.first.kind} K4=${it.second} area+${f(it.third)}%" } ?: "none"}",
                    )
                }
            }
            out.appendLine("K4 sum=$k4Sum  strict-better candidate inside the drawing: $anyStrictBetter")
            println(out)
            File("build/sample-output").also { it.mkdirs() }
            File("build/sample-output/note-leaders-y11-stm-k4.txt").writeText(out.toString())
            check(k4Sum == 20) { "K4 sum $k4Sum differs from the Y5 measurement of 20; update the diagnosis" }
        }
    })
