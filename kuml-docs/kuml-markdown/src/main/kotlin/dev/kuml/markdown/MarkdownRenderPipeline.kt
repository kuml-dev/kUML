package dev.kuml.markdown

import dev.kuml.core.script.DiagramExtractor
import dev.kuml.core.script.ExtractedDiagram
import dev.kuml.core.script.KumlScriptHost
import dev.kuml.core.script.ScriptEvaluationException
import dev.kuml.erm.constraint.ErmConstraintChecker
import dev.kuml.erm.constraint.ViolationSeverity
import dev.kuml.render.ExtractedDiagramRenderer
import dev.kuml.render.RenderFormat
import dev.kuml.render.RenderOutput
import dev.kuml.render.RenderRequest
import dev.kuml.render.RenderUnsupportedException
import dev.kuml.render.diagnosticLines
import dev.kuml.renderer.theme.core.KumlTheme
import dev.kuml.renderer.theme.core.ThemeRegistry
import java.io.File
import kotlin.script.experimental.api.ResultWithDiagnostics
import kotlin.script.experimental.api.ScriptDiagnostic

/**
 * Internal glue: evaluate a kUML script string and render it to SVG or PNG bytes.
 *
 * The layout and drawing of every diagram family is done by [ExtractedDiagramRenderer], so a block looks like the
 * output of `kuml render` (including `layout { }`). On purpose different: Blueprint diagrams keep the theme, ERM
 * diagrams with structural errors are drawn anyway (the errors go to stderr). UI wireframes show their first screen
 * and ignore the theme.
 */
internal object MarkdownRenderPipeline {
    private const val DEFAULT_THEME_NAME = "kuml"

    /** Only used for SVG, which has no pixel width. */
    private const val DEFAULT_WIDTH_PX = 1024

    /** Theme by name; `null` = `kuml`, the default of `kuml render`. */
    internal fun resolveTheme(themeName: String?): KumlTheme {
        ExtractedDiagramRenderer.ensureRegistries()
        val name = themeName ?: DEFAULT_THEME_NAME
        return ThemeRegistry.get(name)
            ?: throw ScriptEvaluationException(message = "Unknown theme: '$name'. Registered themes: ${ThemeRegistry.names()}")
    }

    /** Evaluate [source] and return the extracted diagram of any family. */
    internal fun evaluate(
        source: String,
        virtualName: String,
    ): ExtractedDiagram {
        val evalResult = KumlScriptHost.eval(code = source, fileName = virtualName)
        val errors = evalResult.reports.filter { it.severity == ScriptDiagnostic.Severity.ERROR }
        if (errors.isNotEmpty() || evalResult is ResultWithDiagnostics.Failure) {
            val message = errors.joinToString("\n") { it.message }
            throw ScriptEvaluationException(message = "Script evaluation failed in '$virtualName':\n$message")
        }
        val success =
            evalResult as? ResultWithDiagnostics.Success
                ?: throw ScriptEvaluationException(message = "Script '$virtualName' produced no result")
        // DiagramExtractor takes a File only for error messages; use a stub file.
        return DiagramExtractor.extractAny(returnValue = success.value.returnValue, input = File(virtualName))
    }

    /** Render [diagram] to a self-contained SVG string. */
    internal fun renderSvg(
        diagram: ExtractedDiagram,
        theme: KumlTheme = resolveTheme(null),
    ): String {
        val output = render(extracted = diagram, format = RenderFormat.SVG, widthPx = DEFAULT_WIDTH_PX, theme = theme)
        return (output as RenderOutput.Svg).svg
    }

    /** Render [diagram] to PNG bytes at [widthPx]. */
    internal fun renderPng(
        diagram: ExtractedDiagram,
        widthPx: Int,
        theme: KumlTheme = resolveTheme(null),
    ): ByteArray {
        val output = render(extracted = diagram, format = RenderFormat.PNG, widthPx = widthPx, theme = theme)
        return (output as RenderOutput.Png).bytes
    }

    /**
     * ERM constraint violations, UI notes and warnings and `layout { }` findings go to stderr. Anything that cannot be
     * rendered raises a [ScriptEvaluationException].
     */
    private fun render(
        extracted: ExtractedDiagram,
        format: RenderFormat,
        widthPx: Int,
        theme: KumlTheme,
    ): RenderOutput {
        if (extracted is ExtractedDiagram.Erm) reportErmViolations(extracted = extracted)
        val output =
            try {
                ExtractedDiagramRenderer.render(
                    extracted = extracted,
                    request =
                        RenderRequest(
                            theme = theme,
                            format = format,
                            widthPx = widthPx,
                            blockOnErmErrors = false,
                            themeBlueprint = true,
                        ),
                )
            } catch (e: RenderUnsupportedException) {
                throw ScriptEvaluationException(message = e.message ?: "Rendering failed", cause = e)
            } catch (e: IllegalArgumentException) {
                if (extracted !is ExtractedDiagram.Erm) throw e
                throw ScriptEvaluationException(message = e.message ?: "ERM rendering failed", cause = e)
            }
        output.diagnosticLines().forEach { System.err.println(it) }
        return output
    }

    /** Violations are printed but never block the render, like `kuml render`. */
    private fun reportErmViolations(extracted: ExtractedDiagram.Erm) {
        ErmConstraintChecker().check(extracted.model).forEach { violation ->
            val prefix = if (violation.severity == ViolationSeverity.ERROR) "ERM ERROR" else "ERM WARNING"
            System.err.println("[$prefix] ${violation.elementId ?: "model"}: ${violation.message}")
        }
    }
}
