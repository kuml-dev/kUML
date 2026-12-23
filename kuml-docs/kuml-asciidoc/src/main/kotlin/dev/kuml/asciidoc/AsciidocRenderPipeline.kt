package dev.kuml.asciidoc

import dev.kuml.bpmn.model.ChoreographyDiagram
import dev.kuml.bpmn.model.CollaborationDiagram
import dev.kuml.bpmn.model.ConversationDiagram
import dev.kuml.bpmn.model.ProcessDiagram
import dev.kuml.core.model.DiagramType
import dev.kuml.core.model.KumlDiagram
import dev.kuml.core.script.DiagramExtractor
import dev.kuml.core.script.ExtractedDiagram
import dev.kuml.core.script.KumlScriptHost
import dev.kuml.core.script.ScriptEvaluationException
import dev.kuml.erm.constraint.ErmConstraintChecker
import dev.kuml.erm.model.ErmNotation
import dev.kuml.io.png.KumlPngRenderer
import dev.kuml.io.png.PngRenderOptions
import dev.kuml.io.svg.KumlSvgRenderer
import dev.kuml.io.svg.ui.UiRenderException
import dev.kuml.io.svg.ui.UiRenderSelection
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
import dev.kuml.layout.elk.ElkLayoutEngine
import dev.kuml.layout.elk.ElkLayoutEngineProvider
import dev.kuml.layout.grid.GridLayoutEngineProvider
import dev.kuml.renderer.theme.core.KumlTheme
import dev.kuml.renderer.theme.core.ThemeRegistry
import dev.kuml.sysml2.ActDiagram
import dev.kuml.sysml2.BdDiagram
import dev.kuml.sysml2.IbdDiagram
import dev.kuml.sysml2.ParDiagram
import dev.kuml.sysml2.ReqDiagram
import dev.kuml.sysml2.SeqDiagram
import dev.kuml.sysml2.StmDiagram
import dev.kuml.sysml2.UcDiagram
import java.io.File
import kotlin.script.experimental.api.ResultWithDiagnostics
import kotlin.script.experimental.api.ScriptDiagnostic
import dev.kuml.erm.constraint.ViolationSeverity as ErmViolationSeverity

/**
 * Internal glue: evaluate a kUML script string and render to SVG/PNG bytes.
 *
 * Spiegelt `MarkdownRenderPipeline` aus `kuml-docs/kuml-markdown` — gleiche
 * Layout-/Theme-Auswahl, gleiche API.
 *
 * **Coverage** (V3.4.x): all six diagram families render here —
 * [ExtractedDiagram.Uml], [ExtractedDiagram.C4], [ExtractedDiagram.Sysml2],
 * [ExtractedDiagram.Bpmn], [ExtractedDiagram.Blueprint], and [ExtractedDiagram.Erm]
 * (all four ERM notations — Martin, Bachman, Chen, IDEF1X). The dispatch
 * mirrors `kuml-cli`'s `RenderPipeline` (same bridges, same ELK engine). UML diagrams use the same layout
 * derivation as the CLI (UML-0024); the other families use default spacing, without the CLI's tuned hints.
 *
 * Theme resolution: defaults to `kuml`, like `kuml render`,
 * but a per-block `theme="..."` AsciiDoc attribute can select any theme registered
 * in [ThemeRegistry] — see [AsciidocProcessor].
 */
internal object AsciidocRenderPipeline {
    private val layoutEngine = ElkLayoutEngine()
    private val defaultTheme: KumlTheme by lazy { resolveTheme("kuml") }

    init {
        if (ThemeRegistry.names().isEmpty()) {
            ThemeRegistry.loadFromClasspath()
        }
    }

    /** Resolves a theme by name from [ThemeRegistry], using `kuml` (the default of `kuml render`) when `null`. */
    internal fun resolveTheme(themeName: String?): KumlTheme {
        if (themeName == null) return defaultTheme
        return ThemeRegistry.get(themeName)
            ?: throw ScriptEvaluationException(
                message = "Unknown theme: '$themeName'. Registered themes: ${ThemeRegistry.names()}",
            )
    }

    /** UML-0024: layout of a UML diagram, derived like `kuml render` does it. */
    internal fun umlLayoutOf(diagram: KumlDiagram): LayoutResult {
        if (LayoutEngineRegistry.ids().isEmpty()) {
            LayoutEngineRegistry.register(ElkLayoutEngineProvider())
            LayoutEngineRegistry.register(GridLayoutEngineProvider())
        }
        return DiagramLayoutSetup.derive(diagram = diagram).layout(diagram = diagram).result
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
     * UI wireframes (ADR-0019 wave 1d-3a): the image of the block. Validation errors, an unknown screen or variant
     * and bad attribute values raise a [ScriptEvaluationException] with the "did you mean" text; the notes (what is
     * not shown) and warnings go to stderr. One macro yields one image: the first screen, or the one in [selection].
     */
    internal fun renderUiSvg(
        extracted: ExtractedDiagram.Ui,
        selection: UiRenderSelection,
    ): String {
        try {
            UiRendering.requireRenderable(model = extracted.model)
            val (svg, out) = UiRendering.singleSvg(model = extracted.model, selection = selection)
            out.notes.forEach { System.err.println("[kuml] NOTE $it") }
            out.warnings.forEach { System.err.println("[kuml] WARNING [${it.code}] ${UiRendering.sanitize(text = it.message)}") }
            return svg
        } catch (e: UiRenderException) {
            throw ScriptEvaluationException(message = e.message ?: "UI rendering failed")
        }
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
        theme: KumlTheme = defaultTheme,
        uiSelection: UiRenderSelection = UiRenderSelection(),
    ): String =
        when (extracted) {
            is ExtractedDiagram.Uml -> {
                val layoutResult = umlLayoutOf(diagram = extracted.diagram)
                KumlSvgRenderer.toSvg(diagram = extracted.diagram, layoutResult = layoutResult, theme = theme)
            }
            is ExtractedDiagram.Blueprint -> KumlSvgRenderer.toSvg(model = extracted.model, diagram = extracted.diagram, theme = theme)
            is ExtractedDiagram.C4 -> {
                val sizeProvider = C4ContentSizeProvider(model = extracted.model)
                val layoutGraph =
                    C4LayoutBridge.toLayoutGraph(
                        diagram = extracted.diagram,
                        model = extracted.model,
                        sizeProvider = sizeProvider,
                    )
                val layoutResult = layoutEngine.layout(graph = layoutGraph, hints = LayoutHints.DEFAULT)
                KumlSvgRenderer.toSvg(diagram = extracted.diagram, model = extracted.model, layoutResult = layoutResult, theme = theme)
            }
            is ExtractedDiagram.Sysml2 -> renderSysml2Svg(extracted = extracted, theme = theme)
            is ExtractedDiagram.Bpmn -> renderBpmnSvg(extracted = extracted, theme = theme)
            is ExtractedDiagram.Erm -> renderErmSvg(extracted = extracted, theme = theme)
            is ExtractedDiagram.Ui -> renderUiSvg(extracted = extracted, selection = uiSelection)
        }

    internal fun renderPng(
        extracted: ExtractedDiagram,
        widthPx: Int,
        theme: KumlTheme = defaultTheme,
        uiSelection: UiRenderSelection = UiRenderSelection(),
    ): ByteArray =
        when (extracted) {
            is ExtractedDiagram.Uml -> {
                val layoutResult = umlLayoutOf(diagram = extracted.diagram)
                KumlPngRenderer.toPng(
                    diagram = extracted.diagram,
                    layoutResult = layoutResult,
                    theme = theme,
                    options = PngRenderOptions(widthPx = widthPx),
                )
            }
            is ExtractedDiagram.Blueprint -> {
                val svg = KumlSvgRenderer.toSvg(model = extracted.model, diagram = extracted.diagram, theme = theme)
                KumlPngRenderer.toPng(svg = svg, options = PngRenderOptions(widthPx = widthPx))
            }
            is ExtractedDiagram.C4 -> {
                val sizeProvider = C4ContentSizeProvider(model = extracted.model)
                val layoutGraph =
                    C4LayoutBridge.toLayoutGraph(
                        diagram = extracted.diagram,
                        model = extracted.model,
                        sizeProvider = sizeProvider,
                    )
                val layoutResult = layoutEngine.layout(graph = layoutGraph, hints = LayoutHints.DEFAULT)
                KumlPngRenderer.toPng(
                    diagram = extracted.diagram,
                    model = extracted.model,
                    layoutResult = layoutResult,
                    theme = theme,
                    options = PngRenderOptions(widthPx = widthPx),
                )
            }
            is ExtractedDiagram.Sysml2 -> {
                val svg = renderSysml2Svg(extracted = extracted, theme = theme)
                KumlPngRenderer.toPng(svg = svg, options = PngRenderOptions(widthPx = widthPx))
            }
            is ExtractedDiagram.Bpmn -> {
                val svg = renderBpmnSvg(extracted = extracted, theme = theme)
                KumlPngRenderer.toPng(svg = svg, options = PngRenderOptions(widthPx = widthPx))
            }
            is ExtractedDiagram.Erm -> {
                val svg = renderErmSvg(extracted = extracted, theme = theme)
                KumlPngRenderer.toPng(svg = svg, options = PngRenderOptions(widthPx = widthPx))
            }
            is ExtractedDiagram.Ui -> {
                val svg = renderUiSvg(extracted = extracted, selection = uiSelection)
                KumlPngRenderer.toPng(svg = svg, options = PngRenderOptions(widthPx = widthPx))
            }
        }

    /** Display name used for `image::…[alt]` alt text and similar. */
    internal fun diagramName(extracted: ExtractedDiagram): String =
        when (extracted) {
            is ExtractedDiagram.Uml -> extracted.diagram.name
            is ExtractedDiagram.Blueprint -> extracted.diagram.name
            is ExtractedDiagram.C4 -> extracted.diagram.name
            is ExtractedDiagram.Sysml2 -> extracted.diagram.name
            is ExtractedDiagram.Bpmn -> extracted.diagram.name
            is ExtractedDiagram.Erm -> extracted.diagram.name
            is ExtractedDiagram.Ui -> extracted.model.name
        }

    /**
     * ERM rendering — mirrors `kuml-cli`'s `RenderPipeline.renderErm` (V3.4.2;
     * IDEF1X added in V3.4.5). Entities/relationships are laid out via the same
     * ELK engine as every other diagram family here; Chen expands attributes
     * and relationships into their own layout nodes (see [ErmChenLayoutBridge]'s
     * KDoc) and IDEF1X injects synthetic category-circle nodes (see
     * [ErmIdef1xLayoutBridge]'s KDoc), so both get their own bridge + size
     * provider before the shared ELK run. [ErmConstraintChecker] violations are
     * printed as warnings/errors to stderr but never block the render, same as
     * the CLI. Unlike the CLI's `--notation` flag, there is no per-block
     * notation override here — the notation comes from the script's own
     * `diagram(notation = …)`.
     */
    private fun renderErmSvg(
        extracted: ExtractedDiagram.Erm,
        theme: KumlTheme,
    ): String {
        val model = extracted.model
        val diagram = extracted.diagram

        val violations = ErmConstraintChecker().check(model)
        violations.forEach { v ->
            val prefix = if (v.severity == ErmViolationSeverity.ERROR) "ERM ERROR" else "ERM WARNING"
            System.err.println("[$prefix] ${v.elementId ?: "model"}: ${v.message}")
        }

        val notation = diagram.notation
        // V3.4.x — shared spacing constant (see ErmLayoutBridge.WIDENED_SPACING_HINTS's
        // KDoc); keeps Antora/handbook diagrams in sync with the CLI's rendering.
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
        val layoutResult = layoutEngine.layout(graph = graph, hints = hints)
        return try {
            KumlSvgRenderer.toSvg(model = model, diagram = diagram, layoutResult = layoutResult, theme = theme, notation = notation)
        } catch (e: IllegalArgumentException) {
            throw ScriptEvaluationException(message = e.message ?: "Unsupported ERM notation: $notation", cause = e)
        }
    }

    /**
     * SysML 2 dispatches per concrete diagram type — there is no generic
     * `toSvg(Sysml2Model, Sysml2Diagram, …)` overload, each of the eight
     * diagram kinds has its own `toSvg` overload (mirrors `RenderPipeline.renderSysml2`).
     */
    private fun renderSysml2Svg(
        extracted: ExtractedDiagram.Sysml2,
        theme: KumlTheme,
    ): String {
        val model = extracted.model
        return when (val diagram = extracted.diagram) {
            is BdDiagram -> {
                val layoutGraph = Sysml2LayoutBridge.toLayoutGraph(model = model, diagram = diagram)
                val layoutResult =
                    layoutEngine.layout(
                        graph = layoutGraph,
                        hints = Sysml2LayoutBridge.layoutHintsFor(model = model, diagram = diagram),
                    )
                KumlSvgRenderer.toSvg(model = model, diagram = diagram, layoutResult = layoutResult, theme = theme)
            }
            is IbdDiagram -> {
                val layoutGraph = Sysml2LayoutBridge.toLayoutGraph(model = model, diagram = diagram)
                val ibdHints = Sysml2LayoutBridge.layoutHintsFor(model = model, diagram = diagram)
                val layoutResult = layoutEngine.layout(graph = layoutGraph, hints = ibdHints)
                KumlSvgRenderer.toSvg(
                    model = model,
                    diagram = diagram,
                    layoutResult = layoutResult,
                    theme = theme,
                    // PAL Welle Y4: second layout with note room, only when the renderer asks for it.
                    relayout = { rooms -> layoutEngine.layout(graph = layoutGraph.withNoteRooms(rooms), hints = ibdHints) },
                )
            }
            is UcDiagram -> {
                val layoutGraph = Sysml2LayoutBridge.toLayoutGraph(model = model, diagram = diagram)
                val layoutResult =
                    layoutEngine.layout(
                        graph = layoutGraph,
                        hints = Sysml2LayoutBridge.layoutHintsFor(model = model, diagram = diagram),
                    )
                KumlSvgRenderer.toSvg(model = model, diagram = diagram, layoutResult = layoutResult, theme = theme)
            }
            is ReqDiagram -> {
                val layoutGraph = Sysml2LayoutBridge.toLayoutGraph(model = model, diagram = diagram)
                val layoutResult =
                    layoutEngine.layout(
                        graph = layoutGraph,
                        hints = Sysml2LayoutBridge.layoutHintsFor(model = model, diagram = diagram),
                    )
                KumlSvgRenderer.toSvg(model = model, diagram = diagram, layoutResult = layoutResult, theme = theme)
            }
            is StmDiagram -> {
                val layoutGraph = Sysml2LayoutBridge.toLayoutGraph(model = model, diagram = diagram)
                val layoutResult =
                    layoutEngine.layout(
                        graph = layoutGraph,
                        hints = Sysml2LayoutBridge.layoutHintsFor(model = model, diagram = diagram),
                    )
                KumlSvgRenderer.toSvg(model = model, diagram = diagram, layoutResult = layoutResult, theme = theme)
            }
            is ActDiagram -> {
                val layoutGraph = Sysml2LayoutBridge.toLayoutGraph(model = model, diagram = diagram)
                val layoutResult =
                    layoutEngine.layout(
                        graph = layoutGraph,
                        hints = Sysml2LayoutBridge.layoutHintsFor(model = model, diagram = diagram),
                    )
                KumlSvgRenderer.toSvg(model = model, diagram = diagram, layoutResult = layoutResult, theme = theme)
            }
            is SeqDiagram -> {
                val layoutGraph = Sysml2LayoutBridge.toLayoutGraph(model = model, diagram = diagram)
                val layoutResult =
                    layoutEngine.layout(
                        graph = layoutGraph,
                        hints = Sysml2LayoutBridge.layoutHintsFor(model = model, diagram = diagram),
                    )
                KumlSvgRenderer.toSvg(model = model, diagram = diagram, layoutResult = layoutResult, theme = theme)
            }
            is ParDiagram -> {
                val layoutGraph =
                    Sysml2LayoutBridge.toLayoutGraph(
                        model = model,
                        diagram = diagram,
                        sizeProvider = Sysml2LayoutBridge.parContentAwareSizeProvider(model),
                    )
                val layoutResult =
                    layoutEngine.layout(
                        graph = layoutGraph,
                        hints = Sysml2LayoutBridge.layoutHintsFor(model = model, diagram = diagram),
                    )
                KumlSvgRenderer.toSvg(model = model, diagram = diagram, layoutResult = layoutResult, theme = theme)
            }
            is dev.kuml.sysml2.Sysml2PackageDiagram -> {
                val layoutGraph = Sysml2LayoutBridge.toLayoutGraph(model = model, diagram = diagram)
                val layoutResult =
                    layoutEngine.layout(
                        graph = layoutGraph,
                        hints = Sysml2LayoutBridge.layoutHintsFor(model = model, diagram = diagram),
                    )
                KumlSvgRenderer.toSvg(model = model, diagram = diagram, layoutResult = layoutResult, theme = theme)
            }
        }
    }

    /**
     * BPMN dispatch, mirroring `kuml-cli`'s `RenderPipeline.renderBpmn`:
     * - [ProcessDiagram] projects onto a plain [KumlDiagram] (its flow nodes +
     *   sequence flows) and uses the generic `toSvg(KumlDiagram, …)` overload —
     *   there is no dedicated `toSvg(BpmnModel, ProcessDiagram, …)` overload.
     * - [CollaborationDiagram] / [ConversationDiagram] go through the shared ELK
     *   layout engine via [BpmnLayoutBridge].
     * - [ChoreographyDiagram] bypasses ELK entirely (deterministic grid layout).
     */
    private fun renderBpmnSvg(
        extracted: ExtractedDiagram.Bpmn,
        theme: KumlTheme,
    ): String {
        val model = extracted.model
        return when (val diagram = extracted.diagram) {
            is ProcessDiagram -> {
                val process = model.processes.firstOrNull { it.id == diagram.processId }
                val elements = process?.renderableElements() ?: emptyList()
                val kumlDiagram = KumlDiagram(name = diagram.name, type = DiagramType.BPMN_PROCESS, elements = elements)
                val layoutGraph =
                    BpmnLayoutBridge.toLayoutGraph(
                        model = model,
                        diagram = diagram,
                        sizeProvider = BpmnContentSizeProvider(model),
                    )
                val layoutResult: LayoutResult = layoutEngine.layout(graph = layoutGraph, hints = LayoutHints.DEFAULT)
                KumlSvgRenderer.toSvg(diagram = kumlDiagram, layoutResult = layoutResult, theme = theme)
            }
            is CollaborationDiagram -> {
                val layoutGraph =
                    BpmnLayoutBridge.toLayoutGraph(
                        model = model,
                        diagram = diagram,
                        sizeProvider = BpmnContentSizeProvider(model),
                    )
                val layoutResult: LayoutResult = layoutEngine.layout(graph = layoutGraph, hints = LayoutHints.DEFAULT)
                KumlSvgRenderer.toSvg(model = model, diagram = diagram, layoutResult = layoutResult, theme = theme)
            }
            is ConversationDiagram -> {
                val layoutGraph =
                    BpmnLayoutBridge.toLayoutGraph(
                        model = model,
                        diagram = diagram,
                        sizeProvider = BpmnContentSizeProvider(model),
                    )
                val layoutResult: LayoutResult = layoutEngine.layout(graph = layoutGraph, hints = LayoutHints.DEFAULT)
                KumlSvgRenderer.toSvg(model = model, diagram = diagram, layoutResult = layoutResult, theme = theme)
            }
            is ChoreographyDiagram -> {
                val layoutResult: LayoutResult = ChoreographyGridLayout.layout(model = model, diagram = diagram)
                KumlSvgRenderer.toSvg(model = model, diagram = diagram, layoutResult = layoutResult, theme = theme)
            }
        }
    }
}
