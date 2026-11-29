@file:Suppress("RequireNamedArguments")

package dev.kuml.vaultexamples

import io.kotest.core.spec.style.FunSpec
import java.io.File

/**
 * PAL Welle Y12 diagnosis (test only): per corner of the content box, where would the free-standing legend fit and what blocks it.
 * Works on the rendered SVG (font independent). Output: `build/sample-output/pal-y12-corner-diagnosis.txt`.
 */
class PalWelleY12DenseCornerDiagnosisTest :
    FunSpec({
        fun resource(name: String): String =
            PalWelleY12DenseCornerDiagnosisTest::class.java
                .getResourceAsStream("/sysml2-act-y3/$name.kuml.kts")!!
                .bufferedReader(Charsets.UTF_8)
                .readText()

        val names =
            listOf(
                "sysml2-act-y3-legend-dense-corner",
                "sysml2-act-y3-two-legends",
                "sysml2-act-y3-legend-free-corner",
                "sysml2-act-y3-legend-no-lanes",
            )

        test("corner diagnosis of the legend fixtures") {
            val out = StringBuilder()
            for (n in names) {
                val svg = VaultExampleRenderer.render(script = resource(n)).svg!!
                val rows = LooseNoteCornerMetrics.cornerDiagnosis(svg)
                check(rows.isNotEmpty()) { "$n: no free-standing note found" }
                check(rows == LooseNoteCornerMetrics.cornerDiagnosis(svg)) { "$n: diagnosis not deterministic" }
                out.appendLine("== $n area=${LooseNoteCornerMetrics.imageArea(svg)}")
                rows.forEach { out.appendLine("  $it") }
            }
            val dense = LooseNoteCornerMetrics.cornerDiagnosis(VaultExampleRenderer.render(script = resource(names[0])).svg!!)
            // Case B of the plan: no corner (nor lane corner) of the dense fixture takes the legend under the Y3 rules; the legend is
            // wider than the inner width of every lane, so even free occupancy at the top (relaxed rows) cannot satisfy the lane rule.
            check(
                dense
                    .filter {
                        !it.corner.endsWith("occupancy")
                    }.all { it.firstFree == null },
            ) { "dense corner: a candidate exists, re-plan (case A)" }
            check(
                dense.filter { it.corner.startsWith("lane") }.all { it.blocker?.startsWith("grid") == true },
            ) { "lane rows: grid expected" }
            val freeCorner = LooseNoteCornerMetrics.cornerDiagnosis(VaultExampleRenderer.render(script = resource(names[2])).svg!!)
            check(freeCorner.first { it.corner == "BR" }.firstFree != null) { "free-corner fixture: BR must be free" }
            println("[welle-y12]\n$out")
            File("build/sample-output").also { it.mkdirs() }
            File("build/sample-output/pal-y12-corner-diagnosis.txt").writeText(out.toString())
        }
    })
