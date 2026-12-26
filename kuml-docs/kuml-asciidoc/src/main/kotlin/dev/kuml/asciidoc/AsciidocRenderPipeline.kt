package dev.kuml.asciidoc

import dev.kuml.core.script.DiagramExtractor
import dev.kuml.core.script.ExtractedDiagram
import dev.kuml.core.script.KumlScriptHost
import dev.kuml.core.script.ScriptEvaluationException
import dev.kuml.erm.constraint.ErmConstraintChecker
import dev.kuml.erm.constraint.ViolationSeverity
import dev.kuml.io.svg.ui.UiRenderSelection
import dev.kuml.io.svg.ui.UiRendering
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
 * The layout and drawing of every diagram family (UML, C4, SysML 2, BPMN, Blueprint, ERM, UI) is done by
 * [ExtractedDiagramRenderer], so a block looks like the output of `kuml render` (including `layout { }`). Two
 * differences on purpose: Blueprint diagrams keep the theme, and ERM diagrams with structural errors are drawn
 * anyway (the errors go to stderr).
 *
 * Theme resolution: defaults to `kuml`, like `kuml render`, but a per-block `theme="..."` AsciiDoc attribute can
 * select any theme registered in [ThemeRegistry] — see [AsciidocProcessor].
 */
internal object AsciidocRenderPipeline {
    private const val DEFAULT_THEME_NAME = "kuml"

    /** Only used for SVG, which has no pixel width. */
    private const val DEFAULT_WIDTH_PX = 1024

    /** Resolves a theme by name from [ThemeRegistry], using `kuml` (the default of `kuml render`) when `null`. */
    internal fun resolveTheme(themeName: String?): KumlTheme {
        ExtractedDiagramRenderer.ensureRegistries()
        val name = themeName ?: DEFAULT_THEME_NAME
        return ThemeRegistry.get(name)
            ?: throw ScriptEvaluationException(
                message = "Unknown theme: '$name'. Registered themes: ${ThemeRegistry.names()}",
            )
    }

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
        return DiagramExtractor.extractAny(returnValue = success.value.returnValue, input = File(virtualName))
    }

    /**
     * The `screen`, `variant` and `text-scale` block attributes as a selection. They only make sense for UI
     * wireframes, so they are refused loudly for every other diagram type, and a `theme` other than `wireframe`
     * is refused for wireframes.
     */
    internal fun uiSelectionOf(
        block: AsciidocKumlBlock,
        extracted: ExtractedDiagram,
    ): UiRenderSelection {
        val given = block.screen != null || block.variant != null || block.textScale != null
        if (extracted !is ExtractedDiagram.Ui) {
            if (given) throw ScriptEvaluationException(message = "The attributes screen, variant and text-scale apply to UI diagrams only")
            return UiRenderSelection()
        }
        val theme = block.theme
        if (theme != null && theme != "wireframe") {
            throw ScriptEvaluationException(
                message = "UI diagrams support theme 'wireframe' only, got '${UiRendering.sanitize(text = theme, max = 40)}'",
            )
        }
        val scale =
            block.textScale?.let {
                it.toIntOrNull() ?: throw ScriptEvaluationException(
                    message = "The attribute text-scale must be a whole number between 50 and 400, got '${UiRendering.sanitize(
                        text = it,
                        max = 40,
                    )}'",
                )
            } ?: 100
        return UiRenderSelection(screenId = block.screen, variantName = block.variant, textScalePercent = scale)
    }

    internal fun renderSvg(
        extracted: ExtractedDiagram,
        theme: KumlTheme = resolveTheme(null),
        uiSelection: UiRenderSelection = UiRenderSelection(),
    ): String {
        val output =
            render(
                extracted = extracted,
                format = RenderFormat.SVG,
                widthPx = DEFAULT_WIDTH_PX,
                theme = theme,
                uiSelection = uiSelection,
            )
        return (output as RenderOutput.Svg).svg
    }

    internal fun renderPng(
        extracted: ExtractedDiagram,
        widthPx: Int,
        theme: KumlTheme = resolveTheme(null),
        uiSelection: UiRenderSelection = UiRenderSelection(),
    ): ByteArray {
        val output =
            render(extracted = extracted, format = RenderFormat.PNG, widthPx = widthPx, theme = theme, uiSelection = uiSelection)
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
        uiSelection: UiRenderSelection,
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
                            ui = uiSelection,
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
