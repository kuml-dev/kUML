package dev.kuml.markdown

import dev.kuml.core.model.KumlDiagram
import dev.kuml.core.script.DiagramExtractor
import dev.kuml.core.script.KumlScriptHost
import dev.kuml.core.script.ScriptEvaluationException
import dev.kuml.io.png.KumlPngRenderer
import dev.kuml.io.png.PngRenderOptions
import dev.kuml.io.svg.KumlSvgRenderer
import dev.kuml.layout.LayoutEngineRegistry
import dev.kuml.layout.LayoutResult
import dev.kuml.layout.bridge.DiagramLayoutSetup
import dev.kuml.layout.elk.ElkLayoutEngineProvider
import dev.kuml.layout.grid.GridLayoutEngineProvider
import dev.kuml.renderer.theme.core.KumlTheme
import dev.kuml.renderer.theme.core.ThemeRegistry
import java.io.File
import kotlin.script.experimental.api.ResultWithDiagnostics
import kotlin.script.experimental.api.ScriptDiagnostic

/**
 * Internal glue: evaluate a kUML script string and render to SVG/PNG bytes.
 *
 * Mirrors the CLI's `RenderPipeline` but operates on in-memory script source
 * instead of a `.kuml.kts` file.
 */
internal object MarkdownRenderPipeline {
    private const val DEFAULT_THEME_NAME = "kuml"

    /** Theme by name; `null` = `kuml`, the default of `kuml render`. */
    internal fun resolveTheme(themeName: String?): KumlTheme {
        if (ThemeRegistry.names().isEmpty()) ThemeRegistry.loadFromClasspath()
        val name = themeName ?: DEFAULT_THEME_NAME
        return ThemeRegistry.get(name)
            ?: throw ScriptEvaluationException(message = "Unknown theme: '$name'. Registered themes: ${ThemeRegistry.names()}")
    }

    /** The layout of [diagram], derived like `kuml render` does it. */
    internal fun layoutOf(diagram: KumlDiagram): LayoutResult {
        if (LayoutEngineRegistry.ids().isEmpty()) {
            LayoutEngineRegistry.register(ElkLayoutEngineProvider())
            LayoutEngineRegistry.register(GridLayoutEngineProvider())
        }
        return DiagramLayoutSetup.derive(diagram = diagram).layout(diagram = diagram).result
    }

    /** Evaluate [source] and return the extracted [KumlDiagram]. */
    internal fun evaluate(
        source: String,
        virtualName: String,
    ): KumlDiagram {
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
        return DiagramExtractor.extract(returnValue = success.value.returnValue, input = File(virtualName))
    }

    /** Render [diagram] to a self-contained SVG string. */
    internal fun renderSvg(
        diagram: KumlDiagram,
        theme: KumlTheme = resolveTheme(null),
    ): String = KumlSvgRenderer.toSvg(diagram = diagram, layoutResult = layoutOf(diagram = diagram), theme = theme)

    /** Render [diagram] to PNG bytes at [widthPx]. */
    internal fun renderPng(
        diagram: KumlDiagram,
        widthPx: Int,
        theme: KumlTheme = resolveTheme(null),
    ): ByteArray =
        KumlPngRenderer.toPng(
            diagram = diagram,
            layoutResult = layoutOf(diagram = diagram),
            theme = theme,
            options = PngRenderOptions(widthPx = widthPx),
        )
}
