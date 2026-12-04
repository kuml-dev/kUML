@file:Suppress("RequireNamedArguments")

package dev.kuml.cli

import io.kotest.core.annotation.EnabledCondition
import io.kotest.core.annotation.EnabledIf
import io.kotest.core.spec.Spec
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import java.io.File
import java.nio.file.Files
import java.security.MessageDigest
import kotlin.math.abs
import kotlin.reflect.KClass

private val palModels = File("/Users/irakli/Documents/kUML/Workspaces/personalschleuse-pal-bereich-mixing-asp-81/models")

/** Opt-in (`KUML_PIN_MEASURE=1`), never in CI: about a thousand renders of local PAL documents. */
class PinMeasureEnabled : EnabledCondition {
    override fun evaluate(kclass: KClass<out Spec>): Boolean =
        System.getenv("KUML_PIN_MEASURE") == "1" && System.getenv("CI") == null && palModels.isDirectory
}

private class Measured(
    val covered: Int,
    val ids: String,
    val width: Double,
    val height: Double,
    val unsupported: Boolean,
) {
    val area: Double get() = width * height
}

/**
 * PAL wave Z1: sweeps `pin(side, gap, shift)` for single notes on **copies** of PAL documents (the workspace is read only,
 * asserted by SHA-256) and reports the best position: fewest covered elements, then smallest diagram area, then smallest
 * shift. Only ids and numbers are printed.
 */
@EnabledIf(PinMeasureEnabled::class)
class PalWelleZ1PinMeasurementTest :
    FunSpec({
        timeout = 3_600_000L

        val targets =
            listOf(
                "13-" to "a12-13",
                "47-" to "a13e-47",
                "62-" to "r23-62",
                "41-" to "p1-41",
                "41-" to "a6-41",
                "41-" to "a5e-41",
            )
        val gaps = listOf(24, 48, 72, 96, 144)
        val shifts = (-600..600 step 40).toList()

        fun sha(f: File): String = MessageDigest.getInstance("SHA-256").digest(f.readBytes()).joinToString("") { "%02x".format(it) }

        test("pin sweep on copies of PAL documents") {
            val before =
                palModels
                    .listFiles()
                    .orEmpty()
                    .filter { it.isFile }
                    .associate { it.name to sha(it) }
            val dir = Files.createTempDirectory("kuml-z1").toFile()
            val report = mutableListOf<String>()

            fun measure(
                script: String,
                noteId: String,
            ): Measured {
                val input = File(dir, "d.kuml.kts").apply { writeText(script) }
                val out = File(dir, "o.svg")
                val outcome = RenderPipeline.run(input = input, output = out.toPath(), format = "svg", width = 1200, themeName = null)
                val own = outcome.noteFindings.filter { it.subjectId == noteId }
                val w007 = own.firstOrNull { it.code == "KUML-NOTE-W007" }?.message
                val head = out.readText().substringAfter("<svg").substringBefore(">")

                fun dim(name: String) = Regex("\\s$name=\"([0-9.]+)\"").find(head)!!.groupValues[1].toDouble()
                return Measured(
                    covered =
                        w007?.let {
                            Regex("covers (\\d+) element")
                                .find(it)
                                ?.groupValues
                                ?.get(1)
                                ?.toInt() ?: 1
                        } ?: 0,
                    ids = w007?.substringAfter("): ", "")?.substringBeforeLast(": ") ?: "",
                    width = dim("width"),
                    height = dim("height"),
                    unsupported = own.any { it.code == "KUML-NOTE-W008" },
                )
            }

            fun emit(line: String) {
                report += line
                println("[welle-z1] $line")
            }
            try {
                for ((prefix, id) in targets) {
                    val doc = palModels.listFiles().orEmpty().single { it.name.startsWith(prefix) && it.extension == "md" }
                    val script = Regex("```kuml\\s*\\n(.*?)\\n```", RegexOption.DOT_MATCHES_ALL).find(doc.readText())!!.groupValues[1]
                    val at = script.indexOf("id = \"$id\"")
                    val match = Regex("placement\\s*=\\s*NotePlacement\\.(\\w+)").find(script, at)!!
                    val side = match.groupValues[1]
                    val base = measure(script, id)
                    var zero = 0
                    val results =
                        gaps.flatMap { gap ->
                            shifts.map { shift ->
                                val line = "pin = pin(side = NotePlacement.$side, gap = $gap, shift = $shift)"
                                val m = measure(script.replaceRange(match.range, line), id)
                                if (m.covered == 0) zero++
                                Triple(line, shift, m)
                            }
                        }
                    results.any { it.third.unsupported } shouldBe false
                    val best =
                        results.minWith(
                            compareBy<Triple<String, Int, Measured>> { it.third.covered }
                                .thenBy { it.third.area - base.area }
                                .thenBy { abs(it.second) },
                        )
                    val m = best.third
                    emit(
                        "doc=${prefix.dropLast(1)} note=$id baseline=${base.width}x${base.height} variants=${results.size} " +
                            "zeroOverlap=$zero",
                    )
                    emit(
                        "  best: ${best.first} covered=${m.covered} ids=[${m.ids}] size=${m.width}x${m.height} " +
                            "dw=${"%.1f".format(m.width - base.width)} dh=${"%.1f".format(m.height - base.height)} " +
                            "dArea=${"%.2f".format((m.area / base.area - 1) * 100)}%",
                    )
                }
            } finally {
                dir.deleteRecursively()
                File("build/sample-output").mkdirs()
                File("build/sample-output/z1-pin-measurement.txt").writeText(report.joinToString("\n", postfix = "\n"))
            }
            palModels
                .listFiles()
                .orEmpty()
                .filter { it.isFile }
                .associate { it.name to sha(it) } shouldBe before
        }
    })
