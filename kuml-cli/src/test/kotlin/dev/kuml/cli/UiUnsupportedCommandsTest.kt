package dev.kuml.cli

import com.github.ajalt.clikt.testing.test
import dev.kuml.cli.export.LatexExportService
import dev.kuml.core.script.DiagramExtractor
import dev.kuml.core.script.ExtractedDiagram
import dev.kuml.core.script.KumlScriptHost
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.string.shouldNotContain
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.PrintStream
import java.nio.file.Files
import kotlin.script.experimental.api.ResultWithDiagnostics

/**
 * ADR-0019 wave 1d-2 — every pipeline that cannot process a UI wireframe model yet says so clearly: exit 3,
 * one shared wording ("not yet supported", points to `kuml validate`), no stack trace, no output file.
 */
class UiUnsupportedCommandsTest :
    FunSpec({

        val script = File("src/test/resources/ui/valid-login.kuml.kts").absolutePath
        val outDir = Files.createTempDirectory("kuml-ui-unsupported").toFile()

        /** Exit code and everything the command wrote to stdout and stderr (several commands use System.err directly). */
        fun run(args: List<String>): Pair<Int, String> {
            val oldErr = System.err
            val captured = ByteArrayOutputStream()
            System.setErr(PrintStream(captured, true, Charsets.UTF_8))
            try {
                val result = KumlCli().test(args)
                return result.statusCode to (result.output + captured.toString(Charsets.UTF_8))
            } finally {
                System.setErr(oldErr)
            }
        }

        fun expectRefused(
            args: List<String>,
            vararg outputs: File,
        ) {
            val (status, output) = run(args)
            status shouldBe ExitCodes.SCRIPT_ERROR
            output shouldContain "not yet supported"
            output shouldContain "kuml validate"
            output shouldNotContain "Exception"
            output shouldNotContain "\tat "
            outputs.forEach { it.exists() shouldBe false }
        }

        test("render") {
            val out = outDir.resolve("r.svg")
            expectRefused(listOf("render", script, "--format", "svg", "--output", out.absolutePath), out)
            val png = outDir.resolve("r.png")
            expectRefused(listOf("render", script, "--format", "png", "--output", png.absolutePath), png)
        }

        test("dump-json") {
            val d = outDir.resolve("d.json")
            val l = outDir.resolve("l.json")
            val m = outDir.resolve("m.json")
            expectRefused(
                listOf(
                    "dump-json",
                    script,
                    "--diagram-out",
                    d.absolutePath,
                    "--layout-out",
                    l.absolutePath,
                    "--model-out",
                    m.absolutePath,
                ),
                d,
                l,
                m,
            )
        }

        test("export (structurizr, xmi, arxml)") {
            for (format in listOf("structurizr", "xmi", "arxml")) {
                val out = outDir.resolve("e-$format.out")
                expectRefused(listOf("export", script, "--format", format, "--output", out.absolutePath), out)
            }
        }

        test("generate") {
            val dir = outDir.resolve("gen")
            expectRefused(listOf("generate", "--input", script, "--plugin", "kotlin", "--output", dir.absolutePath))
            File(dir, "x").exists() shouldBe false
        }

        test("simulate refuses a UI model: exit 3, no stack trace") {
            val (status, output) = run(listOf("simulate", script, "--interactive"))
            status shouldBe ExitCodes.SCRIPT_ERROR
            output shouldContain "cannot be simulated"
            output shouldNotContain "\tat "
        }

        test("validate-expressions finds nothing to check in a UI model and does not crash") {
            val (status, output) = run(listOf("validate-expressions", script))
            output shouldNotContain "\tat "
            status shouldBe 0
        }

        test("transform and sandbox validate do not treat a UI model as a state machine or BPMN model") {
            val (tStatus, tOutput) =
                run(
                    listOf("transform", script, "--transformer", "bpmn-to-uml-activity", "--output", outDir.absolutePath),
                )
            tStatus shouldBe ExitCodes.SCRIPT_ERROR
            tOutput shouldNotContain "\tat "
            val (sStatus, sOutput) = run(listOf("sandbox", "validate", script))
            sStatus shouldBe ExitCodes.SCRIPT_ERROR
            sOutput shouldContain "kuml validate"
        }

        test("the workspace OKF mapper and LaTeX service know the ui kind") {
            val value = (KumlScriptHost.eval(file = File(script)) as ResultWithDiagnostics.Success).value.returnValue
            val extracted = DiagramExtractor.extractAny(returnValue = value, input = File(script))
            (extracted is ExtractedDiagram.Ui) shouldBe true
            LatexExportService.unsupportedReason(extracted) shouldContain "no LaTeX export"
            LatexExportService.familyOf(extracted) shouldBe null
            // no notes, no layout anchors: the shared findings service stays silent for UI models
            ValidationService.findingsOf(extracted).shouldBeEmpty()
        }
    })
