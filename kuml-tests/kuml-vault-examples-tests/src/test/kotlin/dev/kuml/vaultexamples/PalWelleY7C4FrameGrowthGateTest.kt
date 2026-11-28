@file:Suppress("RequireNamedArguments")

package dev.kuml.vaultexamples

import io.kotest.core.spec.style.FunSpec
import java.io.File
import java.security.MessageDigest

/**
 * PAL Welle Y7 gate: a C4 system boundary frame grows by one note strip for a member note that has no slot inside (see
 * `C4NotePlacement`). Two things are pinned here:
 *
 * - every other X7 input except fixture `c4-x7/a-inside` renders byte-identical to master a5dcafb8 (SHA-256 of the SVG; the hashes were recorded on master by the
 *   X7 measuring test). The hash check runs only locally: SVG text depends on the font metrics of the machine, so CI skips it.
 * - PAL doc 36 (read only via a temp copy, skipped on CI and when the workspace is missing) has no C1 note, no G1 node and no C2
 *   note after the growth, and no edge runs through a note.
 */
class PalWelleY7C4FrameGrowthGateTest :
    FunSpec({
        timeout = 900_000L

        val fenced = Regex("```kuml\\s*\\n(.*?)\\n```", RegexOption.DOT_MATCHES_ALL)
        val palDir = File("/Users/irakli/Documents/kUML/Workspaces/personalschleuse-pal-bereich-mixing-asp-81/models")
        val onCi = System.getenv("CI") != null
        val vaultPrefixes = listOf("02 ", "09 ", "23 ", "24 ", "25 ", "26 ", "58 ")

        fun resource(path: String): String =
            PalWelleY7C4FrameGrowthGateTest::class.java
                .getResourceAsStream(path)!!
                .bufferedReader(Charsets.UTF_8)
                .readText()

        fun render(script: String): String? = VaultExampleRenderer.render(script = script).svg

        fun sha256(text: String): String =
            MessageDigest.getInstance("SHA-256").digest(text.toByteArray(Charsets.UTF_8)).joinToString("") { "%02x".format(it) }

        fun palSvg(name: String): String? {
            if (onCi || !palDir.isDirectory) {
                println("[welle-y7] PAL workspace not available, $name skipped")
                return null
            }
            val tmp =
                java.nio.file.Files
                    .createTempDirectory("pal-y7-doc")
                    .toFile()
            try {
                val copy = File(tmp, name).also { File(palDir, name).copyTo(it, overwrite = true) }
                return render(fenced.find(copy.readText())!!.groupValues[1])
            } finally {
                tmp.deleteRecursively()
            }
        }

        // SHA-256 of the SVG on master a5dcafb8 (PAL wave Y6), written by the X7 measuring test.
        val baselineHash: Map<String, String> =
            mapOf(
                "vault/02 C4 Container – Internet Banking" to "8a70f50c5b6e1f491ed1c84e76c56c1aaac7742a469f7916b3fb5c1589f1e922",
                "vault/09 C4 Landscape – Enterprise Banking" to "e78b39a693c7f034162513d09932b770cf5a05db5a322a197788a1c6453b3d37",
                "vault/23 C4 Context – Internet Banking" to "01bde24bc99bd20e025af5de27fdaa1b72f8ea7be112bf72d92ece8168c39787",
                "vault/24 C4 Component – Web App Internals" to "c7f6f6787012a4e3a9dcd51091eda796eb3a6ddaa6ca97b064dbb63981de908e",
                "vault/25 C4 Deployment – AWS Production" to "7d8adf8e46413cf9cdb356f51e8b8ca20a0f8c643edcc41e12cde012a225176f",
                "vault/26 C4 Dynamic – Checkout Flow" to "13748c5f5619318030d372263d8640cb1c197ff583c224d0bdccc81d7acddde6",
                "vault/58 C4 Context – Notizen" to "0e5891213df57aa89d5c60ab9dc4ba07c455b01c76ddced5b95ec6be690c3f9d",
                "c4-x7/b-outside" to "8e1b17bb1f42d5557f4c320e58f3652109f1dd14e4040a7c854f5d8d4c39522e",
            )
        val palHash35 = "a3bcd3f2bf5c8e2fef27cda8a70a5c0d05eaf7e76b750bc9740006a599fca796"

        test("Y7: every X7 input except doc 36 and fixture a is byte-identical to master, and no node is cut by a frame line (G1 = 0)") {
            val vault =
                VaultExampleLoader
                    .loadFromClasspath()
                    .filter { ex -> vaultPrefixes.any { ex.baseName.startsWith(it) } }
                    .associate { "vault/${it.baseName}" to it.kumlScript }
            val fixtures = listOf("c4-x7/b-outside").associateWith { resource("/$it.kuml.kts") }
            val all = vault + fixtures
            check(all.keys == baselineHash.keys) { "input set differs from the recorded baseline: ${all.keys} vs ${baselineHash.keys}" }
            for ((name, script) in all) {
                val svg = render(script) ?: error("$name: render failed")
                val rep = C4FrameNoteMetrics.measure(svg)
                check(rep.g1 == 0) { "$name: G1 ${rep.g1}: ${rep.offenders}" }
                if (!onCi) check(sha256(svg) == baselineHash.getValue(name)) { "$name: SVG differs from master" }
            }
            palSvg("35-kontext-c4.md")?.let { svg -> check(sha256(svg) == palHash35) { "PAL doc 35: SVG differs from master" } }
        }

        // Fixture a (X7: four notes at members with no slot a leader could reach) is a growth case as well: on master three of its
        // notes (a15-x7, a13-x7, a5-x7) lay outside the frame (SVG 1162 x 757, frame 533.5 x 709); now the frame grows and all four
        // notes lie inside it, 12 px clear of the frame lines. Local only: the sizes depend on the font metrics of the machine.
        test("Y7: fixture a grows its frame, all four notes lie inside it and nothing is cut by a frame line") {
            if (onCi) return@test
            val svg = render(resource("/c4-x7/a-inside.kuml.kts"))!!
            val frame = C4FrameNoteMetrics.frames(svg).single().rect
            val notes = NoteLeaderMetrics.noteRects(svg)
            check(notes.keys.size == 4) { "notes: ${notes.keys}" }
            for ((id, r) in notes) check(frame.contains(r, 12.0)) { "$id is not 12 px inside the frame: $r vs $frame" }
            val rep = C4FrameNoteMetrics.measure(svg)
            check(rep.c1 == 0 && rep.c2 == 0 && rep.g1 == 0) { "$rep ${rep.offenders}" }
            check(C4FrameNoteMetrics.edgeHits(svg) == 0) { "edge through a note: ${C4FrameNoteMetrics.edgeHitNotes(svg)}" }
        }

        // Doc 36 on master a5dcafb8: C1 = 1 (a13e-36), C2 = 0, C3 = 1, extraPx = 560.7, no edge through a note.
        test("Y7: doc 36 has no C1 note, no C2 note, no G1 node and no edge runs through a note") {
            val svg = palSvg("36-container-c4.md") ?: return@test
            val rep = C4FrameNoteMetrics.measure(svg)
            println("[welle-y7] doc 36 after growth: $rep ${rep.offenders} N1=${C4FrameNoteMetrics.edgeHitNotes(svg)}")
            check(rep.c1 == 0 && rep.c2 == 0 && rep.g1 == 0) { "$rep ${rep.offenders}" }
            check(C4FrameNoteMetrics.edgeHits(svg) == 0) { "edge through a note: ${C4FrameNoteMetrics.edgeHitNotes(svg)}" }
        }

        // Measured after Y7: extraPx = 292.3 (master 560.7, X7 baseline 548.7). Both a13e-36 and a2e-36 (anchors are members, both lay
        // outside the frame) move into one shared strip at the bottom of the frame; the canvas shrinks from 1900.5 x 991.5 to 1632.1 x 912.
        test("Y7/X7: doc 36 is not wider than the baseline of 548.7 px extra width") {
            val svg = palSvg("36-container-c4.md") ?: return@test
            val rep = C4FrameNoteMetrics.measure(svg)
            check(rep.extraPx <= 548.7 + 0.5) { "$rep" }
        }

        fun note(
            id: String,
            x: Int,
            y: Int,
        ) = """<g id="$id" transform="translate($x,$y)">""" +
            """<path d="M 0 0 L 66 0 L 80 14 L 80 32 L 0 32 Z" class="kuml-comment kuml-c4-note"/></g>"""

        fun svgWith(vararg nodes: String) =
            """
            <svg viewBox="0 0 700 500">
              <g id="nodes">
                <g id="kuml-diagram-frame"><rect x="2" y="2" width="696" height="496" class="kuml-frame"/></g>
                <g id="system-s" transform="translate(100,100)"><rect width="300" height="200" class="kuml-system"/></g>
                ${nodes.joinToString("\n")}
              </g>
              <g id="edges"></g>
            </svg>
            """.trimIndent()

        fun box(
            id: String,
            x: Int,
            y: Int,
            w: Int = 60,
            h: Int = 40,
        ) = """<g id="$id" transform="translate($x,$y)"><rect width="$w" height="$h" class="kuml-container"/></g>"""

        test("the G1 detector: a clean frame is 0, an intruder and a node cut by a frame line are counted, touching counts") {
            check(C4FrameNoteMetrics.measure(svgWith(box("in", 120, 150), box("out", 450, 150))).g1 == 0) { "clean frame must be 0" }
            // a node cut by the right frame line is G1
            val cut = C4FrameNoteMetrics.measure(svgWith(box("in", 120, 150), box("cut", 380, 150)))
            check(cut.g1 == 1) { "node cut by the right frame line: ${cut.g1} ${cut.offenders}" }
            check(cut.offenders.contains("G1:cut@system-s")) { "cut not reported: ${cut.offenders}" }
            // an outside node that touches the frame line exactly (x = 400) counts as crossing
            val touch = C4FrameNoteMetrics.measure(svgWith(box("touch", 400, 150)))
            check(touch.g1 == 1) { "touching must count: ${touch.g1}" }
            // a node 12 px outside the frame is no G1
            check(C4FrameNoteMetrics.measure(svgWith(box("away", 412, 150))).g1 == 0) { "a node 12 px outside is no G1" }
            // notes are never G1 (they are C2)
            check(C4FrameNoteMetrics.measure(svgWith(note("n", 380, 200))).g1 == 0) { "a note is never G1" }
        }
    })
