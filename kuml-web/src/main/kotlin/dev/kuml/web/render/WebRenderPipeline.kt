package dev.kuml.web.render

import dev.kuml.core.script.ExtractedDiagram
import dev.kuml.core.script.ScriptEvaluationException
import dev.kuml.core.script.ScriptEvaluator
import dev.kuml.io.svg.ui.UiCatalog
import dev.kuml.io.svg.ui.UiCatalogEntry
import dev.kuml.io.svg.ui.UiRendering
import dev.kuml.render.ExtractedDiagramRenderer
import dev.kuml.render.RenderFormat
import dev.kuml.render.RenderOutput
import dev.kuml.render.RenderRequest
import dev.kuml.render.RenderUnsupportedException
import dev.kuml.renderer.theme.core.KumlTheme
import dev.kuml.renderer.theme.core.ThemeRegistry
import dev.kuml.web.api.GridGeometry
import dev.kuml.web.api.NodeBox
import java.util.Base64

/**
 * Result type for [WebRenderPipeline.render].
 */
internal sealed class WebRenderResult {
    data class Svg(
        val svg: String,
        val durationMs: Long,
        // V3.2 Wave 2 — drag-and-drop node geometry, extracted from the same
        // LayoutResult the SVG was rendered from. Only populated in renderUml;
        // every other diagram-type branch keeps the defaults (no per-node hit
        // targets outside UML class diagrams yet).
        val nodes: List<NodeBox> = emptyList(),
        val grid: GridGeometry? = null,
        // Nacharbeit 128 — whether the same diagram has LaTeX output; set centrally in render() so the UI can
        // disable the LaTeX download up front. `null` = not determined (callers outside render()).
        val latexSupported: Boolean? = null,
        val latexUnsupportedReason: String? = null,
        // ADR-0019 1d-3a — hints of the UI wireframe renderer (what is not shown, warnings); empty for other diagrams.
        val notes: List<String> = emptyList(),
        // UI wireframes only: the views of the model and the shown one.
        val ui: WebUiView? = null,
    ) : WebRenderResult()

    data class Png(
        val pngBytes: ByteArray,
        val durationMs: Long,
        val ui: WebUiView? = null,
    ) : WebRenderResult()

    data class Latex(
        val tex: String,
        val durationMs: Long,
    ) : WebRenderResult()

    data class Error(
        val message: String,
    ) : WebRenderResult()
}

/** The views of a UI model, the shown one (`null` only for a model without screens) and the layout warnings. */
internal data class WebUiView(
    val catalog: UiCatalog,
    val shown: UiCatalogEntry?,
    val warnings: List<String>,
)

/**
 * Orchestrates the kUML render pipeline for the web server.
 *
 * Thin adapter over [ExtractedDiagramRenderer] (module `kuml-render-extracted`, shared with the MCP server):
 * evaluates the script, resolves the theme, times the call and maps the result to the web API types.
 *
 * Engine and theme registries must be initialised before the first call via
 * [EngineRegistration.ensure].
 */
internal object WebRenderPipeline {
    // ELK is the default engine for all diagram types.
    // Grid layout is available via the layoutOverride = "grid" parameter (opt-in, experimental).

    /**
     * Evaluates [script] and renders to the requested [format] ("svg" or "png").
     *
     * @param script kUML script source code
     * @param format "svg" or "png"
     * @param themeName optional theme name; falls back to "kuml"
     * @param layoutOverride optional engine override: "grid", "elk", or null/"auto"
     * @param widthPx PNG width in pixels (ignored for SVG)
     * @param watermark When `true`, render the opt-in "Powered by kUML" visible watermark
     *   (off by default). No effect on Blueprint output — see [renderBlueprint].
     */
    fun render(
        script: String,
        format: String,
        themeName: String?,
        layoutOverride: String?,
        widthPx: Int = 1024,
        standaloneTex: Boolean = false,
        notation: String? = null,
        watermark: Boolean = false,
        uiArtefact: String? = null,
        evaluator: ScriptEvaluator = WebScriptEvaluation.default,
    ): WebRenderResult {
        val startMs = System.currentTimeMillis()
        return try {
            val extracted = WebScriptEvaluation.extract(evaluator = evaluator, script = script)

            val resolvedThemeName = themeName ?: "kuml"
            val theme: KumlTheme =
                ThemeRegistry.get(resolvedThemeName)
                    ?: return WebRenderResult.Error(
                        "Unknown theme: '$resolvedThemeName'. Available: ${ThemeRegistry.names()}",
                    )
            val renderFormat =
                RenderFormat.parse(format)
                    ?: return WebRenderResult.Error(
                        if (extracted is ExtractedDiagram.Ui) {
                            "UI diagrams support svg and png, not $format"
                        } else {
                            "Unsupported format: $format. Use 'svg', 'png', or 'latex'."
                        },
                    )
            val durationMs = System.currentTimeMillis() - startMs
            var view: WebUiView? = null
            val output =
                try {
                    val request =
                        RenderRequest(
                            theme = theme,
                            format = renderFormat,
                            widthPx = widthPx,
                            layoutOverride = layoutOverride,
                            notation = notation,
                            standaloneTex = standaloneTex,
                            watermark = watermark,
                        )
                    if (extracted is ExtractedDiagram.Ui && renderFormat != RenderFormat.LATEX) {
                        val result =
                            ExtractedDiagramRenderer.renderUiView(extracted = extracted, wantedKey = uiArtefact, request = request)
                        view = WebUiView(catalog = result.catalog, shown = result.shown, warnings = result.output.notes)
                        result.output
                    } else {
                        ExtractedDiagramRenderer.render(extracted = extracted, request = request)
                    }
                } catch (e: RenderUnsupportedException) {
                    return WebRenderResult.Error(
                        if (extracted is ExtractedDiagram.Ui && renderFormat == RenderFormat.LATEX) {
                            "UI diagrams support svg and png, not $format"
                        } else {
                            e.message ?: "Unsupported format: $format"
                        },
                    )
                }
            when (output) {
                is RenderOutput.Svg -> {
                    val geometry =
                        output.layoutResult?.let { layout ->
                            (extracted as? ExtractedDiagram.Uml)?.let {
                                NodeGeometryExtractor.extract(diagramType = it.diagram.type, layoutResult = layout)
                            }
                        }
                    val notes =
                        buildList {
                            // UI: what else there is is shown by the view list, the warnings travel on their own.
                            if (view == null) addAll(output.notes)
                            if (extracted is ExtractedDiagram.Ui && themeName != null && themeName != "kuml" && themeName != "wireframe") {
                                add(
                                    "Theme '${UiRendering.sanitize(
                                        text = themeName,
                                        max = 40,
                                    )}' does not apply to UI diagrams; using wireframe",
                                )
                            }
                        }
                    val reason = ExtractedDiagramRenderer.latexUnsupportedReason(extracted = extracted, notation = notation)
                    WebRenderResult.Svg(
                        svg = output.svg,
                        durationMs = durationMs,
                        nodes = geometry?.nodes ?: emptyList(),
                        grid = geometry?.grid,
                        latexSupported = reason == null,
                        latexUnsupportedReason = reason,
                        notes = notes,
                        ui = view,
                    )
                }
                is RenderOutput.Png -> WebRenderResult.Png(pngBytes = output.bytes, durationMs = durationMs, ui = view)
                is RenderOutput.Latex -> WebRenderResult.Latex(tex = output.tex, durationMs = durationMs)
            }
        } catch (e: ScriptEvaluationException) {
            WebRenderResult.Error(e.message ?: "Script error")
        } catch (e: Exception) {
            WebRenderResult.Error(e.message ?: "Unexpected error")
        }
    }
}

/** Helper to base64-encode PNG bytes for JSON transport. */
internal fun ByteArray.toBase64(): String = Base64.getEncoder().encodeToString(this)
