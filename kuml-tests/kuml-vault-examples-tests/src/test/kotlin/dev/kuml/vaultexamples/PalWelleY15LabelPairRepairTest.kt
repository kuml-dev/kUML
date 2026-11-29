@file:Suppress("RequireNamedArguments")

package dev.kuml.vaultexamples

import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import java.io.File
import java.util.Locale

/**
 * PAL Welle Y15 prototype: would moving the single label that blocks the in-band positions of an E1 label (a pair move) lower E1
 * of a state machine without making anything else worse?
 *
 * The prototype ran the layout twice (pair move off and on) on every state machine and measured the rendered SVG (E1/E2/E3 of
 * [EdgeLabelClearance], K4 of [NoteLeaderMetrics], overlapping label rectangles, drawing area); [verdict] is its acceptance rule.
 * Result: GO, state machine 58 goes from E1=3 to E1=2, nothing else changes. This test now pins that result against the numbers
 * measured on master. The table goes to `build/sample-output/label-pair-y15.txt`.
 */
class PalWelleY15LabelPairRepairTest :
    FunSpec({
        timeout = 1_800_000L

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
        val fenced = Regex("```kuml\\s*\\n(.*?)\\n```", RegexOption.DOT_MATCHES_ALL)
        val palDir = File("/Users/irakli/Documents/kUML/Workspaces/personalschleuse-pal-bereich-mixing-asp-81/models")

        fun resource(path: String): String =
            PalWelleY15LabelPairRepairTest::class.java
                .getResourceAsStream(path)!!
                .bufferedReader(Charsets.UTF_8)
                .readText()

        fun scripts(): List<Pair<String, String>> {
            val out = ArrayList<Pair<String, String>>()
            for (f in fixtures) out += f to resource("/$f.kuml.kts")
            for (ex in VaultExampleLoader.loadFromClasspath()) if (ex.kumlScript.contains("stmDiagram")) out += ex.baseName to ex.kumlScript
            if (palDir.isDirectory && System.getenv("CI") == null) {
                palDir
                    .listFiles { f -> f.extension == "md" }
                    .orEmpty()
                    .sortedBy { it.name }
                    .forEach { f ->
                        val s = fenced.find(f.readText())?.groupValues?.get(1)
                        if (s != null && s.contains("stmDiagram")) out += "pal/${f.nameWithoutExtension}" to s
                    }
            }
            return out
        }

        fun f(v: Double) = String.format(Locale.ROOT, "%.1f", v)

        class Metrics(
            val e1: Int,
            val e2: Int,
            val e3: Int,
            val k4: Int,
            val overlaps: Int,
            val width: Double,
            val height: Double,
        )

        fun viewBox(svg: String): List<Double> =
            Regex("""viewBox="([-0-9.]+) ([-0-9.]+) ([0-9.]+) ([0-9.]+)"""")
                .find(svg)!!
                .groupValues
                .drop(1)
                .map { it.toDouble() }

        val rectRe = Regex("""<g class="kuml-edge-label"[^>]*data-label-rect="([-0-9.]+) ([-0-9.]+) ([-0-9.]+) ([-0-9.]+)"""")

        fun overlaps(svg: String): Int {
            val rs = rectRe.findAll(svg).map { m -> m.groupValues.drop(1).map { it.toDouble() } }.toList()
            var n = 0
            for (i in rs.indices) {
                for (j in i + 1 until rs.size) {
                    val a = rs[i]
                    val b = rs[j]
                    if (a[0] < b[0] + b[2] && b[0] < a[0] + a[2] && a[1] < b[1] + b[3] && b[1] < a[1] + a[3]) n++
                }
            }
            return n
        }

        val labelIdRe =
            Regex("""<g class="kuml-edge-label" data-edge-id="([^"]*)"[^>]*data-label-rect="([-0-9.]+ [-0-9.]+ [-0-9.]+ [-0-9.]+)"""")

        fun labelRects(svg: String): Map<String, String> = labelIdRe.findAll(svg).associate { it.groupValues[1] to it.groupValues[2] }

        fun measure(
            name: String,
            svg: String,
        ): Metrics {
            val c = EdgeLabelClearance.measure(name, svg)
            val vb = viewBox(svg)
            return Metrics(c.e1, c.e2, c.e3, NoteLeaderMetrics.report(svg).total.k4, overlaps(svg), vb[2], vb[3])
        }

        /** null = B is accepted. E1 strictly fewer; E2, E3, overlaps not worse; area equal within 0.01 relative. */
        fun verdict(
            a: Metrics,
            b: Metrics,
        ): String? =
            when {
                b.e1 >= a.e1 -> "E1 does not fall ${a.e1} -> ${b.e1}"
                b.e2 > a.e2 -> "E2 rises ${a.e2} -> ${b.e2}"
                b.e3 > a.e3 -> "E3 rises ${a.e3} -> ${b.e3}"
                b.k4 > a.k4 -> "K4 rises ${a.k4} -> ${b.k4}"
                b.overlaps > a.overlaps -> "label overlaps rise ${a.overlaps} -> ${b.overlaps}"
                kotlin.math.abs(b.width * b.height / (a.width * a.height) - 1.0) > 0.01 -> "area changes"
                else -> null
            }

        test("verdict: every rejection reason and the acceptance, with hand-made metrics") {
            fun m(
                e1: Int = 2,
                e2: Int = 1,
                e3: Int = 0,
                k: Int = 0,
                o: Int = 0,
                w: Double = 100.0,
                h: Double = 100.0,
            ) = Metrics(e1, e2, e3, k, o, w, h)
            verdict(m(), m(e1 = 1)) shouldBe null
            verdict(m(), m())!!.startsWith("E1 does not fall") shouldBe true
            verdict(m(), m(e1 = 1, e2 = 2))!!.startsWith("E2 rises") shouldBe true
            verdict(m(), m(e1 = 1, e3 = 1))!!.startsWith("E3 rises") shouldBe true
            verdict(m(), m(e1 = 1, k = 1))!!.startsWith("K4 rises") shouldBe true
            verdict(m(), m(e1 = 1, o = 1))!!.startsWith("label overlaps") shouldBe true
            verdict(m(), m(e1 = 1, w = 120.0))!!.startsWith("area") shouldBe true
        }

        // Measured on master (before the pair move, PAL Welle Y15 prototype run A). Area in px^2.
        class Baseline(
            val e1: Int,
            val k4: Int,
            val area: Double,
        )

        val baseline =
            mapOf(
                "sysml2-stm-x1/50-tuerverriegelung-stm" to Baseline(e1 = 1, k4 = 4, area = 1825572.0),
                "sysml2-stm-j2/51-rueckluftklappe-stm" to Baseline(e1 = 3, k4 = 3, area = 2448827.4),
                "sysml2-stm-x1/53-stoermeldeklassen-stm" to Baseline(e1 = 1, k4 = 1, area = 1204190.0),
                "sysml2-stm-x1/58-schleusentuer-stm" to Baseline(e1 = 3, k4 = 9, area = 1832159.1),
            )

        test("STM label pair move: measured on fixtures, vault examples and (locally) the PAL documents") {
            val out = StringBuilder()
            for ((name, script) in scripts()) {
                val svg = VaultExampleRenderer.render(script = script).svg ?: continue
                val m = measure(name, svg)
                val key = name.removePrefix("pal/").let { n -> baseline.keys.firstOrNull { it.endsWith("/$n") } ?: name }
                val base = baseline[key]
                out.appendLine(
                    "$name  E1=${m.e1} E2=${m.e2} E3=${m.e3} K4=${m.k4} ov=${m.overlaps} area=${f(m.width * m.height)}" +
                        (if (base != null) "  (master: E1=${base.e1} K4=${base.k4})" else ""),
                )
                if (base != null) {
                    (m.e1 <= base.e1) shouldBe true
                    (m.k4 <= base.k4) shouldBe true
                    m.e2 shouldBe 0
                    m.e3 shouldBe 0
                    m.overlaps shouldBe 0
                    f(m.width * m.height) shouldBe f(base.area)
                    if (key.endsWith("58-schleusentuer-stm")) m.e1 shouldBe 2
                }
            }
            println(out)
            File("build/sample-output").also { it.mkdirs() }
            File("build/sample-output/label-pair-y15.txt").writeText(out.toString())
        }
    })
