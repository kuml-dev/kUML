package dev.kuml.mcp.uibench

import dev.kuml.core.script.EvaluatedScript
import dev.kuml.core.script.ExtractedDiagram
import dev.kuml.mcp.McpScriptEvaluator
import dev.kuml.mcp.tools.UiScriptValidation

/** Checks one generated script. Implementations must never report a script as passed when the check did not complete. */
internal fun interface ScriptChecker {
    fun check(script: String): ScriptCheck
}

/**
 * The production checker: the sandboxed evaluator of the MCP server plus [UiScriptValidation], the code `kuml.validate`
 * runs for UI scripts. A rate computed with it equals what an MCP client sees.
 */
internal object McpScriptChecker : ScriptChecker {
    override fun check(script: String): ScriptCheck =
        try {
            when (val evaluated = McpScriptEvaluator.evaluate(script = script, fileName = "uibench.kuml.kts")) {
                is EvaluatedScript.Failure -> ScriptCheck.CompileFailure(message = SecretRedactor.safe(text = evaluated.message))
                is EvaluatedScript.Success -> checkDiagram(evaluated.diagram)
            }
        } catch (e: Exception) {
            ScriptCheck.CheckerError(exceptionClass = e::class.simpleName ?: "Exception")
        }

    private fun checkDiagram(diagram: ExtractedDiagram): ScriptCheck {
        if (diagram !is ExtractedDiagram.Ui) return ScriptCheck.WrongDiagramKind(actual = diagram::class.simpleName ?: "Unknown")
        val result = UiScriptValidation.validate(model = diagram.model)
        val findings =
            result.violations.map {
                Finding(
                    ruleId = it.constraintId,
                    message = it.message,
                    anchor = it.classifierId,
                    isError = it.constraintName != "ui-warning",
                )
            }
        return if (result.valid) {
            ScriptCheck.Passed(warnings = findings)
        } else {
            ScriptCheck.ValidationFailure(findings = findings.sortedByDescending { it.isError })
        }
    }
}
