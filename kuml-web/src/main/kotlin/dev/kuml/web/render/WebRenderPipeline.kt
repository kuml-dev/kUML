package dev.kuml.web.render

import dev.kuml.bpmn.model.ChoreographyDiagram
import dev.kuml.bpmn.model.CollaborationDiagram
import dev.kuml.bpmn.model.ConversationDiagram
import dev.kuml.bpmn.model.ProcessDiagram
import dev.kuml.core.model.DiagramType
import dev.kuml.core.model.KumlDiagram
import dev.kuml.core.script.DiagramExtractor
import dev.kuml.core.script.ExtractedDiagram
import dev.kuml.core.script.KumlScriptGuard
import dev.kuml.core.script.KumlScriptHost
import dev.kuml.core.script.ScriptEvaluationException
import dev.kuml.erm.constraint.ErmConstraintChecker
import dev.kuml.erm.constraint.ViolationSeverity
import dev.kuml.erm.model.ErmNotation
import dev.kuml.io.latex.KumlLatexRenderer
import dev.kuml.io.latex.LatexExportSupport
import dev.kuml.io.latex.LatexRenderOptions
import dev.kuml.io.png.KumlPngRenderer
import dev.kuml.io.png.PngRenderOptions
import dev.kuml.io.svg.KumlSvgRenderer
import dev.kuml.io.svg.SvgRenderOptions
import dev.kuml.io.svg.ui.UiRenderException
import dev.kuml.io.svg.ui.UiRendering
import dev.kuml.layout.LayoutEngineRegistry
import dev.kuml.layout.LayoutHints
import dev.kuml.layout.LayoutResult
import dev.kuml.layout.bridge.C4ContentSizeProvider
import dev.kuml.layout.bridge.C4LayoutBridge
import dev.kuml.layout.bridge.DiagramLayoutSetup
import dev.kuml.layout.bridge.Sysml2LayoutBridge
import dev.kuml.layout.bridge.bpmn.BpmnContentSizeProvider
import dev.kuml.layout.bridge.bpmn.BpmnLayoutBridge
import dev.kuml.layout.bridge.bpmn.ChoreographyGridLayout
import dev.kuml.layout.bridge.erm.ErmChenLayoutBridge
import dev.kuml.layout.bridge.erm.ErmChenSizeProvider
import dev.kuml.layout.bridge.erm.ErmContentSizeProvider
import dev.kuml.layout.bridge.erm.ErmIdef1xLayoutBridge
import dev.kuml.layout.bridge.erm.ErmLayoutBridge
import dev.kuml.layout.bridge.layoutHintsFor
import dev.kuml.layout.bridge.withNoteRooms
import dev.kuml.renderer.theme.core.KumlTheme
import dev.kuml.renderer.theme.core.ThemeRegistry
import dev.kuml.sysml2.ActDiagram
import dev.kuml.sysml2.BdDiagram
import dev.kuml.sysml2.IbdDiagram
import dev.kuml.sysml2.ParDiagram
import dev.kuml.sysml2.ReqDiagram
import dev.kuml.sysml2.SeqDiagram
import dev.kuml.sysml2.StmDiagram
import dev.kuml.sysml2.Sysml2Model
import dev.kuml.sysml2.UcDiagram
import dev.kuml.ui.validate.DiagnosticLevel
import dev.kuml.web.api.GridGeometry
import dev.kuml.web.api.NodeBox
import java.util.Base64
import kotlin.script.experimental.api.ResultWithDiagnostics
import kotlin.script.experimental.api.ScriptDiagnostic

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
    ) : WebRenderResult()

    data class Png(
        val pngBytes: ByteArray,
        val durationMs: Long,
    ) : WebRenderResult()

    data class Latex(
        val tex: String,
        val durationMs: Long,
    ) : WebRenderResult()

    data class Error(
        val message: String,
    ) : WebRenderResult()
}

/**
 * Orchestrates the kUML render pipeline for the web server.
 *
 * Identical logic to [dev.kuml.cli.RenderPipeline] but returns String/ByteArray
 * instead of writing to a file.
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
    ): WebRenderResult {
        val startMs = System.currentTimeMillis()
        return try {
            KumlScriptGuard.validate(script)
            val evalResult = KumlScriptHost.eval(code = script)
            val errors = evalResult.reports.filter { it.severity == ScriptDiagnostic.Severity.ERROR }
            if (errors.isNotEmpty() || evalResult is ResultWithDiagnostics.Failure) {
                val msg = errors.joinToString("\n") { it.message }
                return WebRenderResult.Error(msg.ifBlank { "Script evaluation failed" })
            }
            val successResult =
                evalResult as? ResultWithDiagnostics.Success
                    ?: return WebRenderResult.Error("Script evaluation did not produce a result")

            val extracted =
                DiagramExtractor.extractAny(
                    returnValue = successResult.value.returnValue,
                    input = java.io.File("inline.kuml.kts"),
                )

            val resolvedThemeName = themeName ?: "kuml"
            val theme: KumlTheme =
                ThemeRegistry.get(resolvedThemeName)
                    ?: return WebRenderResult.Error(
                        "Unknown theme: '$resolvedThemeName'. Available: ${ThemeRegistry.names()}",
                    )

            val durationMs = System.currentTimeMillis() - startMs
            val result =
                when (extracted) {
                    is ExtractedDiagram.Uml ->
                        renderUml(
                            extracted = extracted,
                            format = format,
                            theme = theme,
                            layoutOverride = layoutOverride,
                            widthPx = widthPx,
                            durationMs = durationMs,
                            standaloneTex = standaloneTex,
                            watermark = watermark,
                        )
                    is ExtractedDiagram.C4 ->
                        renderC4(
                            extracted = extracted,
                            format = format,
                            theme = theme,
                            widthPx = widthPx,
                            durationMs = durationMs,
                            standaloneTex = standaloneTex,
                            watermark = watermark,
                        )
                    is ExtractedDiagram.Sysml2 ->
                        renderSysml2(
                            extracted = extracted,
                            format = format,
                            theme = theme,
                            widthPx = widthPx,
                            durationMs = durationMs,
                            standaloneTex = standaloneTex,
                            watermark = watermark,
                        )
                    is ExtractedDiagram.Bpmn ->
                        renderBpmn(
                            extracted = extracted,
                            format = format,
                            theme = theme,
                            widthPx = widthPx,
                            durationMs = durationMs,
                            standaloneTex = standaloneTex,
                            watermark = watermark,
                        )
                    // Blueprint intentionally excludes `watermark` — see renderBlueprint's doc comment.
                    is ExtractedDiagram.Blueprint ->
                        renderBlueprint(
                            extracted = extracted,
                            format = format,
                            widthPx = widthPx,
                            durationMs = durationMs,
                            standaloneTex = standaloneTex,
                        )
                    is ExtractedDiagram.Erm ->
                        renderErm(
                            extracted = extracted,
                            format = format,
                            theme = theme,
                            widthPx = widthPx,
                            durationMs = durationMs,
                            notationOverride = notation,
                            watermark = watermark,
                            standaloneTex = standaloneTex,
                        )
                    is ExtractedDiagram.Ui ->
                        renderUi(
                            extracted = extracted,
                            format = format,
                            themeName = themeName,
                            widthPx = widthPx,
                            durationMs =
                                System.currentTimeMillis() - startMs,
                        )
                }
            if (result is WebRenderResult.Svg) {
                val reason = latexUnsupportedReason(extracted = extracted, notationOverride = notation)
                result.copy(latexSupported = reason == null, latexUnsupportedReason = reason)
            } else {
                result
            }
        } catch (e: ScriptEvaluationException) {
            WebRenderResult.Error(e.message ?: "Script error")
        } catch (e: Exception) {
            WebRenderResult.Error(e.message ?: "Unexpected error")
        }
    }

    /**
     * `null` when [extracted] has LaTeX output, otherwise the reason it has none (Nacharbeit 128). The rules and
     * texts come from [LatexExportSupport], the same source the CLI uses. ERM uses the effective notation (the
     * request override wins over the diagram's own); an invalid override is reported by renderErm itself.
     */
    private fun latexUnsupportedReason(
        extracted: ExtractedDiagram,
        notationOverride: String?,
    ): String? =
        when (extracted) {
            is ExtractedDiagram.Erm ->
                LatexExportSupport.ermReason(
                    notation =
                        notationOverride
                            ?.let { runCatching { ErmNotation.valueOf(it.uppercase()) }.getOrNull() }
                            ?: extracted.diagram.notation,
                )
            is ExtractedDiagram.Sysml2 -> LatexExportSupport.sysml2Reason(extracted.diagram)
            is ExtractedDiagram.Bpmn -> LatexExportSupport.bpmnReason(extracted.diagram)
            // A wireframe has no LaTeX output; without a reason the client would offer the download.
            is ExtractedDiagram.Ui -> "LaTeX export is not available for UI diagrams"
            is ExtractedDiagram.Uml, is ExtractedDiagram.C4, is ExtractedDiagram.Blueprint -> null
        }

    /**
     * UI wireframe branch (ADR-0019 wave 1d-3a): validation errors stop the render, the first screen is shown
     * (the web client shows one image); [UiRendering.singleSvg] says in its notes what is not shown. The UML theme
     * selection does not apply to wireframes. All text that reaches the client is sanitized.
     */
    private fun renderUi(
        extracted: ExtractedDiagram.Ui,
        format: String,
        themeName: String?,
        widthPx: Int,
        durationMs: Long,
    ): WebRenderResult {
        if (format != "svg" && format != "png") {
            return WebRenderResult.Error("UI diagrams support svg and png, not $format")
        }
        val model = extracted.model
        val diagnostics = UiRendering.validate(model)
        if (diagnostics.any { it.level == DiagnosticLevel.Error }) {
            return try {
                UiRendering.requireRenderable(model)
                WebRenderResult.Error("UI validation failed")
            } catch (e: UiRenderException) {
                WebRenderResult.Error(e.message ?: "UI validation failed")
            }
        }
        val (svg, out) =
            try {
                UiRendering.singleSvg(model = model)
            } catch (e: UiRenderException) {
                return WebRenderResult.Error(e.message ?: "UI rendering failed")
            }
        val notes =
            buildList {
                addAll(out.notes)
                out.warnings.forEach { add("[${it.code}] ${UiRendering.sanitize(text = it.message)}") }
                if (themeName != null && themeName != "kuml" && themeName != "wireframe") {
                    add("Theme '${UiRendering.sanitize(text = themeName, max = 40)}' does not apply to UI diagrams; using wireframe")
                }
            }
        return if (format == "png") {
            WebRenderResult.Png(
                pngBytes = KumlPngRenderer.toPng(svg = svg, options = PngRenderOptions(widthPx = widthPx)),
                durationMs = durationMs,
            )
        } else {
            WebRenderResult.Svg(svg = svg, durationMs = durationMs, notes = notes)
        }
    }

    private fun renderUml(
        extracted: ExtractedDiagram.Uml,
        format: String,
        theme: KumlTheme,
        layoutOverride: String?,
        widthPx: Int,
        durationMs: Long,
        standaloneTex: Boolean = false,
        watermark: Boolean = false,
    ): WebRenderResult {
        val diagram = extracted.diagram
        // UML-0024: same hints, sizes, engine choice and layout-spec handling as `kuml render`.
        val setup = DiagramLayoutSetup.derive(diagram = diagram, engineOverride = layoutOverride)
        val layoutResult: LayoutResult = setup.layout(diagram = diagram).result
        return when (format) {
            "svg" -> {
                val geometry = NodeGeometryExtractor.extract(diagramType = diagram.type, layoutResult = layoutResult)
                WebRenderResult.Svg(
                    svg =
                        KumlSvgRenderer.toSvg(
                            diagram = diagram,
                            layoutResult = layoutResult,
                            theme = theme,
                            options = SvgRenderOptions(watermark = watermark),
                        ),
                    durationMs = durationMs,
                    nodes = geometry.nodes,
                    grid = geometry.grid,
                )
            }
            "png" -> {
                val bytes =
                    KumlPngRenderer.toPng(
                        diagram = diagram,
                        layoutResult = layoutResult,
                        theme = theme,
                        options = PngRenderOptions(widthPx = widthPx),
                    )
                WebRenderResult.Png(pngBytes = bytes, durationMs = durationMs)
            }
            "latex" -> {
                val tex =
                    KumlLatexRenderer.toLatex(
                        diagram = diagram,
                        layoutResult = layoutResult,
                        options = LatexRenderOptions(standalone = standaloneTex),
                    )
                WebRenderResult.Latex(tex = tex, durationMs = durationMs)
            }
            else -> WebRenderResult.Error("Unsupported format: $format. Use 'svg', 'png', or 'latex'.")
        }
    }

    private fun renderC4(
        extracted: ExtractedDiagram.C4,
        format: String,
        theme: KumlTheme,
        widthPx: Int,
        durationMs: Long,
        standaloneTex: Boolean = false,
        watermark: Boolean = false,
    ): WebRenderResult {
        val diagram = extracted.diagram
        val model = extracted.model
        val sizeProvider = C4ContentSizeProvider(model = model)
        val layoutGraph = C4LayoutBridge.toLayoutGraph(diagram = diagram, model = model, sizeProvider = sizeProvider)
        val engine =
            LayoutEngineRegistry.get("elk.layered")
                ?: return WebRenderResult.Error("ELK layout engine not available")
        val layoutResult: LayoutResult = engine.layout(graph = layoutGraph, hints = LayoutHints.DEFAULT)
        return when (format) {
            "svg" ->
                WebRenderResult.Svg(
                    svg =
                        KumlSvgRenderer.toSvg(
                            diagram = diagram,
                            model = model,
                            layoutResult = layoutResult,
                            theme = theme,
                            options = SvgRenderOptions(watermark = watermark),
                        ),
                    durationMs = durationMs,
                )
            "png" -> {
                val bytes =
                    KumlPngRenderer.toPng(
                        diagram = diagram,
                        model = model,
                        layoutResult = layoutResult,
                        theme = theme,
                        options = PngRenderOptions(widthPx = widthPx),
                    )
                WebRenderResult.Png(pngBytes = bytes, durationMs = durationMs)
            }
            "latex" -> {
                val tex =
                    KumlLatexRenderer.toLatex(
                        diagram = diagram,
                        model = model,
                        layoutResult = layoutResult,
                        options = LatexRenderOptions(standalone = standaloneTex),
                    )
                WebRenderResult.Latex(tex = tex, durationMs = durationMs)
            }
            else -> WebRenderResult.Error("Unsupported format: $format. Use 'svg', 'png', or 'latex'.")
        }
    }

    private fun renderSysml2(
        extracted: ExtractedDiagram.Sysml2,
        format: String,
        theme: KumlTheme,
        widthPx: Int,
        durationMs: Long,
        standaloneTex: Boolean = false,
        watermark: Boolean = false,
    ): WebRenderResult {
        val model = extracted.model
        val engine =
            LayoutEngineRegistry.get("elk.layered")
                ?: return WebRenderResult.Error("ELK layout engine not available for SysML 2")
        return when (val diagram = extracted.diagram) {
            is BdDiagram -> {
                val layoutResult =
                    engine.layout(
                        graph = Sysml2LayoutBridge.toLayoutGraph(model = model, diagram = diagram),
                        hints = Sysml2LayoutBridge.layoutHintsFor(model = model, diagram = diagram),
                    )
                renderSysml2Bdd(
                    model = model,
                    diagram = diagram,
                    layoutResult = layoutResult,
                    theme = theme,
                    format = format,
                    widthPx = widthPx,
                    durationMs = durationMs,
                    standaloneTex = standaloneTex,
                    watermark = watermark,
                )
            }
            is IbdDiagram -> {
                val ibdGraph = Sysml2LayoutBridge.toLayoutGraph(model = model, diagram = diagram)
                val ibdHints = Sysml2LayoutBridge.layoutHintsFor(model = model, diagram = diagram)
                val layoutResult = engine.layout(graph = ibdGraph, hints = ibdHints)
                renderSysml2Ibd(
                    model = model,
                    diagram = diagram,
                    layoutResult = layoutResult,
                    relayout = { rooms -> engine.layout(graph = ibdGraph.withNoteRooms(rooms), hints = ibdHints) },
                    theme = theme,
                    format = format,
                    widthPx = widthPx,
                    durationMs = durationMs,
                    standaloneTex = standaloneTex,
                    watermark = watermark,
                )
            }
            is UcDiagram -> {
                val layoutResult =
                    engine.layout(
                        graph = Sysml2LayoutBridge.toLayoutGraph(model = model, diagram = diagram),
                        hints = Sysml2LayoutBridge.layoutHintsFor(model = model, diagram = diagram),
                    )
                renderSysml2Uc(
                    model = model,
                    diagram = diagram,
                    layoutResult = layoutResult,
                    theme = theme,
                    format = format,
                    widthPx = widthPx,
                    durationMs = durationMs,
                    standaloneTex = standaloneTex,
                    watermark = watermark,
                )
            }
            is ReqDiagram -> {
                // V2.0.8+: same wider-spacing fix as CLI RenderPipeline — see
                // RenderPipeline.kt ReqDiagram block for the full rationale.
                val reqHints =
                    LayoutHints.DEFAULT.copy(
                        spacing =
                            LayoutHints.DEFAULT.spacing.copy(
                                nodeToNode = 80f,
                                edgeToEdge = 20f,
                                layerToLayer = 100f,
                            ),
                    )
                val layoutResult =
                    engine.layout(
                        graph = Sysml2LayoutBridge.toLayoutGraph(model = model, diagram = diagram),
                        hints = reqHints,
                    )
                renderSysml2Req(
                    model = model,
                    diagram = diagram,
                    layoutResult = layoutResult,
                    theme = theme,
                    format = format,
                    widthPx = widthPx,
                    durationMs = durationMs,
                    standaloneTex = standaloneTex,
                    watermark = watermark,
                )
            }
            is StmDiagram -> {
                val layoutResult =
                    engine.layout(
                        graph = Sysml2LayoutBridge.toLayoutGraph(model = model, diagram = diagram),
                        hints = Sysml2LayoutBridge.layoutHintsFor(model = model, diagram = diagram),
                    )
                renderSysml2Stm(
                    model = model,
                    diagram = diagram,
                    layoutResult = layoutResult,
                    theme = theme,
                    format = format,
                    widthPx = widthPx,
                    durationMs = durationMs,
                    standaloneTex = standaloneTex,
                    watermark = watermark,
                )
            }
            is ActDiagram -> {
                val layoutResult =
                    engine.layout(
                        graph = Sysml2LayoutBridge.toLayoutGraph(model = model, diagram = diagram),
                        hints = Sysml2LayoutBridge.layoutHintsFor(model = model, diagram = diagram),
                    )
                renderSysml2Act(
                    model = model,
                    diagram = diagram,
                    layoutResult = layoutResult,
                    theme = theme,
                    format = format,
                    widthPx = widthPx,
                    durationMs = durationMs,
                    standaloneTex = standaloneTex,
                    watermark = watermark,
                )
            }
            is SeqDiagram -> {
                val layoutResult =
                    engine.layout(
                        graph = Sysml2LayoutBridge.toLayoutGraph(model = model, diagram = diagram),
                        hints = Sysml2LayoutBridge.layoutHintsFor(model = model, diagram = diagram),
                    )
                renderSysml2Seq(
                    model = model,
                    diagram = diagram,
                    layoutResult = layoutResult,
                    theme = theme,
                    format = format,
                    widthPx = widthPx,
                    durationMs = durationMs,
                    standaloneTex = standaloneTex,
                    watermark = watermark,
                )
            }
            is ParDiagram -> {
                val layoutResult =
                    engine.layout(
                        graph = Sysml2LayoutBridge.toLayoutGraph(model = model, diagram = diagram),
                        hints = Sysml2LayoutBridge.layoutHintsFor(model = model, diagram = diagram),
                    )
                renderSysml2Par(
                    model = model,
                    diagram = diagram,
                    layoutResult = layoutResult,
                    theme = theme,
                    format = format,
                    widthPx = widthPx,
                    durationMs = durationMs,
                    standaloneTex = standaloneTex,
                    watermark = watermark,
                )
            }
            is dev.kuml.sysml2.Sysml2PackageDiagram -> {
                val layoutResult =
                    engine.layout(
                        graph = Sysml2LayoutBridge.toLayoutGraph(model = model, diagram = diagram),
                        hints = Sysml2LayoutBridge.layoutHintsFor(model = model, diagram = diagram),
                    )
                when (format) {
                    "svg" ->
                        WebRenderResult.Svg(
                            svg =
                                KumlSvgRenderer.toSvg(
                                    model = model,
                                    diagram = diagram,
                                    layoutResult = layoutResult,
                                    theme = theme,
                                    options = SvgRenderOptions(watermark = watermark),
                                ),
                            durationMs = durationMs,
                        )
                    "png" ->
                        WebRenderResult.Png(
                            pngBytes =
                                KumlPngRenderer.toPng(
                                    model = model,
                                    diagram = diagram,
                                    layoutResult = layoutResult,
                                    theme = theme,
                                    options = PngRenderOptions(widthPx = widthPx),
                                ),
                            durationMs = durationMs,
                        )
                    "latex" -> WebRenderResult.Error(KumlLatexRenderer.PACKAGE_DIAGRAM_UNSUPPORTED)
                    else -> WebRenderResult.Error("Unsupported format: $format")
                }
            }
        }
    }

    private fun renderSysml2Bdd(
        model: Sysml2Model,
        diagram: BdDiagram,
        layoutResult: LayoutResult,
        theme: KumlTheme,
        format: String,
        widthPx: Int,
        durationMs: Long,
        standaloneTex: Boolean = false,
        watermark: Boolean = false,
    ): WebRenderResult =
        when (format) {
            "svg" ->
                WebRenderResult.Svg(
                    svg =
                        KumlSvgRenderer.toSvg(
                            model = model,
                            diagram = diagram,
                            layoutResult = layoutResult,
                            theme = theme,
                            options = SvgRenderOptions(watermark = watermark),
                        ),
                    durationMs = durationMs,
                )
            "png" ->
                WebRenderResult.Png(
                    pngBytes =
                        KumlPngRenderer.toPng(
                            model = model,
                            diagram = diagram,
                            layoutResult = layoutResult,
                            theme = theme,
                            options = PngRenderOptions(widthPx = widthPx),
                        ),
                    durationMs = durationMs,
                )
            "latex" ->
                WebRenderResult.Latex(
                    tex =
                        KumlLatexRenderer.toLatex(
                            model = model,
                            diagram = diagram,
                            layoutResult = layoutResult,
                            options = LatexRenderOptions(standalone = standaloneTex),
                        ),
                    durationMs = durationMs,
                )
            else -> WebRenderResult.Error("Unsupported format: $format")
        }

    private fun renderSysml2Ibd(
        model: Sysml2Model,
        diagram: IbdDiagram,
        layoutResult: LayoutResult,
        relayout: ((Map<dev.kuml.layout.NodeId, dev.kuml.layout.NoteRoom>) -> LayoutResult)? = null,
        theme: KumlTheme,
        format: String,
        widthPx: Int,
        durationMs: Long,
        standaloneTex: Boolean = false,
        watermark: Boolean = false,
    ): WebRenderResult =
        when (format) {
            "svg" ->
                WebRenderResult.Svg(
                    svg =
                        KumlSvgRenderer.toSvg(
                            model = model,
                            diagram = diagram,
                            layoutResult = layoutResult,
                            theme = theme,
                            options = SvgRenderOptions(watermark = watermark),
                            relayout = relayout,
                        ),
                    durationMs = durationMs,
                )
            "png" ->
                WebRenderResult.Png(
                    pngBytes =
                        KumlPngRenderer.toPng(
                            model = model,
                            diagram = diagram,
                            layoutResult = layoutResult,
                            theme = theme,
                            options = PngRenderOptions(widthPx = widthPx),
                            ibdRelayout = relayout,
                        ),
                    durationMs = durationMs,
                )
            "latex" ->
                WebRenderResult.Latex(
                    tex =
                        KumlLatexRenderer.toLatex(
                            model = model,
                            diagram = diagram,
                            layoutResult = layoutResult,
                            options = LatexRenderOptions(standalone = standaloneTex),
                        ),
                    durationMs = durationMs,
                )
            else -> WebRenderResult.Error("Unsupported format: $format")
        }

    private fun renderSysml2Uc(
        model: Sysml2Model,
        diagram: UcDiagram,
        layoutResult: LayoutResult,
        theme: KumlTheme,
        format: String,
        widthPx: Int,
        durationMs: Long,
        standaloneTex: Boolean = false,
        watermark: Boolean = false,
    ): WebRenderResult =
        when (format) {
            "svg" ->
                WebRenderResult.Svg(
                    svg =
                        KumlSvgRenderer.toSvg(
                            model = model,
                            diagram = diagram,
                            layoutResult = layoutResult,
                            theme = theme,
                            options = SvgRenderOptions(watermark = watermark),
                        ),
                    durationMs = durationMs,
                )
            "png" ->
                WebRenderResult.Png(
                    pngBytes =
                        KumlPngRenderer.toPng(
                            model = model,
                            diagram = diagram,
                            layoutResult = layoutResult,
                            theme = theme,
                            options = PngRenderOptions(widthPx = widthPx),
                        ),
                    durationMs = durationMs,
                )
            "latex" ->
                WebRenderResult.Latex(
                    tex =
                        KumlLatexRenderer.toLatex(
                            model = model,
                            diagram = diagram,
                            layoutResult = layoutResult,
                            options = LatexRenderOptions(standalone = standaloneTex),
                        ),
                    durationMs = durationMs,
                )
            else -> WebRenderResult.Error("Unsupported format: $format")
        }

    private fun renderSysml2Req(
        model: Sysml2Model,
        diagram: ReqDiagram,
        layoutResult: LayoutResult,
        theme: KumlTheme,
        format: String,
        widthPx: Int,
        durationMs: Long,
        standaloneTex: Boolean = false,
        watermark: Boolean = false,
    ): WebRenderResult =
        when (format) {
            "svg" ->
                WebRenderResult.Svg(
                    svg =
                        KumlSvgRenderer.toSvg(
                            model = model,
                            diagram = diagram,
                            layoutResult = layoutResult,
                            theme = theme,
                            options = SvgRenderOptions(watermark = watermark),
                        ),
                    durationMs = durationMs,
                )
            "png" ->
                WebRenderResult.Png(
                    pngBytes =
                        KumlPngRenderer.toPng(
                            model = model,
                            diagram = diagram,
                            layoutResult = layoutResult,
                            theme = theme,
                            options = PngRenderOptions(widthPx = widthPx),
                        ),
                    durationMs = durationMs,
                )
            "latex" ->
                WebRenderResult.Latex(
                    tex =
                        KumlLatexRenderer.toLatex(
                            model = model,
                            diagram = diagram,
                            layoutResult = layoutResult,
                            options = LatexRenderOptions(standalone = standaloneTex),
                        ),
                    durationMs = durationMs,
                )
            else -> WebRenderResult.Error("Unsupported format: $format")
        }

    private fun renderSysml2Stm(
        model: Sysml2Model,
        diagram: StmDiagram,
        layoutResult: LayoutResult,
        theme: KumlTheme,
        format: String,
        widthPx: Int,
        durationMs: Long,
        standaloneTex: Boolean = false,
        watermark: Boolean = false,
    ): WebRenderResult =
        when (format) {
            "svg" ->
                WebRenderResult.Svg(
                    svg =
                        KumlSvgRenderer.toSvg(
                            model = model,
                            diagram = diagram,
                            layoutResult = layoutResult,
                            theme = theme,
                            options = SvgRenderOptions(paddingPx = 64f, watermark = watermark),
                        ),
                    durationMs = durationMs,
                )
            "png" ->
                WebRenderResult.Png(
                    pngBytes =
                        KumlPngRenderer.toPng(
                            model = model,
                            diagram = diagram,
                            layoutResult = layoutResult,
                            theme = theme,
                            options = PngRenderOptions(widthPx = widthPx),
                        ),
                    durationMs = durationMs,
                )
            "latex" ->
                WebRenderResult.Latex(
                    tex =
                        KumlLatexRenderer.toLatex(
                            model = model,
                            diagram = diagram,
                            layoutResult = layoutResult,
                            options = LatexRenderOptions(standalone = standaloneTex),
                        ),
                    durationMs = durationMs,
                )
            else -> WebRenderResult.Error("Unsupported format: $format")
        }

    private fun renderSysml2Act(
        model: Sysml2Model,
        diagram: ActDiagram,
        layoutResult: LayoutResult,
        theme: KumlTheme,
        format: String,
        widthPx: Int,
        durationMs: Long,
        standaloneTex: Boolean = false,
        watermark: Boolean = false,
    ): WebRenderResult =
        when (format) {
            "svg" ->
                WebRenderResult.Svg(
                    svg =
                        KumlSvgRenderer.toSvg(
                            model = model,
                            diagram = diagram,
                            layoutResult = layoutResult,
                            theme = theme,
                            options = SvgRenderOptions(paddingPx = 64f, watermark = watermark),
                        ),
                    durationMs = durationMs,
                )
            "png" ->
                WebRenderResult.Png(
                    pngBytes =
                        KumlPngRenderer.toPng(
                            model = model,
                            diagram = diagram,
                            layoutResult = layoutResult,
                            theme = theme,
                            options = PngRenderOptions(widthPx = widthPx),
                        ),
                    durationMs = durationMs,
                )
            "latex" ->
                WebRenderResult.Latex(
                    tex =
                        KumlLatexRenderer.toLatex(
                            model = model,
                            diagram = diagram,
                            layoutResult = layoutResult,
                            options = LatexRenderOptions(standalone = standaloneTex),
                        ),
                    durationMs = durationMs,
                )
            else -> WebRenderResult.Error("Unsupported format: $format")
        }

    private fun renderSysml2Seq(
        model: Sysml2Model,
        diagram: SeqDiagram,
        layoutResult: LayoutResult,
        theme: KumlTheme,
        format: String,
        widthPx: Int,
        durationMs: Long,
        standaloneTex: Boolean = false,
        watermark: Boolean = false,
    ): WebRenderResult =
        when (format) {
            "svg" ->
                WebRenderResult.Svg(
                    svg =
                        KumlSvgRenderer.toSvg(
                            model = model,
                            diagram = diagram,
                            layoutResult = layoutResult,
                            theme = theme,
                            options = SvgRenderOptions(watermark = watermark),
                        ),
                    durationMs = durationMs,
                )
            "png" ->
                WebRenderResult.Png(
                    pngBytes =
                        KumlPngRenderer.toPng(
                            model = model,
                            diagram = diagram,
                            layoutResult = layoutResult,
                            theme = theme,
                            options = PngRenderOptions(widthPx = widthPx),
                        ),
                    durationMs = durationMs,
                )
            "latex" ->
                WebRenderResult.Latex(
                    tex =
                        KumlLatexRenderer.toLatex(
                            model = model,
                            diagram = diagram,
                            layoutResult = layoutResult,
                            options = LatexRenderOptions(standalone = standaloneTex),
                        ),
                    durationMs = durationMs,
                )
            else -> WebRenderResult.Error("Unsupported format: $format")
        }

    private fun renderSysml2Par(
        model: Sysml2Model,
        diagram: ParDiagram,
        layoutResult: LayoutResult,
        theme: KumlTheme,
        format: String,
        widthPx: Int,
        durationMs: Long,
        standaloneTex: Boolean = false,
        watermark: Boolean = false,
    ): WebRenderResult =
        when (format) {
            "svg" ->
                WebRenderResult.Svg(
                    svg =
                        KumlSvgRenderer.toSvg(
                            model = model,
                            diagram = diagram,
                            layoutResult = layoutResult,
                            theme = theme,
                            options = SvgRenderOptions(watermark = watermark),
                        ),
                    durationMs = durationMs,
                )
            "png" ->
                WebRenderResult.Png(
                    pngBytes =
                        KumlPngRenderer.toPng(
                            model = model,
                            diagram = diagram,
                            layoutResult = layoutResult,
                            theme = theme,
                            options = PngRenderOptions(widthPx = widthPx),
                        ),
                    durationMs = durationMs,
                )
            "latex" ->
                WebRenderResult.Latex(
                    tex =
                        KumlLatexRenderer.toLatex(
                            model = model,
                            diagram = diagram,
                            layoutResult = layoutResult,
                            options = LatexRenderOptions(standalone = standaloneTex),
                        ),
                    durationMs = durationMs,
                )
            else -> WebRenderResult.Error("Unsupported format: $format")
        }

    /**
     * BPMN render branch for the web render pipeline (V3.1.6).
     *
     * Supports SVG, PNG and LaTeX output for [ProcessDiagram] and [CollaborationDiagram]; LaTeX is refused for
     * choreography and conversation diagrams. Returns a generic unsupported-format error for other format values.
     */
    private fun renderBpmn(
        extracted: ExtractedDiagram.Bpmn,
        format: String,
        theme: KumlTheme,
        widthPx: Int,
        durationMs: Long,
        watermark: Boolean = false,
        standaloneTex: Boolean = false,
    ): WebRenderResult {
        val model = extracted.model
        val bpmnDiagram = extracted.diagram
        // Nacharbeit 128: LaTeX needs no layout (like the CLI); choreography and conversation diagrams have no LaTeX output.
        if (format == "latex") {
            val options = LatexRenderOptions(standalone = standaloneTex)
            val tex =
                when (bpmnDiagram) {
                    is ProcessDiagram -> KumlLatexRenderer.toLatex(model = model, diagram = bpmnDiagram, options = options)
                    is CollaborationDiagram -> KumlLatexRenderer.toLatex(model = model, diagram = bpmnDiagram, options = options)
                    else ->
                        return WebRenderResult.Error(
                            LatexExportSupport.bpmnReason(bpmnDiagram) ?: "BPMN diagram has no LaTeX output",
                        )
                }
            return WebRenderResult.Latex(tex = tex, durationMs = durationMs)
        }
        val bpmnEngine =
            LayoutEngineRegistry.get("elk.layered")
                ?: return WebRenderResult.Error("ELK layout engine not available for BPMN rendering")
        return when (bpmnDiagram) {
            is ProcessDiagram -> {
                val process = model.processes.firstOrNull { it.id == bpmnDiagram.processId }
                val elements: List<dev.kuml.core.model.KumlElement> =
                    process?.renderableElements() ?: emptyList()
                val kumlDiagram =
                    KumlDiagram(
                        name = bpmnDiagram.name,
                        type = DiagramType.BPMN_PROCESS,
                        elements = elements,
                    )
                val layoutGraph =
                    BpmnLayoutBridge.toLayoutGraph(
                        model = model,
                        diagram = bpmnDiagram,
                        sizeProvider = BpmnContentSizeProvider(model),
                    )
                val layoutResult: LayoutResult = bpmnEngine.layout(graph = layoutGraph, hints = LayoutHints.DEFAULT)
                when (format) {
                    "svg" ->
                        WebRenderResult.Svg(
                            svg =
                                KumlSvgRenderer.toSvg(
                                    diagram = kumlDiagram,
                                    layoutResult = layoutResult,
                                    theme = theme,
                                    options = SvgRenderOptions(watermark = watermark),
                                ),
                            durationMs = durationMs,
                        )
                    "png" -> {
                        val pngBytes =
                            KumlPngRenderer.toPng(
                                diagram = kumlDiagram,
                                layoutResult = layoutResult,
                                theme = theme,
                                options = PngRenderOptions(widthPx = widthPx),
                            )
                        WebRenderResult.Png(pngBytes = pngBytes, durationMs = durationMs)
                    }
                    else -> WebRenderResult.Error("Unsupported format for BPMN: $format (supported: svg, png, latex)")
                }
            }
            is CollaborationDiagram -> {
                val layoutGraph =
                    BpmnLayoutBridge.toLayoutGraph(
                        model = model,
                        diagram = bpmnDiagram,
                        sizeProvider = BpmnContentSizeProvider(model),
                    )
                val layoutResult: LayoutResult = bpmnEngine.layout(graph = layoutGraph, hints = LayoutHints.DEFAULT)
                when (format) {
                    "svg" ->
                        WebRenderResult.Svg(
                            svg =
                                KumlSvgRenderer.toSvg(
                                    model = model,
                                    diagram = bpmnDiagram,
                                    layoutResult = layoutResult,
                                    theme = theme,
                                    options = SvgRenderOptions(watermark = watermark),
                                ),
                            durationMs = durationMs,
                        )
                    "png" -> {
                        val svg = KumlSvgRenderer.toSvg(model = model, diagram = bpmnDiagram, layoutResult = layoutResult, theme = theme)
                        WebRenderResult.Png(
                            pngBytes = KumlPngRenderer.toPng(svg = svg, options = PngRenderOptions(widthPx = widthPx)),
                            durationMs = durationMs,
                        )
                    }
                    else -> WebRenderResult.Error("Unsupported format for BPMN: $format (supported: svg, png, latex)")
                }
            }
            is ChoreographyDiagram -> {
                // V3.2.2 — Choreography bypasses ELK entirely: deterministic custom grid layout.
                val layoutResult: LayoutResult = ChoreographyGridLayout.layout(model = model, diagram = bpmnDiagram)
                when (format) {
                    "svg" ->
                        WebRenderResult.Svg(
                            svg =
                                KumlSvgRenderer.toSvg(
                                    model = model,
                                    diagram = bpmnDiagram,
                                    layoutResult = layoutResult,
                                    theme = theme,
                                    options = SvgRenderOptions(watermark = watermark),
                                ),
                            durationMs = durationMs,
                        )
                    "png" -> {
                        val svg = KumlSvgRenderer.toSvg(model = model, diagram = bpmnDiagram, layoutResult = layoutResult, theme = theme)
                        WebRenderResult.Png(
                            pngBytes = KumlPngRenderer.toPng(svg = svg, options = PngRenderOptions(widthPx = widthPx)),
                            durationMs = durationMs,
                        )
                    }
                    else -> WebRenderResult.Error("Unsupported format for BPMN: $format (supported: svg, png, latex)")
                }
            }
            is ConversationDiagram -> {
                val layoutGraph =
                    BpmnLayoutBridge.toLayoutGraph(
                        model = model,
                        diagram = bpmnDiagram,
                        sizeProvider = BpmnContentSizeProvider(model),
                    )
                val layoutResult: LayoutResult = bpmnEngine.layout(graph = layoutGraph, hints = LayoutHints.DEFAULT)
                when (format) {
                    "svg" ->
                        WebRenderResult.Svg(
                            svg =
                                KumlSvgRenderer.toSvg(
                                    model = model,
                                    diagram = bpmnDiagram,
                                    layoutResult = layoutResult,
                                    theme = theme,
                                    options = SvgRenderOptions(watermark = watermark),
                                ),
                            durationMs = durationMs,
                        )
                    "png" -> {
                        val svg = KumlSvgRenderer.toSvg(model = model, diagram = bpmnDiagram, layoutResult = layoutResult, theme = theme)
                        WebRenderResult.Png(
                            pngBytes = KumlPngRenderer.toPng(svg = svg, options = PngRenderOptions(widthPx = widthPx)),
                            durationMs = durationMs,
                        )
                    }
                    else -> WebRenderResult.Error("Unsupported format for BPMN: $format (supported: svg, png, latex)")
                }
            }
        }
    }

    /**
     * Blueprint / Journey-Map render branch (V3.1.24).
     * No ELK — deterministic grid geometry.
     */
    private fun renderBlueprint(
        extracted: ExtractedDiagram.Blueprint,
        format: String,
        widthPx: Int,
        durationMs: Long,
        standaloneTex: Boolean = false,
    ): WebRenderResult {
        val model = extracted.model
        val diagram = extracted.diagram
        return when (format) {
            "svg" -> WebRenderResult.Svg(svg = KumlSvgRenderer.toSvg(model = model, diagram = diagram), durationMs = durationMs)
            // Nacharbeit 128: layout-free, no theme and no watermark, exactly like the CLI.
            "latex" ->
                WebRenderResult.Latex(
                    tex =
                        KumlLatexRenderer.toLatex(
                            model = model,
                            diagram = diagram,
                            options = LatexRenderOptions(standalone = standaloneTex),
                        ),
                    durationMs = durationMs,
                )
            "png" -> {
                val svg = KumlSvgRenderer.toSvg(model = model, diagram = diagram)
                WebRenderResult.Png(
                    pngBytes = KumlPngRenderer.toPng(svg = svg, options = PngRenderOptions(widthPx = widthPx)),
                    durationMs = durationMs,
                )
            }
            else -> WebRenderResult.Error("Unsupported format for Blueprint: $format (supported: svg, png, latex)")
        }
    }

    /**
     * ERM render branch for the web render pipeline.
     *
     * Mirrors [dev.kuml.cli.RenderPipeline]'s `renderErm` — ELK layout via
     * the notation-specific [ErmLayoutBridge]/[ErmChenLayoutBridge]/
     * [ErmIdef1xLayoutBridge], then [KumlSvgRenderer.toSvg] for SVG/PNG.
     *
     * Unlike the CLI (which prints violations to stderr and always renders),
     * this web branch blocks the render on ERROR-severity constraint
     * violations and returns them as a [WebRenderResult.Error] — an HTTP API
     * has no stderr to surface warnings to, so a hard error on structural
     * violations is the cleaner contract. WARNING-severity violations are
     * ignored, matching the CLI's non-blocking treatment of them.
     *
     * [notationOverride] is the raw `notation` request field (`martin`,
     * `bachman`, `chen`, or `idef1x`, case-insensitive); `null` means "use
     * the notation declared in the DSL script" (`diagram.notation`).
     */
    private fun renderErm(
        extracted: ExtractedDiagram.Erm,
        format: String,
        theme: KumlTheme,
        widthPx: Int,
        durationMs: Long,
        notationOverride: String? = null,
        watermark: Boolean = false,
        standaloneTex: Boolean = false,
    ): WebRenderResult {
        val model = extracted.model
        val diagram = extracted.diagram

        val violations = ErmConstraintChecker().check(model)
        val errors = violations.filter { it.severity == ViolationSeverity.ERROR }
        if (errors.isNotEmpty()) {
            val msg = errors.joinToString("\n") { "[ERM ERROR] ${it.elementId ?: "model"}: ${it.message}" }
            return WebRenderResult.Error(msg)
        }

        val notation =
            try {
                notationOverride?.let { ErmNotation.valueOf(it.uppercase()) } ?: diagram.notation
            } catch (e: IllegalArgumentException) {
                return WebRenderResult.Error(
                    "Unknown ERM notation: '$notationOverride'. Use martin, bachman, chen, or idef1x.",
                )
            }

        // Nacharbeit 128: refuse unsupported notations (Chen) before any layout work, using the effective notation.
        if (format == "latex") {
            LatexExportSupport.ermReason(notation)?.let { return WebRenderResult.Error(it) }
        }

        // V3.4.x — shared spacing constant (see ErmLayoutBridge.WIDENED_SPACING_HINTS's
        // KDoc); keeps the kuml.dev playground's rendering in sync with the CLI's.
        val hints = ErmLayoutBridge.WIDENED_SPACING_HINTS
        val graph =
            when (notation) {
                ErmNotation.CHEN ->
                    ErmChenLayoutBridge.toChenLayoutGraph(
                        model = model,
                        diagram = diagram,
                        sizeProvider = ErmChenSizeProvider(model = model, diagram = diagram),
                    )
                ErmNotation.IDEF1X ->
                    ErmIdef1xLayoutBridge.toLayoutGraph(
                        model = model,
                        diagram = diagram,
                        sizeProvider = ErmContentSizeProvider(model = model, diagram = diagram, layoutDirection = hints.direction),
                    )
                else ->
                    ErmLayoutBridge.toLayoutGraph(
                        model = model,
                        diagram = diagram,
                        sizeProvider = ErmContentSizeProvider(model = model, diagram = diagram, layoutDirection = hints.direction),
                    )
            }
        val engine =
            LayoutEngineRegistry.get("elk.layered")
                ?: return WebRenderResult.Error("ELK layout engine not available for ERM diagrams")
        val layout: LayoutResult = engine.layout(graph = graph, hints = hints)

        return when (format) {
            "svg" ->
                WebRenderResult.Svg(
                    svg =
                        KumlSvgRenderer.toSvg(
                            model = model,
                            diagram = diagram,
                            layoutResult = layout,
                            theme = theme,
                            options = SvgRenderOptions(watermark = watermark),
                            notation = notation,
                        ),
                    durationMs = durationMs,
                )
            "png" -> {
                val svg = KumlSvgRenderer.toSvg(model = model, diagram = diagram, layoutResult = layout, theme = theme, notation = notation)
                WebRenderResult.Png(
                    pngBytes = KumlPngRenderer.toPng(svg = svg, options = PngRenderOptions(widthPx = widthPx)),
                    durationMs = durationMs,
                )
            }
            "latex" ->
                WebRenderResult.Latex(
                    tex =
                        KumlLatexRenderer.toLatex(
                            model = model,
                            diagram = diagram,
                            layoutResult = layout,
                            notation = notation,
                            options = LatexRenderOptions(standalone = standaloneTex),
                        ),
                    durationMs = durationMs,
                )
            else -> WebRenderResult.Error("Unsupported format for ERM: $format (supported: svg, png, latex)")
        }
    }
}

/** Helper to base64-encode PNG bytes for JSON transport. */
internal fun ByteArray.toBase64(): String = Base64.getEncoder().encodeToString(this)
