@file:Suppress("RequireNamedArguments")

package dev.kuml.vaultexamples

import io.kotest.core.spec.style.FunSpec
import java.io.File
import java.security.MessageDigest

/**
 * PAL Welle Y11 measuring gate for the lane-end length exception of `NotePlacer.improveByLanes` (anchor line up to
 * `min(3.0 * baseline + 48, 240 px)` when it removes a swimlane crossing, K2).
 *
 * Result of the wave: the exception was implemented and measured, and then NOT adopted. In no diagram (67 with notes, 50 PAL
 * documents plus the classpath fixtures) did a candidate fall into the exception band (regular length exceeded, at most 240 px);
 * Doc 62 `r23-62` stays at K2 = 1 because all three lane-end slots above the anchor are unrouted: the straight 230 px line at the
 * anchor's x runs through a node (`routeCrossesBoxes`), the left-shifted slot grows the drawing across the lane axis. This test
 * stays as the measuring tool and byte-identity gate (every diagram identical to the baseline given in `KUML_Y11_BASELINE`).
 *
 * The test renders every PAL document of the workspace (from a temp copy; skipped on CI and when the workspace is missing) and
 * all classpath fixtures (vault examples, STM x1/j2, ACT x3), measures K1..K5, L, drawing area, note overlap and the SVG hash
 * and writes the table to `build/sample-output/note-leaders-y11.txt`.
 *
 * Without environment variable `KUML_Y11_BASELINE` (a table written by this test on master) it only measures. With it, the
 * gate applies: every diagram except `pal/62-stoerungsbehandlung-act` must be byte identical to the baseline; Doc 62 must have
 * K2 strictly lower, K1 and K4 not higher, area not larger, no note overlap, `r23-62` straight and at most 240 px, every other
 * leader at most `2.0 * baseline + 48 px`.
 */
class PalWelleY11LaneExceptionGateTest :
    FunSpec({
        timeout = 1_800_000L

        val fenced = Regex("```kuml\\s*\\n(.*?)\\n```", RegexOption.DOT_MATCHES_ALL)
        val palDir = File("/Users/irakli/Documents/kUML/Workspaces/personalschleuse-pal-bereich-mixing-asp-81/models")
        val doc62 = "pal/62-stoerungsbehandlung-act"

        fun resource(path: String): String =
            PalWelleY11LaneExceptionGateTest::class.java
                .getResourceAsStream(path)!!
                .bufferedReader(Charsets.UTF_8)
                .readText()

        fun scripts(): List<Pair<String, String>> {
            val vault = VaultExampleLoader.loadFromClasspath().map { "vault/${it.baseName}" to it.kumlScript }
            val stm =
                listOf(
                    "sysml2-stm-x1/50-tuerverriegelung-stm",
                    "sysml2-stm-x1/52-druckampel-stm",
                    "sysml2-stm-x1/53-stoermeldeklassen-stm",
                    "sysml2-stm-x1/54-erhitzer-stm",
                    "sysml2-stm-x1/56-partikelmonitoring-stm",
                    "sysml2-stm-x1/57-betriebsart-vitec-stm",
                    "sysml2-stm-x1/58-schleusentuer-stm",
                    "sysml2-stm-j2/51-rueckluftklappe-stm",
                ).map { it to resource("/$it.kuml.kts") }
            val act = "sysml2-act-x3/62-67-kombiniert" to resource("/sysml2-act-x3/62-67-kombiniert.kuml.kts").replace("//INCLUDES//", "")
            val pal =
                if (palDir.isDirectory && System.getenv("CI") == null) {
                    val tmp =
                        java.nio.file.Files
                            .createTempDirectory("pal-leader-y11")
                            .toFile()
                    (palDir.listFiles() ?: emptyArray())
                        .filter { it.isFile && it.name.endsWith(".md") }
                        .sortedBy { it.name }
                        .mapNotNull { src ->
                            val copy = File(tmp, src.name).also { src.copyTo(it, overwrite = true) }
                            val m = fenced.find(copy.readText()) ?: return@mapNotNull null
                            "pal/${src.name.removeSuffix(".md")}" to m.groupValues[1]
                        }
                } else {
                    println("[welle-y11] PAL workspace not found or CI, PAL documents skipped")
                    emptyList()
                }
            return (vault + stm + act + pal).filter { it.second.contains("comment(") }
        }

        fun sha256(s: String): String = MessageDigest.getInstance("SHA-256").digest(s.toByteArray()).joinToString("") { "%02x".format(it) }

        fun area(svg: String): Double {
            val m = Regex("""viewBox="[-0-9.]+ [-0-9.]+ ([0-9.]+) ([0-9.]+)"""").find(svg) ?: return 0.0
            return m.groupValues[1].toDouble() * m.groupValues[2].toDouble()
        }

        fun noteOverlaps(svg: String): Int {
            val notes = NoteLeaderMetrics.noteRects(svg).values.toList()
            var n = 0
            for (i in notes.indices) {
                for (j in i + 1 until notes.size) {
                    val a = notes[i]
                    val b = notes[j]
                    if (a.x < b.right && b.x < a.right && a.y < b.bottom && b.y < a.bottom) n++
                }
            }
            return n
        }

        fun straight(pts: List<Pair<Double, Double>>): Boolean {
            val a = pts.first()
            val b = pts.last()
            val dx = b.first - a.first
            val dy = b.second - a.second
            val len = kotlin.math.hypot(dx, dy)
            if (len < 0.5) return false
            return pts.all { kotlin.math.abs((it.first - a.first) * dy - (it.second - a.second) * dx) / len <= 0.5 }
        }

        // Table line formats (tab separated): "D name k1 k2 k3 k4 k5 L area overlaps sha" and "L name leaderId length".
        test("measure lane-end exception (Y11)") {
            val out = StringBuilder()
            val dir = File("build/sample-output/note-leaders-y11").also { it.mkdirs() }
            val baseFile = System.getenv("KUML_Y11_BASELINE")?.let { File(it) }?.takeIf { it.isFile }
            val baseDiag = HashMap<String, List<String>>()
            val baseLeaders = HashMap<String, Double>()
            baseFile?.readLines()?.forEach { line ->
                val f = line.split('\t')
                if (f[0] == "D") baseDiag[f[1]] = f
                if (f[0] == "L") baseLeaders["${f[1]}/${f[2]}"] = f[3].toDouble()
            }
            val failures = ArrayList<String>()
            for ((name, script) in scripts()) {
                val r = VaultExampleRenderer.render(script = script)
                val svg = r.svg
                if (svg == null) {
                    println("[welle-y11] $name: render failed: ${r.error}")
                    continue
                }
                if (!svg.contains("note-link:")) continue
                dir.resolve(name.replace(Regex("[^A-Za-z0-9._-]"), "_") + ".svg").writeText(svg)
                val rep = NoteLeaderMetrics.report(svg)
                val t = rep.total
                val ar = area(svg)
                val ov = noteOverlaps(svg)
                val hash = sha256(svg)
                out.appendLine(
                    "D\t$name\t${t.k1}\t${t.k2}\t${t.k3}\t${t.k4}\t${t.k5}\t${"%.3f".format(
                        java.util.Locale.ROOT,
                        t.length,
                    )}\t$ar\t$ov\t$hash",
                )
                for ((id, v) in rep.perLeader) out.appendLine("L\t$name\t$id\t${"%.3f".format(java.util.Locale.ROOT, v.length)}")
                println("[welle-y11] $name $t area=$ar overlaps=$ov")
                val b = baseDiag[name] ?: continue
                if (b[10] == hash) continue
                if (name != doc62) {
                    failures += "$name: SVG differs from the baseline (only $doc62 may change)"
                    continue
                }
                val bk1 = b[2].toInt()
                val bk2 = b[3].toInt()
                val bk4 = b[5].toInt()
                if (!(t.k2 < bk2)) failures += "$name: K2 ${t.k2} is not below baseline $bk2"
                if (t.k1 > bk1) failures += "$name: K1 ${t.k1} > baseline $bk1"
                if (t.k4 > bk4) failures += "$name: K4 ${t.k4} > baseline $bk4"
                if (ar > b[8].toDouble() + 0.001) failures += "$name: area $ar > baseline ${b[8]}"
                if (ov != 0) failures += "$name: $ov note overlaps"
                for (l in NoteLeaderMetrics.leaders(svg)) {
                    val bl = baseLeaders["$name/${l.id}"] ?: continue
                    val exceptionLeader = l.id.startsWith("note-link:r23-62::")
                    if (exceptionLeader) {
                        if (l.length > 240.0 + 0.5) failures += "$name ${l.id}: L ${l.length} > 240"
                        if (!straight(l.pts)) failures += "$name ${l.id}: not straight"
                    } else if (l.length > bl * 2.0 + 48.0 + 0.5) {
                        failures += "$name ${l.id}: L ${l.length} > 2.0 * $bl + 48"
                    }
                }
                println("[welle-y11] $name CHANGED: baseline K1=$bk1 K2=$bk2 K4=$bk4 -> $t")
            }
            File("build/sample-output").also { it.mkdirs() }
            File("build/sample-output/note-leaders-y11.txt").writeText(out.toString())
            check(failures.isEmpty()) { failures.joinToString("\n") }
        }
    })
