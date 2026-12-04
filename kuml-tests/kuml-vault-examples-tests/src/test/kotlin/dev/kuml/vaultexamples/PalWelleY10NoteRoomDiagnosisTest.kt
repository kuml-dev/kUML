@file:Suppress("RequireNamedArguments")

package dev.kuml.vaultexamples

import dev.kuml.layout.bridge.IbdNoteRoomProbe
import dev.kuml.layout.bridge.note.NotePlacementMissCollector
import io.kotest.core.spec.style.FunSpec
import java.io.File
import java.security.MessageDigest

/**
 * PAL Welle Y10 diagnosis (no production change): which part of an IBD's width comes from the side strip of `ABOVE` / `BELOW`
 * notes (H2), why the note room gate rejects the second layout for 41, and whether a single-note room (Tesler's single-note
 * check) would be a strict Pareto improvement. Measures on the rendered SVG only. The table goes to
 * `build/sample-output/note-room-y10.txt`.
 *
 * - The fixtures `pal-ibd/41, 42, 46, 47` are on the classpath and run everywhere: structural asserts only (46 is the control
 *   without hints, the gate never changes a fixture it does not ask a second layout for).
 * - The PAL documents (read only, copied into a temp dir, skipped on CI) carry the measured numbers.
 */
class PalWelleY10NoteRoomDiagnosisTest :
    FunSpec({
        timeout = 900_000L

        val fenced = Regex("```kuml\\s*\\n(.*?)\\n```", RegexOption.DOT_MATCHES_ALL)
        val palDir = File("/Users/irakli/Documents/kUML/Workspaces/personalschleuse-pal-bereich-mixing-asp-81/models")
        val docs = listOf("41-druckregelung-ibd", "42-erhitzer-ibd", "46-erhitzer-sicherheit-ibd", "47-erhitzer-stb-ibd")

        fun resource(path: String): String =
            PalWelleY10NoteRoomDiagnosisTest::class.java
                .getResourceAsStream(path)!!
                .bufferedReader(Charsets.UTF_8)
                .readText()

        fun palScripts(): List<Pair<String, String>> {
            if (!palDir.isDirectory || System.getenv("CI") != null) {
                println("[welle-y10] PAL workspace not used (missing or CI), PAL documents skipped")
                return emptyList()
            }
            val tmp =
                java.nio.file.Files
                    .createTempDirectory("pal-y10")
                    .toFile()
            return docs.mapNotNull { name ->
                val src = File(palDir, "$name.md")
                if (!src.isFile) return@mapNotNull null
                val copy = File(tmp, src.name).also { src.copyTo(it, overwrite = true) }
                val m = fenced.find(copy.readText()) ?: return@mapNotNull null
                // The measured numbers below describe the automatic note placement; an explicit
                // pin() added to the workspace later would change them, so it is dropped here.
                name to
                    m.groupValues[1]
                        .lineSequence()
                        .filterNot { it.trimStart().startsWith("pin = pin(") }
                        .joinToString("\n")
            }
        }

        fun sha(svg: String): String =
            MessageDigest.getInstance("SHA-256").digest(svg.toByteArray(Charsets.UTF_8)).joinToString("") { "%02x".format(it) }

        class Run(
            val svg: String,
            val misses: Int,
            val findings: List<String>,
            val decisions: List<IbdNoteRoomProbe.Decision>,
        )

        fun render(
            script: String,
            gate: Boolean,
        ): Run {
            val (collected, decisions) =
                IbdNoteRoomProbe.collecting(gate = gate) {
                    VaultExampleRenderer.collectingFindings {
                        NotePlacementMissCollector.collecting { VaultExampleRenderer.render(script = script) }
                    }
                }
            val (rendered, findings) = collected
            return Run(
                svg = rendered.first.svg!!,
                misses = rendered.second.count { it.code == null },
                findings = findings.map { it.code }.sorted(),
                decisions = decisions,
            )
        }

        /** First criterion of the gate verdict (in the verdict's order) that rejects run B, from the recorded decision. */
        fun rejectingCriterion(d: IbdNoteRoomProbe.Decision): String =
            when {
                d.takenB -> "none (B taken)"
                d.missesB >= d.missesA -> "(1) misses ${d.missesA} -> ${d.missesB}"
                d.areaB > d.areaA + 0.01 -> "(2) area %.0f -> %.0f (+%.1f %%)".format(d.areaA, d.areaB, (d.areaB / d.areaA - 1) * 100)
                else -> "(3-5) ${d.reason}"
            }

        fun f(v: Double) = "%.1f".format(v)

        fun diagnose(
            name: String,
            script: String,
            out: StringBuilder,
        ): Triple<Run, Run, NoteHintReport> {
            fun log(line: String) {
                println("[welle-y10] $line")
                out.appendLine(line)
            }
            val off = render(script = script, gate = false)
            val on = render(script = script, gate = true)
            val rep = NoteHintClearance.report(off.svg, script)
            val classes = VaultExampleRenderer.ibdNoteEligibility(script)
            val admitted = classes.filterValues { it == "eligible" }.keys
            val same = sha(off.svg) == sha(on.svg)
            val head = "== $name  ab-hinted=${rep.hintedAb} H1=${rep.honouredAb} H2=${f(rep.widthPx)} px  w=${f(rep.svgWidth)}  same=$same"
            log(head)
            val content = rep.content
            for (n in rep.notes.filter { it.hint == "ABOVE" || it.hint == "BELOW" }) {
                val side =
                    when {
                        content == null -> "?"
                        n.rect.right <= content.x -> "left strip"
                        n.rect.x >= content.right -> "right strip"
                        else -> "inside x range"
                    }
                val gap =
                    when {
                        content == null -> Double.NaN
                        n.rect.right <= content.x -> content.x - n.rect.right
                        n.rect.x >= content.right -> n.rect.x - content.right
                        else -> 0.0
                    }
                log(
                    "  note ${n.noteId} ${n.hint} anchor=${classes[n.noteId]} admitted=${n.noteId in admitted} " +
                        "H1=${NoteHintClearance.honoured(n)} $side w=${f(n.rect.w)} gap=${f(gap)} " +
                        "H2-contribution=${f(content?.let { NoteHintClearance.widthContribution(n, it) } ?: 0.0)}",
                )
            }
            if (on.decisions.isEmpty()) {
                log("  gate: no decision (second layout never asked for)")
            }
            for (d in on.decisions) {
                log(
                    "  gate ${d.diagram}: reserved=${d.reservedNoteIds} takenB=${d.takenB} (${d.reason}) " +
                        "misses ${d.missesA}->${d.missesB} " +
                        "area ${d.areaA}->${d.areaB}; rejecting: ${rejectingCriterion(d)}",
                )
            }
            return Triple(off, on, rep)
        }

        test("fixtures: 46 is the control, 42 takes the connector room (Y14), 47 asks and is rejected") {
            val out = StringBuilder()
            for (name in docs) {
                val script = resource("/pal-ibd/$name.kuml.kts")
                val (off, on, rep) = diagnose("fixture $name", script, out)
                when (name) {
                    "46-erhitzer-sicherheit-ibd" -> {
                        check(rep.hintedAb == 0) { "$name: expected no ABOVE/BELOW hint, got ${rep.hintedAb}" }
                        check(rep.widthPx == 0.0) { "$name: expected H2 = 0" }
                        check(sha(off.svg) == sha(on.svg)) { "$name: the control must be byte-identical" }
                    }
                    // PAL Welle Y14: the notes on a connector reserve room at both end parts.
                    "42-erhitzer-ibd" ->
                        check(on.decisions.single().takenB) { "$name: the connector room must be taken: ${on.decisions}" }
                    "47-erhitzer-stb-ibd" ->
                        check(
                            on.decisions.single().let { !it.takenB && it.reason.startsWith("no fewer note misses") && it.areaB > it.areaA },
                        ) {
                            "$name: expected a rejection (no gain, larger drawing): ${on.decisions}"
                        }
                }
            }
            File("build/sample-output").mkdirs()
            File("build/sample-output/note-room-y10-fixtures.txt").writeText(out.toString())
        }

        test("PAL documents: where the width of 41, 42, 47 comes from, and the single-note check for 41") {
            val scripts = palScripts()
            if (scripts.isEmpty()) return@test
            val out = StringBuilder()
            val results = LinkedHashMap<String, Triple<Run, Run, NoteHintReport>>()
            for ((name, script) in scripts) results[name] = diagnose("pal $name", script, out)

            // Measured expectations (this machine, 2026-11-29).
            fun h2(name: String) = results[name]?.third?.widthPx

            fun near(
                name: String,
                expected: Double,
            ) = check(kotlin.math.abs((h2(name) ?: Double.NaN) - expected) <= 0.1) { "$name H2 ${h2(name)} != $expected" }
            near("41-druckregelung-ibd", 618.6)
            near("42-erhitzer-ibd", 360.8)
            near("47-erhitzer-stb-ibd", 634.2)
            val d41 = results["41-druckregelung-ibd"]!!.second.decisions.single()
            check(!d41.takenB && d41.reason == "no fewer note misses (2 -> 3)") { "41 gate: $d41" }
            check(
                results["42-erhitzer-ibd"]!!
                    .second.decisions
                    .single()
                    .takenB,
            ) { "42: the connector room must be taken (Y14)" }
            check(
                !results["47-erhitzer-stb-ibd"]!!
                    .second.decisions
                    .single()
                    .takenB,
            ) { "47: the connector room must be rejected (Y14)" }
            check(h2("46-erhitzer-sicherheit-ibd") == 0.0) { "46 H2 ${h2("46-erhitzer-sicherheit-ibd")}" }
            check(results["46-erhitzer-sicherheit-ibd"]!!.third.hintedAb == 0) { "46 has ABOVE/BELOW hints" }
            check(sha(results["46-erhitzer-sicherheit-ibd"]!!.first.svg) == sha(results["46-erhitzer-sicherheit-ibd"]!!.second.svg))

            // Step 2: Tesler's single-note check, only where the second layout was rejected with >= 2 reserved notes.
            for ((name, script) in scripts) {
                val on = results[name]!!.second
                val d = on.decisions.singleOrNull { !it.takenB && it.reservedNoteIds.size >= 2 } ?: continue
                val repA = results[name]!!.third
                out.appendLine(
                    "== single-note check $name: A misses=${d.missesA} H1=${repA.honouredAb} H2=${f(repA.widthPx)} area=${f(
                        repA.svgWidth * repA.svgHeight,
                    )}",
                )
                for (id in d.reservedNoteIds.sorted().take(2)) {
                    val (collected, decisions) =
                        IbdNoteRoomProbe.collecting(gate = true, forceSecond = true) {
                            VaultExampleRenderer.collectingFindings {
                                NotePlacementMissCollector.collecting { VaultExampleRenderer.renderIbdWithRooms(script, setOf(id)) }
                            }
                        }
                    val (rendered, findings) = collected
                    val svg = rendered.first ?: continue
                    val dec = decisions.single()
                    val rep = NoteHintClearance.report(svg, script)
                    val aFindings = results[name]!!.first.findings.toMutableList()
                    val bFindings = findings.map { it.code }.sorted().toMutableList()
                    aFindings.forEach { bFindings.remove(it) }
                    val drawn = Regex("""class="kuml-comment[ "]""").findAll(svg).count()
                    val drawnA = Regex("""class="kuml-comment[ "]""").findAll(results[name]!!.first.svg).count()
                    val pareto =
                        rep.widthPx < repA.widthPx &&
                            dec.missesB <= d.missesA &&
                            bFindings.isEmpty() &&
                            drawn >= drawnA &&
                            rep.svgWidth * rep.svgHeight <= repA.svgWidth * repA.svgHeight + 0.01
                    val line =
                        "  candidate room for $id: misses ${d.missesA}->${dec.missesB} H1=${rep.honouredAb} H2=${f(rep.widthPx)} " +
                            "area=${f(
                                rep.svgWidth * rep.svgHeight,
                            )} extra findings=$bFindings notes drawn $drawnA->$drawn pareto-better=$pareto"
                    println("[welle-y10] $line")
                    out.appendLine(line)
                    check(!pareto) { "$name/$id is a strict Pareto improvement: the gate needs a subset loop (see plan step 2)" }
                }
            }
            File("build/sample-output").mkdirs()
            File("build/sample-output/note-room-y10.txt").writeText(out.toString())
        }
    })
