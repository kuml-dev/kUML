package dev.kuml.cli

import com.github.ajalt.clikt.core.CliktCommand
import com.github.ajalt.clikt.core.Context
import com.github.ajalt.clikt.core.ProgramResult
import com.github.ajalt.clikt.parameters.arguments.argument
import com.github.ajalt.clikt.parameters.options.default
import com.github.ajalt.clikt.parameters.options.option
import com.github.ajalt.clikt.parameters.types.choice
import com.github.ajalt.clikt.parameters.types.file
import dev.kuml.core.script.DiagramExtractor
import dev.kuml.core.script.ExtractedDiagram
import dev.kuml.core.script.KumlScriptHost
import dev.kuml.core.script.ScriptEvaluationException
import dev.kuml.traceability.JsonMatrixRenderer
import dev.kuml.traceability.MarkdownMatrixRenderer
import dev.kuml.traceability.TraceabilityLimitException
import dev.kuml.traceability.TraceabilityMatrixBuilder
import java.io.File
import java.io.IOException
import kotlin.script.experimental.api.ResultValue
import kotlin.script.experimental.api.ResultWithDiagnostics
import kotlin.script.experimental.api.ScriptDiagnostic

private const val FORMAT_MARKDOWN = "markdown"
private const val FORMAT_JSON = "json"

/**
 * `kuml matrix` — requirement traceability matrix of a SysML 2 model.
 *
 * It is a report, not a validation: problems found in the model do not change the exit code.
 *
 * Exit codes: 0 success, 3 script error / no SysML 2 model / limit exceeded, 4 I/O error.
 *
 * @param workingDir base of `--report-file`.
 */
internal class MatrixCommand(
    private val workingDir: File = File("").absoluteFile,
) : CliktCommand(name = "matrix") {
    private val input by argument(help = "Path to *.kuml.kts script")
        .file(mustExist = true, canBeDir = false)

    private val outputFormat by option("-o", "--output", "--format", help = "Output format")
        .choice(FORMAT_MARKDOWN, FORMAT_JSON)
        .default(FORMAT_MARKDOWN)

    private val reportFile by option("--report-file", help = "Write the matrix to this file instead of stdout.")

    override fun help(context: Context): String =
        "Requirement traceability matrix of a SysML 2 model (Markdown or JSON). Reads one model, the one the " +
            "script returns, which needs at least one diagram. \"Evidence linked\" is not a test result."

    override fun run() {
        val raw = reportFile
        val target = raw?.let { ReportFile.resolve(raw = it, input = input, workingDir = workingDir) }

        val bytes =
            try {
                input.readBytes()
            } catch (e: IOException) {
                fail(message = "Cannot read '${input.name}': ${e.javaClass.simpleName}", exitCode = ExitCodes.IO_ERROR)
            }

        // A println in the script (or a library) would corrupt the report: stdout goes to stderr while evaluating.
        val stdout = System.out
        System.setOut(System.err)
        val document =
            try {
                document(sha256 = TraceabilityMatrixBuilder.sha256Hex(bytes))
            } finally {
                System.setOut(stdout)
            }

        if (target == null) {
            echo(document)
            return
        }
        try {
            ReportFile.write(target = target, raw = raw.orEmpty(), document = document)
        } catch (e: IOException) {
            fail(message = e.message.orEmpty(), exitCode = ExitCodes.IO_ERROR)
        }
        echo("Report written to ${target.display}", err = true)
    }

    private fun document(sha256: String): String {
        val evalResult = KumlScriptHost.eval(file = input)
        val errors = evalResult.reports.filter { it.severity == ScriptDiagnostic.Severity.ERROR }
        val success = evalResult as? ResultWithDiagnostics.Success
        if (errors.isNotEmpty() || success == null) {
            fail(message = "Script error:\n" + errors.joinToString("\n") { it.message }, exitCode = ExitCodes.SCRIPT_ERROR)
        }
        val returnValue = success.value.returnValue
        val extracted =
            try {
                DiagramExtractor.extractAny(returnValue = returnValue, input = input)
            } catch (e: ScriptEvaluationException) {
                // A script that threw has its own message; the diagram note would point the wrong way.
                val note =
                    if (returnValue is ResultValue.Error) {
                        ""
                    } else {
                        "\nNote: a requirements model needs at least one diagram (reqDiagram)."
                    }
                fail(message = "${e.message}$note", exitCode = ExitCodes.SCRIPT_ERROR)
            }
        if (extracted !is ExtractedDiagram.Sysml2) {
            fail(message = "kuml matrix needs a SysML 2 model; requirements exist only there.", exitCode = ExitCodes.SCRIPT_ERROR)
        }
        if (DiagramExtractor.countRenderableDiagrams(returnValue) > extracted.model.diagrams.size) {
            echo("Warning: the script declares more than one model; only the one the script returns is read.", err = true)
        }
        return try {
            val report = TraceabilityMatrixBuilder.build(model = extracted.model, sha256 = sha256, fileName = input.name)
            if (outputFormat == FORMAT_JSON) JsonMatrixRenderer.render(report) else MarkdownMatrixRenderer.render(report)
        } catch (e: TraceabilityLimitException) {
            fail(message = e.message.orEmpty(), exitCode = ExitCodes.SCRIPT_ERROR)
        }
    }

    private fun fail(
        message: String,
        exitCode: Int,
    ): Nothing {
        echo("Error: $message", err = true)
        throw ProgramResult(exitCode)
    }
}
