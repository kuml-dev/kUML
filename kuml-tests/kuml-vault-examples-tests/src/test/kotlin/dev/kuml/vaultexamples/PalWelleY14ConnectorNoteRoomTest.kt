@file:Suppress("RequireNamedArguments")

package dev.kuml.vaultexamples

import dev.kuml.core.model.note.NotePlacement
import dev.kuml.layout.EdgeId
import dev.kuml.layout.NodeId
import dev.kuml.layout.NoteRoom
import dev.kuml.layout.Size
import dev.kuml.layout.bridge.IbdNoteRoomProbe
import dev.kuml.layout.bridge.Sysml2LayoutBridge
import dev.kuml.layout.bridge.note.DefaultNoteMeasure
import dev.kuml.layout.bridge.note.NotePlacementConfig
import dev.kuml.layout.bridge.note.NotePlacementMissCollector
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import java.io.File
import java.util.Locale

/**
 * PAL Welle Y14 prototype (test only, no production code): would a note room at a connector (the space the Y4 gate reserves
 * above or below an IBD part) remove the side strip that an `ABOVE` / `BELOW` note on a connector adds to the width (H2)?
 *
 * Run A is the layout of today. A note qualifies when it has exactly one anchor, that anchor is a connector between two
 * top-level parts, the hint is ABOVE or BELOW, the middle segment of the connector in A is horizontal and the note has a W004
 * miss in A. Variants of run B: V1 = room at both end parts (like Y4), V2 = a centre label on the connector edge that is as
 * wide as the note plus 32 px and as high as the real label plus the room height (the layer dummy of ELK then holds the
 * room), V2c = the control: a centre label of the real label size only (what the label dummy alone does, without any room).
 *
 * Gate verdict (a pure function, [verdict]): B is accepted when no one of M (W004 misses), K (note closer than 8 px to a
 * connector), O (note overlaps a part, group or foreign connector), S (strip notes) and H2 rises, their sum V falls strictly,
 * the area does not grow by more than 0.01, the height by at most 200 px, E1, W001 and W002 do not rise, the number of drawn
 * notes does not change and no note that is drawn in A is lost. The +10 % area band is only logged. The table goes to
 * `build/sample-output/note-room-y14-ibd-connector.txt`.
 *
 * GO only when `pal-ibd/42` or `pal-ibd/47` (classpath fixtures, run on CI) gets an accepted run; V2 wins when both are accepted.
 */
class PalWelleY14ConnectorNoteRoomTest :
    FunSpec({
        timeout = 900_000L

        // The rule of `IbdNoteRoom` (internal there, so copied here; the constants test below keeps them honest).
        val gap = 12.0
        val anchorGap = 24.0
        val clearance = 16.0
        val cap = 200.0
        val maxPerSide = 2
        val maxConnectors = 16
        val labelPad = 32.0

        val fenced = Regex("```kuml\\s*\\n(.*?)\\n```", RegexOption.DOT_MATCHES_ALL)
        val palDir = File("/Users/irakli/Documents/kUML/Workspaces/personalschleuse-pal-bereich-mixing-asp-81/models")
        val docs = listOf("41-druckregelung-ibd", "42-erhitzer-ibd", "46-erhitzer-sicherheit-ibd", "47-erhitzer-stb-ibd")

        fun resource(path: String): String =
            PalWelleY14ConnectorNoteRoomTest::class.java
                .getResourceAsStream(path)!!
                .bufferedReader(Charsets.UTF_8)
                .readText()

        fun palScripts(): List<Pair<String, String>> {
            if (!palDir.isDirectory || System.getenv("CI") != null) {
                println("[welle-y14] PAL workspace not used (missing or CI), PAL documents skipped")
                return emptyList()
            }
            val tmp =
                java.nio.file.Files
                    .createTempDirectory("pal-y14")
                    .toFile()
            try {
                return listOf("42-erhitzer-ibd", "47-erhitzer-stb-ibd").mapNotNull { name ->
                    val src = File(palDir, "$name.md")
                    if (!src.isFile) return@mapNotNull null
                    val copy = File(tmp, src.name).also { src.copyTo(it, overwrite = true) }
                    val m = fenced.find(copy.readText()) ?: return@mapNotNull null
                    "pal $name" to m.groupValues[1]
                }
            } finally {
                tmp.deleteRecursively()
            }
        }

        fun f(v: Double) = String.format(Locale.ROOT, "%.1f", v)

        /** Everything measured on one rendered IBD. */
        class Metrics(
            val m: Int,
            val k: Int,
            val o: Int,
            val s: Int,
            val h2: Double,
            val area: Double,
            val width: Double,
            val height: Double,
            val e1: Int,
            val w001: Int,
            val w002: Int,
            val drawn: Set<String>,
            val guide: Double,
        ) {
            val v: Int get() = m + k + o + s
        }

        /** The gate: `null` = B is better and may be taken, otherwise the reason it is rejected. */
        fun verdict(
            a: Metrics,
            b: Metrics,
        ): String? =
            when {
                b.m > a.m -> "M rises ${a.m} -> ${b.m}"
                b.k > a.k -> "K rises ${a.k} -> ${b.k}"
                b.o > a.o -> "O rises ${a.o} -> ${b.o}"
                b.s > a.s -> "S rises ${a.s} -> ${b.s}"
                b.h2 > a.h2 + 0.01 -> "H2 rises ${f(a.h2)} -> ${f(b.h2)}"
                b.v >= a.v -> "no strict gain (V ${a.v} -> ${b.v})"
                b.area > a.area + 0.01 -> "area ${f(a.area)} -> ${f(b.area)} (+${f((b.area / a.area - 1) * 100)} %)"
                b.height > a.height + 200 -> "height +${f(b.height - a.height)} px"
                b.e1 > a.e1 -> "E1 rises ${a.e1} -> ${b.e1}"
                b.w001 > a.w001 -> "W001 rises ${a.w001} -> ${b.w001}"
                b.w002 > a.w002 -> "W002 rises ${a.w002} -> ${b.w002}"
                b.drawn.size != a.drawn.size -> "drawn notes ${a.drawn.size} -> ${b.drawn.size}"
                !b.drawn.containsAll(a.drawn) -> "note lost: ${(a.drawn - b.drawn).first()}"
                else -> null
            }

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
            misses: Int,
            codes: List<String>,
        ): Metrics {
            val vb = viewBox(svg)
            val notes = NoteLeaderMetrics.noteRects(svg)
            val edges = SvgGeometry.edgePolylines(svg)
            var k = 0
            for ((_, rect) in notes) for ((_, pts) in edges) if (NoteLeaderMetrics.crossesRect(pts, rect, -8.0)) k++
            val obstacles = NoteObstacleMetrics.report(svg).total
            val hint = NoteHintClearance.report(svg, script)
            val content = hint.content
            val strips = if (content == null) 0 else hint.notes.count { NoteHintClearance.widthContribution(it, content) > 0.0 }
            return Metrics(
                m = misses,
                k = k,
                o = obstacles.n1 + obstacles.n2,
                s = strips,
                h2 = hint.widthPx,
                area = vb[2] * vb[3],
                width = vb[2],
                height = vb[3],
                e1 = EdgeLabelClearance.measure(name, svg).e1,
                w001 = codes.count { it.endsWith("W001") },
                w002 = codes.count { it.endsWith("W002") },
                drawn = notes.keys,
                guide = NoteLeaderMetrics.leaders(svg).sumOf { it.length },
            )
        }

        class Run(
            val svg: String,
            val metrics: Metrics,
        )

        fun runA(
            name: String,
            script: String,
        ): Run? {
            // Gate off: run A is the layout before this wave (production has taken the accepted variant since Y14).
            val collected =
                IbdNoteRoomProbe
                    .collecting(gate = false) {
                        VaultExampleRenderer.collectingFindings {
                            NotePlacementMissCollector.collecting { VaultExampleRenderer.render(script = script) }
                        }
                    }.first
            val svg: String = collected.first.first.svg ?: return null
            val misses = collected.first.second.count { it.code == null }
            return Run(svg, measure(name, script, svg, misses, collected.second.map { it.code }))
        }

        fun runB(
            name: String,
            script: String,
            rooms: Map<NodeId, NoteRoom>,
            labels: Map<EdgeId, Size>,
        ): Run? {
            val collected =
                VaultExampleRenderer.collectingFindings {
                    NotePlacementMissCollector.collecting {
                        VaultExampleRenderer.renderIbdPrototype(script = script, rooms = rooms, edgeCenterLabels = labels)
                    }
                }
            val svg: String = collected.first.first ?: return null
            val misses = collected.first.second.count { it.code == null }
            return Run(svg, measure(name, script, svg, misses, collected.second.map { it.code }))
        }

        fun heightOf(heights: List<Double>): Double = minOf(cap, anchorGap + heights.sum() + gap * (heights.size - 1) + clearance)

        /** One connector that qualifies, with its notes (id, width, height) on one side. */
        class Reserved(
            val edgeId: EdgeId,
            val sourceNode: String,
            val targetNode: String,
            val top: Boolean,
            val notes: List<Triple<String, Double, Double>>,
            val labelW: Double,
            val labelH: Double,
        ) {
            val roomHeight: Double get() = heightOf(notes.map { it.third })
        }

        fun roomsOf(reserved: List<Reserved>): Map<NodeId, NoteRoom> {
            val out = LinkedHashMap<NodeId, NoteRoom>()
            for (r in reserved) {
                for (node in listOf(r.sourceNode, r.targetNode)) {
                    val old = out[NodeId(node)] ?: NoteRoom()
                    val h = r.roomHeight.toFloat()
                    out[NodeId(node)] = if (r.top) old.copy(top = maxOf(old.top, h)) else old.copy(bottom = maxOf(old.bottom, h))
                }
            }
            return out
        }

        fun labelsOf(
            reserved: List<Reserved>,
            withNotes: Boolean,
        ): Map<EdgeId, Size> =
            reserved.associate { r ->
                val w = if (withNotes) maxOf(r.labelW, (r.notes.maxOf { it.second }) + labelPad) else r.labelW
                val h = if (withNotes) r.labelH + r.roomHeight else r.labelH
                r.edgeId to Size(w.toFloat(), h.toFloat())
            }

        /** The real label rectangle of the edge group [edgeId] in the SVG (width, height), `0 x 0` when it has none. */
        fun realLabel(
            svg: String,
            edgeId: String,
        ): Pair<Double, Double> {
            val global =
                Regex(
                    """<g class="kuml-edge-label" data-edge-id="([^"]*)" data-label-id="[^"]*" data-label-rect="([-0-9.]+) ([-0-9.]+) ([0-9.]+) ([0-9.]+)"""",
                ).findAll(svg)
                    .firstOrNull { NoteLeaderMetrics.sameEdge(it.groupValues[1], edgeId) }
            if (global != null) return global.groupValues[4].toDouble() to global.groupValues[5].toDouble()
            val start =
                Regex("""<g id="${Regex.escape(edgeId)}">""").find(svg) ?: Regex("""<g id="conn:${Regex.escape(edgeId)}">""").find(svg)
            if (start != null) {
                val rest = svg.substring(start.range.last)
                val next = Regex("""<g id="[^"]+">""").find(rest, 1)?.range?.first ?: rest.length
                Regex("""<g class="kuml-edge-label" data-label-rect="([-0-9.]+) ([-0-9.]+) ([0-9.]+) ([0-9.]+)"""")
                    .find(rest.substring(0, next))
                    ?.let { return it.groupValues[3].toDouble() to it.groupValues[4].toDouble() }
            }
            return 0.0 to 0.0
        }

        /** True when the segment of the polyline that holds its middle (by length) is horizontal (|dy| < 1 px). */
        fun middleHorizontal(pts: List<Pair<Double, Double>>): Boolean {
            val total = pts.zipWithNext().sumOf { (p, q) -> kotlin.math.hypot(q.first - p.first, q.second - p.second) }
            var run = 0.0
            for ((p, q) in pts.zipWithNext()) {
                val len = kotlin.math.hypot(q.first - p.first, q.second - p.second)
                if (run + len >= total / 2) return kotlin.math.abs(q.second - p.second) < 1.0
                run += len
            }
            return false
        }

        /** The qualified connector notes of run A, appended to [log] when one is skipped. */
        fun qualify(
            script: String,
            a: Run,
            missed: Set<String>,
            log: StringBuilder,
        ): List<Reserved> {
            val (model, diagram) = VaultExampleRenderer.ibdOf(script) ?: return emptyList()
            val graph = Sysml2LayoutBridge.toLayoutGraph(model = model, diagram = diagram)
            val edges = SvgGeometry.edgePolylines(a.svg)
            val noteRects = NoteLeaderMetrics.noteRects(a.svg)
            val maxWidth = NotePlacementConfig().maxNoteWidth
            val groups = LinkedHashMap<Pair<String, Boolean>, Reserved>()
            for (c in model.comments) {
                val hint = c.note.placement
                if (hint != NotePlacement.ABOVE && hint != NotePlacement.BELOW) continue
                val targets =
                    model.commentLinks
                        .filter { it.link.noteId == c.id }
                        .map { it.link.targetId }
                        .distinct()
                val target = targets.singleOrNull() ?: continue
                val edge = graph.edges.firstOrNull { NoteLeaderMetrics.sameEdge(it.id.value, target) } ?: continue
                val partIds = graph.nodes.map { it.id.value }.toSet()
                if (edge.source.nodeId.value !in partIds || edge.target.nodeId.value !in partIds) {
                    log.appendLine("    skipped ${c.id}: connector end is not a top-level part")
                    continue
                }
                val pts = edges.entries.firstOrNull { NoteLeaderMetrics.sameEdge(it.key, target) || it.key == edge.id.value }?.value
                if (pts == null) {
                    log.appendLine("    skipped ${c.id}: connector polyline not found in the SVG")
                    continue
                }
                if (!middleHorizontal(pts)) {
                    log.appendLine("    skipped ${c.id}: vertical middle segment")
                    continue
                }
                if (c.id !in missed) {
                    log.appendLine("    skipped ${c.id}: no W004 miss in A")
                    continue
                }
                val size = DefaultNoteMeasure.measure(body = c.note.body, maxWidth = maxWidth, kind = c.note.kind)
                val key = edge.id.value to (hint == NotePlacement.ABOVE)
                val (lw, lh) = realLabel(a.svg, edge.id.value)
                val existing = groups[key]
                if (existing == null) {
                    groups[key] =
                        Reserved(
                            edgeId = edge.id,
                            sourceNode = edge.source.nodeId.value,
                            targetNode = edge.target.nodeId.value,
                            top = hint == NotePlacement.ABOVE,
                            notes = listOf(Triple(c.id, size.width.toDouble(), size.height.toDouble())),
                            labelW = lw,
                            labelH = lh,
                        )
                } else if (existing.notes.size < maxPerSide) {
                    groups[key] =
                        Reserved(
                            edgeId = existing.edgeId,
                            sourceNode = existing.sourceNode,
                            targetNode = existing.targetNode,
                            top = existing.top,
                            notes = existing.notes + Triple(c.id, size.width.toDouble(), size.height.toDouble()),
                            labelW = existing.labelW,
                            labelH = existing.labelH,
                        )
                }
            }
            return groups.values.take(maxConnectors)
        }

        fun line(
            tag: String,
            b: Metrics,
            a: Metrics,
            v: String?,
        ) = "    $tag: M=${b.m} K=${b.k} O=${b.o} S=${b.s} H2=${f(b.h2)} area=${f(b.area)} (${f((b.area / a.area - 1) * 100)} %) " +
            "w=${f(b.width)} h=${f(b.height)} E1=${b.e1} W001=${b.w001} W002=${b.w002} drawn=${b.drawn.size} guide=${f(b.guide)}  " +
            if (v == null) "ACCEPTED" else "rejected: $v"

        test("verdict: every rejection reason and the acceptance, with hand-made metrics") {
            fun m(
                m: Int = 2,
                k: Int = 1,
                o: Int = 1,
                s: Int = 1,
                h2: Double = 100.0,
                area: Double = 1000.0,
                h: Double = 100.0,
                e1: Int = 1,
                w1: Int = 1,
                w2: Int = 1,
                drawn: Set<String> = setOf("n1", "n2"),
            ) = Metrics(m, k, o, s, h2, area, 100.0, h, e1, w1, w2, drawn, 0.0)
            verdict(m(), m(m = 1, s = 0, h2 = 0.0)) shouldBe null
            verdict(m(), m(m = 3))!!.startsWith("M rises") shouldBe true
            verdict(m(), m(k = 2))!!.startsWith("K rises") shouldBe true
            verdict(m(), m(o = 2))!!.startsWith("O rises") shouldBe true
            verdict(m(), m(s = 2))!!.startsWith("S rises") shouldBe true
            verdict(m(), m(m = 1, h2 = 101.0))!!.startsWith("H2 rises") shouldBe true
            verdict(m(), m())!!.startsWith("no strict gain") shouldBe true
            verdict(m(), m(m = 1, area = 1000.5))!!.startsWith("area") shouldBe true
            verdict(m(), m(m = 1, h = 301.0, area = 1000.0))!!.startsWith("height") shouldBe true
            verdict(m(), m(m = 1, e1 = 2))!!.startsWith("E1 rises") shouldBe true
            verdict(m(), m(m = 1, w1 = 2))!!.startsWith("W001 rises") shouldBe true
            verdict(m(), m(m = 1, w2 = 2))!!.startsWith("W002 rises") shouldBe true
            verdict(m(), m(m = 1, drawn = setOf("n1")))!!.startsWith("drawn notes") shouldBe true
            verdict(m(), m(m = 1, drawn = setOf("n1", "n3")))!!.startsWith("note lost") shouldBe true
        }

        test("the room height follows the IbdNoteRoom rule") {
            heightOf(listOf(40.0)) shouldBe 24.0 + 40.0 + 16.0
            heightOf(listOf(40.0, 50.0)) shouldBe 24.0 + 90.0 + 12.0 + 16.0
            heightOf(listOf(150.0, 150.0)) shouldBe 200.0
        }

        test("IBD connector note room: measured on pal-ibd 41/42/46/47 and PAL docs 42/47 (prototype, no production change)") {
            val out = StringBuilder()
            val inputs =
                docs.map { "fixture $it" to resource("/pal-ibd/$it.kuml.kts") } + palScripts()
            var accepted = false
            var acceptedOnFixture = false
            for ((name, script) in inputs) {
                val a = runA(name, script) ?: continue
                val hint = NoteHintClearance.report(a.svg, script)
                out.appendLine(
                    "== $name  A: M=${a.metrics.m} K=${a.metrics.k} O=${a.metrics.o} S=${a.metrics.s} H2=${f(a.metrics.h2)} " +
                        "area=${f(a.metrics.area)} w=${f(a.metrics.width)} h=${f(a.metrics.height)} E1=${a.metrics.e1} " +
                        "W001=${a.metrics.w001} W002=${a.metrics.w002} drawn=${a.metrics.drawn.size} H1=${hint.honouredAb}/${hint.hintedAb}",
                )
                val missed =
                    IbdNoteRoomProbe
                        .collecting(gate = false) {
                            NotePlacementMissCollector.collecting { VaultExampleRenderer.render(script = script) }
                        }.first
                        .second
                        .filter { it.code == null }
                        .map { it.noteId }
                        .toSet()
                val reserved = qualify(script, a, missed, out)
                if (reserved.isEmpty()) {
                    out.appendLine("    no qualified connector note")
                    continue
                }
                out.appendLine(
                    "    qualified: " +
                        reserved.joinToString(", ") {
                            "${it.edgeId.value}${if (it.top) "^" else "v"}[${it.notes.joinToString(
                                "+",
                            ) { n -> n.first }}] label=${f(it.labelW)}x${f(it.labelH)} room=${f(it.roomHeight)}"
                        },
                )
                val results = LinkedHashMap<String, String?>()
                for (tag in listOf("V1", "V2", "V2c")) {
                    val rooms = if (tag == "V1") roomsOf(reserved) else emptyMap()
                    val labels =
                        when (tag) {
                            "V1" -> emptyMap()
                            "V2" -> labelsOf(reserved, withNotes = true)
                            else -> labelsOf(reserved, withNotes = false)
                        }
                    val b = runB(name, script, rooms, labels)
                    if (b == null) {
                        out.appendLine("    $tag: run B failed")
                        continue
                    }
                    val v = verdict(a.metrics, b.metrics)
                    out.appendLine(line(tag, b.metrics, a.metrics, v))
                    File("build/sample-output").also { it.mkdirs() }
                    val stem = name.replace(' ', '-')
                    File("build/sample-output/note-room-y14-$stem-A.svg").writeText(a.svg)
                    File("build/sample-output/note-room-y14-$stem-$tag.svg").writeText(b.svg)
                    results[tag] = v
                    if (tag != "V2c" && v == null) {
                        accepted = true
                        if (name.startsWith("fixture") && (name.contains("42-") || name.contains("47-"))) acceptedOnFixture = true
                    }
                }
                if (results["V2c"] == null && results.containsKey("V2c")) {
                    out.appendLine("    note: the control V2c is accepted on its own, the gain is not due to the room")
                    if (results["V2"] == null) acceptedOnFixture = false
                }
            }
            out.appendLine("any accepted (V1/V2)=$accepted, accepted on fixture 42 or 47=$acceptedOnFixture")
            out.appendLine(if (acceptedOnFixture) "GO" else "NO-GO")
            println(out)
            File("build/sample-output").also { it.mkdirs() }
            File("build/sample-output/note-room-y14-ibd-connector.txt").writeText(out.toString())
            check(inputs.isNotEmpty())
        }
    })
