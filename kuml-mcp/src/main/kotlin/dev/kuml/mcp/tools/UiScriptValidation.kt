package dev.kuml.mcp.tools

import dev.kuml.core.ocl.KumlValidationResult
import dev.kuml.core.ocl.KumlViolation
import dev.kuml.io.svg.ui.validate.UiRenderValidator
import dev.kuml.ui.UiModel
import dev.kuml.ui.validate.DiagnosticLevel
import dev.kuml.ui.validate.UiDiagnostic

/**
 * UI wireframe validation shared by `kuml.validate` and the UI authoring benchmark (ADR-0019 wave 2a):
 * one code path, so a benchmark rate equals what an MCP client sees.
 *
 * The model, layout and theme rules of `UiRenderValidator` run; errors and warnings become violations
 * (hints are left out, like `kuml validate` without `--verbose`); only errors make the result invalid.
 * A validation that cannot complete is reported as an error, never as valid.
 * Duplicated from `kuml-cli` on purpose: this module does not depend on the CLI.
 */
internal object UiScriptValidation {
    private const val UI_TEXT_MAX = 500

    internal fun validate(model: UiModel): KumlValidationResult {
        val diagnostics =
            try {
                UiRenderValidator.validateAll(model = model)
            } catch (e: Exception) {
                listOf(uiInternalFailure(e))
            } catch (e: StackOverflowError) {
                listOf(uiInternalFailure(e))
            }
        val shown = diagnostics.filter { it.level != DiagnosticLevel.Hint }
        val violations =
            shown.map { d ->
                val anchor = sanitizeUiText(d.elementId ?: d.screenId ?: model.name)
                KumlViolation(
                    constraintId = sanitizeUiText(d.ruleId),
                    constraintName = if (d.level == DiagnosticLevel.Warning) "ui-warning" else "ui-error",
                    classifierId = anchor,
                    classifierName = anchor,
                    oclExpression = "",
                    message = sanitizeUiText(d.message),
                )
            }
        return KumlValidationResult(valid = shown.none { it.level == DiagnosticLevel.Error }, violations = violations)
    }

    private fun uiInternalFailure(cause: Throwable): UiDiagnostic =
        UiDiagnostic(
            ruleId = "UI-INTERNAL",
            level = DiagnosticLevel.Error,
            message = "UI validation could not complete: ${cause::class.simpleName}",
            screenId = null,
            elementId = null,
            variant = null,
        )

    /** Control and bidirectional-control characters removed, line breaks as spaces, cut to 500 characters. */
    internal fun sanitizeUiText(text: String): String {
        val max = UI_TEXT_MAX
        val cleaned = StringBuilder()
        for (c in text.take(max * 2 + 1)) {
            val code = c.code
            when {
                c == '\n' || c == '\r' || c == '\t' -> cleaned.append(' ')
                code < 0x20 || code == 0x7f || code in 0x80..0x9f -> Unit
                code == 0x061c || code == 0x200e || code == 0x200f || code in 0x202a..0x202e || code in 0x2066..0x2069 -> Unit
                else -> cleaned.append(c)
            }
        }
        return if (cleaned.length > max || text.length > max * 2 + 1) cleaned.take(max).toString() + "..." else cleaned.toString()
    }
}
