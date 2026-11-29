@file:Suppress("RequireNamedArguments")

package dev.kuml.vaultexamples

import dev.kuml.core.model.note.NotePlacement
import dev.kuml.layout.LayoutGraph
import dev.kuml.layout.NodeId
import dev.kuml.layout.NoteRoom
import dev.kuml.layout.Size
import dev.kuml.layout.bridge.note.NotePlacementMissCollector
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import java.io.File
import java.nio.file.Files
import java.util.Locale
import kotlin.math.abs

/**
 * PAL Welle Y16 prototype (test only, no production code): can the BELOW hint note a12-13 of Doc 13 (requirement diagram)
 * be freed from the foreign edge that runs through it by reserving layout room?
 *
 * Prediction written down before the first measurement (Zhuo/Jobs): expected NO-GO. The foreign `satisfy` edge runs vertically
 * through the note strip, a reservation moves the note but not the edge; at most two variants plus the control are tried and
 * the result is not massaged. Area limit (Rams): 1.01 times run A, hard.
 *
 * Runs: A = the layout of today ([VaultExampleRenderer.render]). V0 = control, second layout without any room, must be byte
 * for byte A. V1 = `LayoutNode.noteRoom` on the anchor node (side of the note in A, the room of `IbdNoteRoom`: 24 px anchor
 * gap + note heights + 12 px between notes + 16 px clearance, at most 200 px). V2 = the note strip of the anchor's group grows
 * by 24 px (twice the group gap). Eligible: a note with placement ABOVE or BELOW, exactly one anchor node, that in A has a
 * foreign edge through it (N1 > 0) or misses its hint (W004).
 *
 * Doc 13 lives outside the repository (PAL workspace) and is read through a temporary copy, locally only; the table goes to
 * `build/sample-output/note-room-y16-req.txt`.
 */
class PalWelleY16ReqNoteRoomTest :
    FunSpec({
        timeout = 900_000L

        val gap = 12.0
        val anchorGap = 24.0
        val clearance = 16.0
        val cap = 200.0
        val maxPerSide = 2
        val maxNodes = 16
        val stripGrowth = 24f

        val fenced = Regex("```kuml\\s*\\n(.*?)\\n```", RegexOption.DOT_MATCHES_ALL)
        val palFile =
            File(
                "/Users/irakli/Documents/kUML/Workspaces/personalschleuse-pal-bereich-mixing-asp-81/models/" +
                    "13-anforderungen-stoerung-schnittstellen-req.md",
            )

        fun resource(path: String): String =
            PalWelleY16ReqNoteRoomTest::class.java
                .getResourceAsStream(path)!!
                .bufferedReader(Charsets.UTF_8)
                .readText()

        val fixtures =
            listOf(
                "sysml2-c1/req",
                "sysml2-c4/req-wrap",
                "sysml2-e2a/req-grid-subject",
                "sysml2-e2a/req-nested-wrap",
                "sysml2-e2a/req-grid-aspect",
                "sysml2-e2a/req-grid-right",
                "sysml2-e2a/req-grid",
            )

        fun doc13(): String? {
            if (System.getenv("CI") != null || !palFile.isFile) return null
            val dir = Files.createTempDirectory("y16-doc13")
            val copy = dir.resolve("13.md").toFile()
            palFile.copyTo(copy, overwrite = true)
            val script = fenced.find(copy.readText())?.groupValues?.get(1)
            copy.delete()
            dir.toFile().delete()
            return script
        }

        fun scripts(): List<Pair<String, String>> {
            val vault =
                VaultExampleLoader
                    .loadFromClasspath()
                    .filter { it.kumlScript.contains("reqDiagram") }
                    .map { it.baseName to it.kumlScript }
            val pal = doc13()?.let { listOf("pal/13-anforderungen-stoerung-schnittstellen-req" to it) }.orEmpty()
            return fixtures.map { it to resource("/$it.kuml.kts") } + vault + pal
        }

        fun f(v: Double) = String.format(Locale.ROOT, "%.1f", v)

        /** Everything measured on one rendered requirement diagram. */
        class ReqMetrics(
            val n1: Int,
            val n2: Int,
            val n3: Int,
            val w004: Int,
            val e1: Int,
            val k1: Int,
            val k2: Int,
            val k4: Int,
            val area: Double,
            val width: Double,
            val height: Double,
            val leader: Double,
            val notes: Int,
            val framed: Set<String>,
            val skew: Double,
            val warnings: Set<String>,
        )

        fun viewBox(svg: String): List<Double> =
            Regex("""viewBox="([-0-9.]+) ([-0-9.]+) ([0-9.]+) ([0-9.]+)"""")
                .find(svg)!!
                .groupValues
                .drop(1)
                .map { it.toDouble() }

        /** Largest y distance between two notes that lie in the same group frame (the stripe baseline). */
        fun skewOf(svg: String): Double {
            val frames = NoteObstacleMetrics.groupRects(svg)
            val notes = NoteLeaderMetrics.noteRects(svg).entries.toList()
            var worst = 0.0
            for (i in notes.indices) {
                for (j in i + 1 until notes.size) {
                    val shared = frames.any { it.contains(notes[i].value, 0.0) && it.contains(notes[j].value, 0.0) }
                    if (shared) worst = maxOf(worst, abs(notes[i].value.y - notes[j].value.y))
                }
            }
            return worst
        }

        fun measure(
            name: String,
            svg: String,
            misses: Int,
            warnings: Set<String>,
        ): ReqMetrics {
            val vb = viewBox(svg)
            val obstacles = NoteObstacleMetrics.report(svg).total
            val leaders = NoteLeaderMetrics.report(svg).total
            val frames = NoteObstacleMetrics.groupRects(svg)
            val rects = NoteLeaderMetrics.noteRects(svg)
            return ReqMetrics(
                n1 = obstacles.n1,
                n2 = obstacles.n2,
                n3 = obstacles.n3,
                w004 = misses,
                e1 = EdgeLabelClearance.measure(name, svg).e1,
                k1 = leaders.k1,
                k2 = leaders.k2,
                k4 = leaders.k4,
                area = vb[2] * vb[3],
                width = vb[2],
                height = vb[3],
                leader = leaders.length,
                notes = rects.size,
                framed = rects.filter { (_, r) -> frames.any { it.contains(r, 0.0) } }.keys,
                skew = skewOf(svg),
                warnings = warnings,
            )
        }

        /** The gate: `null` = B is better and may be taken, otherwise the reason it is rejected. */
        fun verdict(
            a: ReqMetrics,
            b: ReqMetrics,
        ): String? =
            when {
                b.n1 >= a.n1 -> "no fewer note obstacles (${a.n1} -> ${b.n1})"
                b.n2 > a.n2 -> "N2 rises ${a.n2} -> ${b.n2}"
                b.n3 > a.n3 -> "N3 rises ${a.n3} -> ${b.n3}"
                b.w004 > a.w004 -> "W004 misses rise ${a.w004} -> ${b.w004}"
                b.e1 > a.e1 -> "E1 rises ${a.e1} -> ${b.e1}"
                b.k1 > a.k1 -> "K1 rises ${a.k1} -> ${b.k1}"
                b.k2 > a.k2 -> "K2 rises ${a.k2} -> ${b.k2}"
                b.k4 > a.k4 -> "K4 rises ${a.k4} -> ${b.k4}"
                !a.warnings.containsAll(b.warnings) -> "new label finding ${(b.warnings - a.warnings).first()}"
                b.area > 1.01 * a.area -> "area +${f((b.area / a.area - 1) * 100)} %"
                b.height > a.height + 200 -> "height +${f(b.height - a.height)} px"
                b.leader > a.leader + 24 -> "leader +${f(b.leader - a.leader)} px"
                b.notes != a.notes -> "note count ${a.notes} -> ${b.notes}"
                !b.framed.containsAll(a.framed) -> "note left its group frame (${(a.framed - b.framed).first()})"
                b.skew > a.skew + 4 -> "stripe baseline skew ${f(a.skew)} -> ${f(b.skew)} px"
                else -> null
            }

        class Run(
            val svg: String,
            val metrics: ReqMetrics,
        )

        fun run(
            name: String,
            render: () -> String?,
        ): Run? {
            val collected =
                VaultExampleRenderer.collectingFindings {
                    NotePlacementMissCollector.collecting { render() }
                }
            val svg: String = collected.first.first ?: return null
            val warn = HashSet<String>()
            collected.second.forEach { fd -> warn += fd.code + ":" + fd.message.replace(Regex("[0-9.]+"), "#") }
            collected.first.second.forEach { ms ->
                warn += (ms.code ?: "W004") + ":" + ms.noteId + ":" + ms.wanted.name + ":" + ms.placed.name
            }
            return Run(svg, measure(name, svg, collected.first.second.size, warn))
        }

        class Reserved(
            val nodeId: String,
            val top: Boolean,
            val heights: List<Double>,
        )

        fun heightOf(heights: List<Double>): Double = minOf(cap, anchorGap + heights.sum() + gap * (heights.size - 1) + clearance)

        fun rooms(reserved: List<Reserved>): Map<NodeId, NoteRoom> {
            val out = LinkedHashMap<NodeId, NoteRoom>()
            for (r in reserved) {
                val old = out[NodeId(r.nodeId)] ?: NoteRoom()
                val h = heightOf(r.heights).toFloat()
                out[NodeId(r.nodeId)] = if (r.top) old.copy(top = h) else old.copy(bottom = h)
            }
            return out
        }

        /** Foreign edges through a note: (note id, edge id, "vertical"/"horizontal"/"diagonal"). */
        fun blockingEdges(svg: String): List<Triple<String, String, String>> {
            val notes = NoteLeaderMetrics.noteRects(svg)
            val edges = SvgGeometry.edgePolylines(svg)
            val leaders = NoteLeaderMetrics.leaders(svg)
            val out = ArrayList<Triple<String, String, String>>()
            for ((nid, rect) in notes) {
                val targets = leaders.filter { it.noteId == nid }.map { it.targetId }
                for ((eid, pts) in edges) {
                    if (targets.any { NoteLeaderMetrics.sameEdge(eid, it) }) continue
                    if (!NoteLeaderMetrics.crossesRect(pts, rect, 1.0)) continue
                    var dx = 0.0
                    var dy = 0.0
                    for ((p, q) in pts.zipWithNext()) {
                        val mx = (p.first + q.first) / 2
                        val my = (p.second + q.second) / 2
                        if (mx > rect.x && mx < rect.right && my > rect.y && my < rect.bottom) {
                            dx += abs(q.first - p.first)
                            dy += abs(q.second - p.second)
                        }
                    }
                    out +=
                        Triple(
                            nid,
                            eid,
                            if (dy > 2 * dx) {
                                "vertical"
                            } else if (dx > 2 * dy) {
                                "horizontal"
                            } else {
                                "diagonal"
                            },
                        )
                }
            }
            return out
        }

        /** The eligible notes of run A (see the class comment), per (anchor, side), in document order. */
        fun eligible(
            script: String,
            a: Run,
            missed: Set<String>,
        ): List<Reserved> {
            val model = VaultExampleRenderer.reqOf(script)?.first ?: return emptyList()
            val svg = a.svg
            val nodes = NoteLeaderMetrics.nodeRects(svg)
            val perNote = NoteObstacleMetrics.report(svg).perNote
            val leadersByNote = NoteLeaderMetrics.leaders(svg).groupBy { it.noteId }
            val groups = LinkedHashMap<Pair<String, Boolean>, MutableList<Double>>()
            for ((noteId, rect) in NoteLeaderMetrics.noteRects(svg)) {
                val placement =
                    model.comments
                        .firstOrNull { it.id == noteId }
                        ?.note
                        ?.placement
                if (placement != NotePlacement.ABOVE && placement != NotePlacement.BELOW) continue
                if ((perNote[noteId]?.n1 ?: 0) == 0 && noteId !in missed) continue
                val anchor = (leadersByNote[noteId] ?: continue).map { it.targetId }.distinct().singleOrNull() ?: continue
                val box = nodes[anchor] ?: continue
                val top =
                    when {
                        rect.cy < box.y -> true
                        rect.cy > box.bottom -> false
                        else -> continue
                    }
                val list = groups.getOrPut(anchor to top) { ArrayList() }
                if (list.size < maxPerSide) list += rect.h
            }
            val all = groups.map { (k, v) -> Reserved(k.first, k.second, v) }
            val keep =
                all
                    .map { it.nodeId }
                    .distinct()
                    .take(maxNodes)
                    .toSet()
            return all.filter { it.nodeId in keep }
        }

        fun stripTweak(anchors: Set<String>): (LayoutGraph) -> LayoutGraph =
            { g ->
                val growing =
                    g.nodes
                        .filter { it.id.value in anchors }
                        .mapNotNull { it.groupId }
                        .toSet()
                g.copy(
                    groups =
                        g.groups.map { grp ->
                            if (grp.id in growing) {
                                val old = grp.noteStrip ?: Size(width = 0f, height = 0f)
                                grp.copy(noteStrip = Size(width = old.width, height = old.height + 2 * stripGrowth))
                            } else {
                                grp
                            }
                        },
                )
            }

        fun m(
            n1: Int = 1,
            area: Double = 1000.0,
            h: Double = 100.0,
            leader: Double = 100.0,
            notes: Int = 2,
            framed: Set<String> = setOf("a", "b"),
            skew: Double = 0.0,
            e1: Int = 0,
            warn: Set<String> = setOf("W1"),
        ) = ReqMetrics(n1, 0, 0, 0, e1, 0, 0, 0, area, 100.0, h, leader, notes, framed, skew, warn)

        test("verdict: every rejection reason and the acceptance, with hand-made metrics") {
            verdict(m(), m(n1 = 0, area = 1005.0)) shouldBe null
            verdict(m(), m(area = 1000.0)) shouldBe "no fewer note obstacles (1 -> 1)"
            verdict(m(), m(n1 = 0, area = 1011.0))!!.startsWith("area") shouldBe true
            verdict(m(), m(n1 = 0, h = 301.0))!!.startsWith("height") shouldBe true
            verdict(m(), m(n1 = 0, leader = 125.0))!!.startsWith("leader") shouldBe true
            verdict(m(), m(n1 = 0, notes = 1))!!.startsWith("note count") shouldBe true
            verdict(m(), m(n1 = 0, framed = setOf("a")))!!.startsWith("note left") shouldBe true
            verdict(m(), m(n1 = 0, skew = 4.5))!!.startsWith("stripe baseline") shouldBe true
            verdict(m(), m(n1 = 0, e1 = 1))!!.startsWith("E1 rises") shouldBe true
            verdict(m(), m(n1 = 0, warn = setOf("W1", "W2")))!!.startsWith("new label finding") shouldBe true
            verdict(m(), m(n1 = 0, skew = 4.0)) shouldBe null
        }

        test("the room height follows the IbdNoteRoom rule") {
            heightOf(listOf(40.0)) shouldBe 24.0 + 40.0 + 16.0
            heightOf(listOf(150.0, 150.0)) shouldBe 200.0
        }

        test("V0 (second layout without room) is byte for byte run A on a requirement fixture without hints") {
            val script = resource("/sysml2-c1/req.kuml.kts")
            val a = VaultExampleRenderer.render(script = script).svg!!
            VaultExampleRenderer.renderReqVariant(script = script) shouldBe a
        }

        test("Req note room: measured on the fixtures, the vault examples and Doc 13 (prototype, no production change)") {
            val out = StringBuilder()
            var accepted = 0
            var candidates = 0
            for ((name, script) in scripts()) {
                val a = run(name) { VaultExampleRenderer.render(script = script).svg } ?: continue
                val misses =
                    NotePlacementMissCollector
                        .collecting {
                            VaultExampleRenderer.render(
                                script = script,
                            )
                        }.second
                        .map { it.noteId }
                        .toSet()
                val v0 = VaultExampleRenderer.renderReqVariant(script = script)
                check(v0 == a.svg) { "$name: control V0 differs from run A" }
                val m0 = a.metrics
                out.appendLine(
                    "$name  A: N1=${m0.n1} N2=${m0.n2} N3=${m0.n3} W004=${m0.w004} E1=${m0.e1} K4=${m0.k4} area=${f(m0.area)} " +
                        "H=${f(m0.height)} L=${f(m0.leader)} notes=${m0.notes} skew=${f(m0.skew)}  V0: byte-identical",
                )
                blockingEdges(a.svg).forEach { (n, e, o) -> out.appendLine("    blocking in A: note $n edge $e ($o)") }
                val reserved = eligible(script, a, misses)
                if (reserved.isEmpty()) {
                    out.appendLine("    no eligible note")
                    continue
                }
                val roomList = reserved.joinToString(",") { "${it.nodeId}${if (it.top) "^" else "v"}${it.heights.size}" }
                val variants =
                    listOf(
                        "V1" to { VaultExampleRenderer.renderReqVariant(script = script, rooms = rooms(reserved)) },
                        "V2" to {
                            VaultExampleRenderer.renderReqVariant(
                                script = script,
                                graphTweak = stripTweak(reserved.map { it.nodeId }.toSet()),
                            )
                        },
                    )
                for ((label, render) in variants) {
                    candidates++
                    val b = run(name, render)
                    if (b == null) {
                        out.appendLine("    $label: run failed")
                        continue
                    }
                    val v = verdict(a.metrics, b.metrics)
                    val mb = b.metrics
                    out.appendLine(
                        "    $label: rooms=[$roomList] N1=${mb.n1} N2=${mb.n2} W004=${mb.w004} E1=${mb.e1} K4=${mb.k4} " +
                            "area=${f(mb.area)} (${f((mb.area / m0.area - 1) * 100)} %) H=${f(mb.height)} L=${f(mb.leader)} " +
                            "notes=${mb.notes} skew=${f(mb.skew)}  ${if (v == null) "ACCEPTED" else "rejected: $v"}",
                    )
                    blockingEdges(b.svg).forEach { (n, e, o) -> out.appendLine("      blocking in $label: note $n edge $e ($o)") }
                    if (v == null) accepted++
                }
            }
            out.appendLine("accepted runs=$accepted of $candidates candidate runs")
            out.appendLine(if (accepted > 0) "GO" else "NO-GO")
            println(out)
            File("build/sample-output").also { it.mkdirs() }
            File("build/sample-output/note-room-y16-req.txt").writeText(out.toString())
        }

        // Disabled on purpose (Y16 measurement, NO-GO, Doc 13, master be99554d). Run A: N1=1 (note a12-13), W004=2, area 2379669.8, leader 3064.8.
        // V0 byte-identical to A. V1 (noteRoom on the anchor): layout, area and N1 identical to A (0.0 %), because a requirement diagram with
        // `wrapColumns` is packed by ReqGroupGrid, which never reads LayoutNode.noteRoom (only the ELK graph builder does). V2 (group strip
        // +24 px): area +6.5 % (limit 1 %), leader +419.4 px (limit 24 px), N1 still 1. Blocking foreign edge in A, V1 and V2:
        // satisfy:Partikelsensor::Sensorschnittstellen, running diagonally through a12-13. A reservation moves the note, not the edge;
        // a fix needs a different route for that edge or an explicit note position (`note at`), see CHANGELOG, PAL Welle Y16.
        xtest("Doc 13: no foreign edge runs through the hinted note a12-13 via a reserved note room (not reachable, see Y16 table)") {
            error("not implemented: no accepted run in the Y16 measurement")
        }
    })
