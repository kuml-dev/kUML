@file:Suppress("RequireNamedArguments")

package dev.kuml.vaultexamples

import dev.kuml.layout.NodeId
import dev.kuml.layout.NoteRoom
import dev.kuml.layout.bridge.note.NotePlacementMissCollector
import dev.kuml.sysml2.StateDefinition
import dev.kuml.sysml2.Sysml2Model
import dev.kuml.sysml2.TransitionUsage
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import java.io.File
import java.util.Locale

/**
 * PAL Welle Y13 prototype (test only, no production code): would a note room (the space the Y4 gate reserves above or below
 * an IBD part) lower K4 (leader crosses a foreign edge) and E1 (label closer than 6 px to its own line) of a state machine?
 *
 * Run A is the layout of today. From its SVG every note with exactly one anchor that is a plain, visible state (not initial,
 * final, choice, junction or history) gets a side: the note lies above the anchor box = top, below it = bottom, otherwise it
 * is not eligible. Run B reserves the room of those notes (24 px anchor gap + note heights + 12 px between notes + 16 px
 * clearance, at most 200 px, at most 2 notes per side, at most 16 nodes, the rule of `IbdNoteRoom`) in the ELK layout and
 * renders again. Variants: V1 = top-level states only, V2 = all plain states (nested ones too), V3 = notes on transitions get
 * the room at the source state (measured only, never shipped).
 *
 * Gate verdict (a pure function, [verdict]): B is accepted when K4 and E1 do not rise and their sum falls strictly, the area
 * grows by at most 10 %, width and height by at most 200 px each, the number of notes and the honoured hints do not fall and
 * every warning of B already exists in A. The table goes to `build/sample-output/note-room-y13-stm.txt`.
 */
class PalWelleY13StmNoteRoomTest :
    FunSpec({
        timeout = 900_000L

        val gap = 12.0
        val anchorGap = 24.0
        val clearance = 16.0
        val cap = 200.0
        val maxPerSide = 2
        val maxNodes = 16

        val fixtures =
            listOf(
                "sysml2-stm-x1/50-tuerverriegelung-stm",
                "sysml2-stm-j2/51-rueckluftklappe-stm",
                "sysml2-stm-x1/52-druckampel-stm",
                "sysml2-stm-x1/53-stoermeldeklassen-stm",
                "sysml2-stm-x1/54-erhitzer-stm",
                "sysml2-stm-k/55-einfrieren-stm",
                "sysml2-stm-x1/56-partikelmonitoring-stm",
                "sysml2-stm-x1/57-betriebsart-vitec-stm",
                "sysml2-stm-x1/58-schleusentuer-stm",
                "sysml2-stm-a1/choice-junction",
                "sysml2-stm-a1/composite-history",
                "sysml2-stm-a1/orthogonal-fork-join",
                "sysml2-stm-d2a/density",
                "sysml2-stm-d2b/main",
            )

        fun resource(path: String): String =
            PalWelleY13StmNoteRoomTest::class.java
                .getResourceAsStream(path)!!
                .bufferedReader(Charsets.UTF_8)
                .readText()

        fun scripts(): List<Pair<String, String>> {
            val vault =
                VaultExampleLoader
                    .loadFromClasspath()
                    .filter { it.kumlScript.contains("stmDiagram") }
                    .map { it.baseName to it.kumlScript }
            return fixtures.map { it to resource("/$it.kuml.kts") } + vault
        }

        fun f(v: Double) = String.format(Locale.ROOT, "%.1f", v)

        /** Everything measured on one rendered state machine. */
        class Metrics(
            val k4: Int,
            val e1: Int,
            val area: Double,
            val width: Double,
            val height: Double,
            val notes: Int,
            val honoured: Int,
            val warnings: Set<String>,
        )

        fun viewBox(svg: String): List<Double> =
            Regex("""viewBox="([-0-9.]+) ([-0-9.]+) ([0-9.]+) ([0-9.]+)"""")
                .find(svg)!!
                .groupValues
                .drop(1)
                .map { it.toDouble() }

        fun measure(
            name: String,
            script: String,
            svg: String,
            warnings: Set<String>,
        ): Metrics {
            val vb = viewBox(svg)
            return Metrics(
                k4 = NoteLeaderMetrics.report(svg).total.k4,
                e1 = EdgeLabelClearance.measure(name, svg).e1,
                area = vb[2] * vb[3],
                width = vb[2],
                height = vb[3],
                notes = NoteLeaderMetrics.noteRects(svg).size,
                honoured = NoteHintClearance.report(svg, script).honoured,
                warnings = warnings,
            )
        }

        /** The gate: `null` = B is better and may be taken, otherwise the reason it is rejected. */
        fun verdict(
            a: Metrics,
            b: Metrics,
        ): String? =
            when {
                b.k4 > a.k4 -> "K4 rises ${a.k4} -> ${b.k4}"
                b.e1 > a.e1 -> "E1 rises ${a.e1} -> ${b.e1}"
                b.k4 + b.e1 >= a.k4 + a.e1 -> "K4+E1 does not fall (${a.k4 + a.e1} -> ${b.k4 + b.e1})"
                b.area > 1.10 * a.area -> "area +${f((b.area / a.area - 1) * 100)} %"
                b.width > a.width + 200 -> "width +${f(b.width - a.width)} px"
                b.height > a.height + 200 -> "height +${f(b.height - a.height)} px"
                b.notes != a.notes -> "note count ${a.notes} -> ${b.notes}"
                b.honoured < a.honoured -> "honoured hints ${a.honoured} -> ${b.honoured}"
                !a.warnings.containsAll(b.warnings) -> "new warning ${(b.warnings - a.warnings).first()}"
                else -> null
            }

        class Run(
            val svg: String,
            val metrics: Metrics,
        )

        fun runA(
            name: String,
            script: String,
        ): Run? {
            val collected =
                VaultExampleRenderer.collectingFindings {
                    NotePlacementMissCollector.collecting { VaultExampleRenderer.render(script = script) }
                }
            val svg: String = collected.first.first.svg ?: return null
            val warn = HashSet<String>()
            collected.second.forEach { fd -> warn += fd.code + ":" + fd.message.replace(Regex("[0-9.]+"), "#") }
            collected.first.second.forEach { ms ->
                warn +=
                    (ms.code ?: "W004") + ":" + ms.noteId + ":" + ms.wanted.name + ":" + ms.placed.name
            }
            return Run(svg, measure(name, script, svg, warn))
        }

        fun runB(
            name: String,
            script: String,
            rooms: Map<NodeId, NoteRoom>,
        ): Run? {
            val collected =
                VaultExampleRenderer.collectingFindings {
                    NotePlacementMissCollector.collecting { VaultExampleRenderer.renderStmWithRooms(script = script, rooms = rooms) }
                }
            val svg: String = collected.first.first ?: return null
            val warn = HashSet<String>()
            collected.second.forEach { fd -> warn += fd.code + ":" + fd.message.replace(Regex("[0-9.]+"), "#") }
            collected.first.second.forEach { ms ->
                warn +=
                    (ms.code ?: "W004") + ":" + ms.noteId + ":" + ms.wanted.name + ":" + ms.placed.name
            }
            return Run(svg, measure(name, script, svg, warn))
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

        /** The eligible notes of run A, per (state, side), in document order. [variant] is 1, 2 or 3. */
        fun eligible(
            model: Sysml2Model,
            svg: String,
            variant: Int,
        ): List<Reserved> {
            val states = model.definitions.filterIsInstance<StateDefinition>().associateBy { it.id }
            val transitions = model.usages.filterIsInstance<TransitionUsage>()
            val nodes = NoteLeaderMetrics.nodeRects(svg)
            val notes = NoteLeaderMetrics.noteRects(svg)
            val leadersByNote = NoteLeaderMetrics.leaders(svg).groupBy { it.noteId }
            val groups = LinkedHashMap<Pair<String, Boolean>, MutableList<Double>>()
            for ((noteId, rect) in notes) {
                val ls = leadersByNote[noteId] ?: continue
                val targets = ls.map { it.targetId }.distinct()
                val target = targets.singleOrNull() ?: continue
                var anchor = target
                if (variant == 3 && anchor !in nodes) {
                    anchor =
                        transitions
                            .firstOrNull { NoteLeaderMetrics.sameEdge(target, it.id) }
                            ?.sourceStateId ?: continue
                } else if (anchor !in nodes) {
                    continue
                }
                val box = nodes[anchor] ?: continue
                val st = states[anchor] ?: continue
                if (st.isInitial || st.isFinal || st.effectiveKind != dev.kuml.sysml2.StateKind.State) continue
                if (variant == 1 && st.parentStateId != null) continue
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

        test("verdict: every rejection reason and the acceptance, with hand-made metrics") {
            fun m(
                k4: Int = 2,
                e1: Int = 1,
                area: Double = 1000.0,
                w: Double = 100.0,
                h: Double = 100.0,
                notes: Int = 2,
                hon: Int = 1,
                warn: Set<String> = setOf("W1"),
            ) = Metrics(k4, e1, area, w, h, notes, hon, warn)
            verdict(m(), m(k4 = 1)) shouldBe null
            verdict(m(), m(k4 = 3, e1 = 0))!!.startsWith("K4 rises") shouldBe true
            verdict(m(), m(e1 = 2, k4 = 0))!!.startsWith("E1 rises") shouldBe true
            verdict(m(), m())!!.startsWith("K4+E1 does not fall") shouldBe true
            verdict(m(), m(k4 = 1, area = 1101.0))!!.startsWith("area") shouldBe true
            verdict(m(), m(k4 = 1, w = 301.0))!!.startsWith("width") shouldBe true
            verdict(m(), m(k4 = 1, h = 301.0))!!.startsWith("height") shouldBe true
            verdict(m(), m(k4 = 1, notes = 1))!!.startsWith("note count") shouldBe true
            verdict(m(), m(k4 = 1, hon = 0))!!.startsWith("honoured") shouldBe true
            verdict(m(), m(k4 = 1, warn = setOf("W1", "W2")))!!.startsWith("new warning") shouldBe true
        }

        test("the room height follows the IbdNoteRoom rule") {
            heightOf(listOf(40.0)) shouldBe 24.0 + 40.0 + 16.0
            heightOf(listOf(40.0, 50.0)) shouldBe 24.0 + 90.0 + 12.0 + 16.0
            heightOf(listOf(150.0, 150.0)) shouldBe 200.0
        }

        test("STM note room: measured on the classpath fixtures and the vault examples (prototype, no production change)") {
            val out = StringBuilder()
            var sumA = 0
            var sumBest = 0
            var accepted = 0
            var candidates = 0
            for ((name, script) in scripts()) {
                val a = runA(name, script) ?: continue
                val model = VaultExampleRenderer.sysml2ModelOf(script) ?: continue
                val k4e1 = a.metrics.k4 + a.metrics.e1
                sumA += k4e1
                var best = k4e1
                out.appendLine("$name  A: K4=${a.metrics.k4} E1=${a.metrics.e1} area=${f(a.metrics.area)} notes=${a.metrics.notes}")
                if (k4e1 == 0) {
                    out.appendLine("    skipped: K4+E1 = 0")
                    continue
                }
                for (variant in 1..3) {
                    val reserved = eligible(model, a.svg, variant)
                    if (reserved.isEmpty()) {
                        out.appendLine("    V$variant: no eligible note")
                        continue
                    }
                    candidates++
                    val b = runB(name, script, rooms(reserved))
                    if (b == null) {
                        out.appendLine("    V$variant: run B failed")
                        continue
                    }
                    val v = verdict(a.metrics, b.metrics)
                    val rooms = reserved.joinToString(",") { "${it.nodeId}${if (it.top) "^" else "v"}${it.heights.size}" }
                    out.appendLine(
                        "    V$variant: rooms=[$rooms] K4=${b.metrics.k4} E1=${b.metrics.e1} area=${f(b.metrics.area)}" +
                            " (${f(
                                (b.metrics.area / a.metrics.area - 1) * 100,
                            )} %) warnings+=${(b.metrics.warnings - a.metrics.warnings).size}" +
                            "  ${if (v == null) "ACCEPTED" else "rejected: $v"}",
                    )
                    if (v == null && variant < 3) {
                        accepted++
                        best = minOf(best, b.metrics.k4 + b.metrics.e1)
                    }
                }
                sumBest += best
            }
            out.appendLine("K4+E1 sum today=$sumA, best accepted (V1/V2)=$sumBest, accepted runs=$accepted of $candidates candidate runs")
            out.appendLine(if (accepted > 0 && sumBest < sumA) "GO" else "NO-GO")
            println(out)
            File("build/sample-output").also { it.mkdirs() }
            File("build/sample-output/note-room-y13-stm.txt").writeText(out.toString())
        }

        // Disabled on purpose (Y13 measurement, NO-GO): in none of the 12 candidate runs the gate accepts B. Best near miss: fixture 50,
        // V1/V2, K4 4 -> 2 and E1 1 -> 0, but the drawing area grows 18.9 % against the 10 % limit. Enable when the room can be reserved
        // without growing the whole layered drawing (see CHANGELOG, PAL Welle Y13).
        xtest("STM note room lowers K4+E1 within the area limit (not reachable, see Y13 table)") {
            error("not implemented: no accepted run in the Y13 measurement")
        }
    })
