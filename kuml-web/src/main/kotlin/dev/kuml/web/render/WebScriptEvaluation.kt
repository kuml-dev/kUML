package dev.kuml.web.render

import dev.kuml.core.script.EvaluatedScript
import dev.kuml.core.script.ExtractedDiagram
import dev.kuml.core.script.FailureKind
import dev.kuml.core.script.ScriptEvaluationException
import dev.kuml.core.script.ScriptEvaluator
import dev.kuml.core.script.ScriptEvaluators
import dev.kuml.core.script.ScriptSecurityException

/**
 * The single seam through which the web server turns untrusted script text into a model.
 *
 * Scripts never run in the server JVM: the evaluator is the sandboxed worker pool (child JVM, heap cap,
 * timeout, OS cage, classloader allowlist), selected from the same `KUML_MCP_SANDBOX_*` variables as the
 * MCP server. `KUML_MCP_SANDBOX_MODE=in-process` is an explicit operator opt-out.
 */
internal object WebScriptEvaluation {
    /** Resolved lazily from the environment; the pool registers its own shutdown hook. */
    val default: ScriptEvaluator by lazy { ScriptEvaluators.forCurrentConfig() }

    /**
     * Evaluates [script] and returns the extracted diagram.
     *
     * @throws ScriptSecurityException when the guard rejects the script
     * @throws ScriptEvaluationException on any other (already sanitised) failure
     */
    fun extract(
        evaluator: ScriptEvaluator,
        script: String,
        fileName: String = "inline.kuml.kts",
    ): ExtractedDiagram =
        when (val result = evaluator.evaluate(source = script, fileName = fileName)) {
            is EvaluatedScript.Success -> result.diagram
            is EvaluatedScript.Failure ->
                when (result.kind) {
                    FailureKind.GUARD -> throw ScriptSecurityException(result.message)
                    FailureKind.TIMEOUT -> throw ScriptEvaluationException(message = "Script evaluation timed out")
                    FailureKind.SANDBOX -> throw ScriptEvaluationException(message = "Script sandbox unavailable")
                    FailureKind.EVALUATION -> throw ScriptEvaluationException(message = result.message)
                }
        }
}
