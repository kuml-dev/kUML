package dev.kuml.desktop.render

import dev.kuml.bpmn.model.ChoreographyDiagram
import dev.kuml.bpmn.model.CollaborationDiagram
import dev.kuml.bpmn.model.ConversationDiagram
import dev.kuml.bpmn.model.ProcessDiagram
import dev.kuml.cli.NoteChecks
import dev.kuml.cli.Severity
import dev.kuml.cli.ValidationService
import dev.kuml.core.model.DiagramType
import dev.kuml.core.model.KumlDiagram
import dev.kuml.core.script.DiagramExtractor
import dev.kuml.core.script.ExtractedDiagram
import dev.kuml.core.script.KumlScriptHost
import dev.kuml.core.script.ScriptEvaluationException
import dev.kuml.desktop.preview.isLatexCapable
import dev.kuml.desktop.simulation.isSimulatable
import dev.kuml.io.svg.KumlSvgRenderer
import dev.kuml.io.svg.SvgRenderOptions
import dev.kuml.io.svg.ui.UiRenderException
import dev.kuml.io.svg.ui.UiRendering
import dev.kuml.layout.KumlLayoutEngine
import dev.kuml.layout.LayoutEngineRegistry
import dev.kuml.layout.LayoutGraph
import dev.kuml.layout.LayoutHints
import dev.kuml.layout.LayoutResult
import dev.kuml.layout.bridge.C4ContentSizeProvider
import dev.kuml.layout.bridge.C4LayoutBridge
import dev.kuml.layout.bridge.DiagramLayoutSetup
import dev.kuml.layout.bridge.Sysml2LayoutBridge
import dev.kuml.layout.bridge.UmlLayoutBridge
import dev.kuml.layout.bridge.bpmn.BpmnContentSizeProvider
import dev.kuml.layout.bridge.bpmn.BpmnLayoutBridge
import dev.kuml.layout.bridge.bpmn.ChoreographyGridLayout
import dev.kuml.layout.bridge.erm.ErmRenderPlan
import dev.kuml.layout.bridge.layoutHintsFor
import dev.kuml.layout.bridge.note.NotePlacementMissCollector
import dev.kuml.layout.bridge.note.NoteUndrawnCollector
import dev.kuml.layout.bridge.withNoteRooms
import dev.kuml.layout.elk.ElkLayoutEngineProvider
import dev.kuml.layout.grid.GridLayoutEngineProvider
import dev.kuml.renderer.theme.core.KumlTheme
import dev.kuml.renderer.theme.core.ThemeRegistry
import dev.kuml.runtime.sysml2.Sysml2StateMachineAdapter
import dev.kuml.sysml2.ActDiagram
import dev.kuml.sysml2.BdDiagram
import dev.kuml.sysml2.IbdDiagram
import dev.kuml.sysml2.ParDiagram
import dev.kuml.sysml2.ReqDiagram
import dev.kuml.sysml2.SeqDiagram
import dev.kuml.sysml2.StmDiagram
import dev.kuml.sysml2.UcDiagram
import dev.kuml.uml.UmlState
import dev.kuml.uml.UmlStateMachine
import dev.kuml.uml.UmlVertex
import java.io.File
import kotlin.script.experimental.api.ResultWithDiagnostics
import kotlin.script.experimental.api.ScriptDiagnostic

/** Result of [DesktopRenderPipeline.prepareSimulation] — see its KDoc. */
internal sealed interface SimulationPrepareResult {
    data class Ready(
        val stateMachine: UmlStateMachine,
        val svg: String,
    ) : SimulationPrepareResult

    data class Unsupported(
        val message: String,
    ) : SimulationPrepareResult

    data class Failed(
        val message: String,
    ) : SimulationPrepareResult
}

/** One diagnostic of [DesktopRenderPipeline.validate]; [line]/[column] are 1-based when known. */
internal data class DesktopDiagnostic(
    val severity: String,
    val message: String,
    val line: Int? = null,
    val column: Int? = null,
)

/** Outcome of [DesktopRenderPipeline.validate]. */
internal data class DesktopValidationResult(
    val ok: Boolean,
    val diagnostics: List<DesktopDiagnostic>,
)

internal object DesktopRenderPipeline {
    /** Canvas padding of SysML-2 STM/ACT renders and of the simulation preview -- they must match. */
    private const val DIAGRAM_PADDING_PX = 64f

    /**
     * Evaluates [script] and extracts its diagram -- no layout, no SVG, no state change. Backs
     * the MCP `validate` tool; shares the evaluation entry point ([KumlScriptHost.eval]) with
     * [render], so a script is accepted here exactly when it would evaluate there.
     */
    fun validate(script: String): DesktopValidationResult =
        try {
            DesktopEngineInit.ensure()
            // The same service `kuml validate` uses: identical findings, with line and column.
            val findings = ValidationService.validate(script = script, fileName = "inline.kuml.kts")
            DesktopValidationResult(
                ok = findings.none { it.severity == Severity.ERROR },
                diagnostics =
                    findings.map {
                        DesktopDiagnostic(severity = it.severity.name, message = it.text(), line = it.line, column = it.column)
                    },
            )
        } catch (e: ScriptEvaluationException) {
            DesktopValidationResult(
                ok = false,
                diagnostics = listOf(DesktopDiagnostic(severity = "ERROR", message = e.message ?: "Script-Fehler")),
            )
        } catch (e: Exception) {
            DesktopValidationResult(
                ok = false,
                diagnostics = listOf(DesktopDiagnostic(severity = "ERROR", message = e.message ?: "Unerwarteter Fehler")),
            )
        }

    /** Shared eval → extract → theme → ELK-engine front for [render] and [prepareSimulation]. */
    private sealed interface PipelineContext {
        data class Ready(
            val extracted: ExtractedDiagram,
            val theme: KumlTheme,
            val elkEngine: KumlLayoutEngine,
        ) : PipelineContext

        data class Failure(
            val message: String,
        ) : PipelineContext
    }

    /**
     * Evaluates [script], extracts its diagram, and resolves [themeName] + the ELK engine —
     * the front half every render (and simulation start) needs, factored out once so [render]
     * and [prepareSimulation] never duplicate the eval/extract/theme-lookup logic (Rams:
     * "nicht zweimal fast gleich").
     */
    private fun prepare(
        script: String,
        themeName: String,
    ): PipelineContext {
        DesktopEngineInit.ensure()
        val evalResult = KumlScriptHost.eval(code = script)
        val errors = evalResult.reports.filter { it.severity == ScriptDiagnostic.Severity.ERROR }
        if (errors.isNotEmpty() || evalResult is ResultWithDiagnostics.Failure) {
            val msg = errors.joinToString("\n") { it.message }
            return PipelineContext.Failure(msg.ifBlank { "Script-Auswertung fehlgeschlagen" })
        }
        val success =
            evalResult as? ResultWithDiagnostics.Success
                ?: return PipelineContext.Failure("Kein Ergebnis aus dem Script")

        val extracted =
            DiagramExtractor.extractAny(
                returnValue = success.value.returnValue,
                input = File("inline.kuml.kts"),
            )

        val theme =
            ThemeRegistry.get(themeName)
                ?: ThemeRegistry.get("kuml")
                ?: return PipelineContext.Failure("Theme '$themeName' nicht gefunden")

        val elkEngine =
            LayoutEngineRegistry.get("elk.layered")
                ?: return PipelineContext.Failure("ELK-Layout-Engine nicht verfügbar")

        return PipelineContext.Ready(extracted = extracted, theme = theme, elkEngine = elkEngine)
    }

    /**
     * Everything a diagram branch of [render] needs besides the diagram itself: theme, ELK engine
     * and the two [SvgRenderOptions] flavours, so every branch applies the watermark toggle
     * uniformly.
     */
    private class RenderEnv(
        val theme: KumlTheme,
        val elkEngine: KumlLayoutEngine,
        watermark: Boolean,
    ) {
        /** Default options. */
        val svgOptions = SvgRenderOptions(watermark = watermark)

        /**
         * Wider canvas padding for SysML-2 STM and ACT. Must stay identical to the padding of the
         * simulation preview ([DIAGRAM_PADDING_PX]), otherwise the preview jumps when a simulation
         * starts.
         */
        val paddingOptions = SvgRenderOptions(paddingPx = DIAGRAM_PADDING_PX, watermark = watermark)

        /** `KUML-LAYOUT-*` findings of the diagram's `layout { }` block, shown next to the other warnings. */
        val layoutFindings: MutableList<String> = mutableListOf()

        /**
         * Lays [graph] out with ELK and passes the result to [render] -- the step every ELK-based branch repeats.
         * With a [kind] the diagram's `layout { }` block ([spec]) is applied exactly as `kuml render` does (PAL 2B-b).
         */
        fun layoutThenRender(
            graph: LayoutGraph,
            hints: LayoutHints = LayoutHints.DEFAULT,
            spec: dev.kuml.core.model.layout.LayoutSpec? = null,
            kind: dev.kuml.layout.bridge.SpecDiagramKind? = null,
            diagramName: String? = null,
            engine: dev.kuml.layout.KumlLayoutEngine = elkEngine,
            render: (LayoutResult) -> String,
        ): String {
            if (kind == null) return render(engine.layout(graph = graph, hints = hints))
            val outcome =
                dev.kuml.layout.bridge.LayoutSpecRunner
                    .layout(engine = engine, graph = graph, hints = hints, spec = spec, kind = kind, diagramName = diagramName)
            layoutFindings += outcome.findings.map { "[${it.code}] ${it.message}" }
            return render(outcome.result)
        }

        /** PAL Welle Y4: a second layout of [graph] (with note room) whose findings are not collected; the first layout's stand. */
        fun layoutQuietly(
            graph: LayoutGraph,
            hints: LayoutHints,
            spec: dev.kuml.core.model.layout.LayoutSpec?,
            kind: dev.kuml.layout.bridge.SpecDiagramKind,
            diagramName: String?,
        ): LayoutResult =
            dev.kuml.layout.bridge.LayoutSpecRunner
                .layout(engine = elkEngine, graph = graph, hints = hints, spec = spec, kind = kind, diagramName = diagramName)
                .result
    }

    fun render(
        script: String,
        themeName: String,
        watermark: Boolean = false,
    ): DesktopRenderResult {
        return try {
            val ctx =
                when (val prepared = prepare(script = script, themeName = themeName)) {
                    is PipelineContext.Failure -> return DesktopRenderResult.Error(prepared.message)
                    is PipelineContext.Ready -> prepared
                }
            val uiModel = (ctx.extracted as? ExtractedDiagram.Ui)?.model
            if (uiModel != null) return renderUi(model = uiModel)
            val env = RenderEnv(theme = ctx.theme, elkEngine = ctx.elkEngine, watermark = watermark)
            // The collector gathers the notes the diagram declared but did not draw (KUML-NOTE-W002).
            val (rendered, undrawn) =
                NoteUndrawnCollector.collecting {
                    NotePlacementMissCollector.collecting { renderSvg(extracted = ctx.extracted, env = env) }
                }
            val svg = rendered.first
            val undrawnWarnings =
                (
                    NoteChecks.undrawn(undrawn = undrawn, alreadyReported = NoteChecks.of(extracted = ctx.extracted)) +
                        NoteChecks.placementMisses(rendered.second)
                ).map { "[${it.code}] ${it.message}" }
            DesktopRenderResult.Svg(
                svg = svg,
                simulatable = isSimulatable(ctx.extracted),
                latexCapable = isLatexCapable(ctx.extracted),
                warnings =
                    ValidationService
                        .findingsOf(ctx.extracted)
                        .filter { !it.code.startsWith("KUML-LAYOUT") }
                        .map { it.text() } + undrawnWarnings + env.layoutFindings,
            )
        } catch (e: ScriptEvaluationException) {
            DesktopRenderResult.Error(e.message ?: "Script-Fehler")
        } catch (e: Exception) {
            DesktopRenderResult.Error(e.message ?: "Unerwarteter Fehler")
        }
    }

    /** SVG of [extracted]. */
    private fun renderSvg(
        extracted: ExtractedDiagram,
        env: RenderEnv,
    ): String =
        when (extracted) {
            is ExtractedDiagram.Uml -> renderUml(extracted = extracted, env = env)
            is ExtractedDiagram.C4 -> renderC4(extracted = extracted, env = env)
            is ExtractedDiagram.Sysml2 -> renderSysml2(extracted = extracted, env = env)
            is ExtractedDiagram.Bpmn -> renderBpmn(extracted = extracted, env = env)
            // V3.1.24: Blueprint / Journey-Map — no ELK, deterministic grid.
            //
            // KNOWN GAP (V3.7.4, design review P9): this overload of KumlSvgRenderer.toSvg
            // does not accept an SvgRenderOptions at all -- BlueprintGridSvg builds its
            // own <svg> root directly instead of going through SvgDocument.render, so the
            // watermark cannot be threaded through here. Same limitation the CLI's
            // RenderPipeline.renderBlueprint has documented since V3.1.24. `theme` IS now
            // passed through, though -- it was previously silently dropped (falling back
            // to PlainTheme()) even though a theme change elsewhere in this file already
            // re-triggers this render path; see P6's KDoc.
            is ExtractedDiagram.Blueprint ->
                KumlSvgRenderer.toSvg(model = extracted.model, diagram = extracted.diagram, theme = env.theme)
            is ExtractedDiagram.Erm -> renderErm(extracted = extracted, env = env)
            // ADR-0019 1d-3a: wireframes are handled in render() before this point (they bring their own theme).
            is ExtractedDiagram.Ui -> error("UI wireframes are rendered by renderUi")
        }

    /**
     * UI wireframe preview (ADR-0019 wave 1d-3a): validation errors become an error result, otherwise the first
     * screen is shown; the notes (what is not shown) and the layout/renderer warnings go to the warnings panel.
     * The UML theme does not apply; there is no LaTeX export and no simulation.
     */
    private fun renderUi(model: dev.kuml.ui.UiModel): DesktopRenderResult =
        try {
            UiRendering.requireRenderable(model = model)
            val (svg, out) = UiRendering.singleSvg(model = model)
            DesktopRenderResult.Svg(
                svg = svg,
                simulatable = false,
                latexCapable = false,
                warnings = out.notes + out.warnings.map { "[${it.code}] ${UiRendering.sanitize(text = it.message)}" },
            )
        } catch (e: UiRenderException) {
            DesktopRenderResult.Error(e.message ?: "UI rendering failed")
        }

    /** The desktop ELK engine, unless the diagram metadata names another one. */
    private fun umlEngine(
        setup: DiagramLayoutSetup,
        default: dev.kuml.layout.KumlLayoutEngine,
    ): dev.kuml.layout.KumlLayoutEngine {
        if (setup.isDefaultEngine || setup.engineId == default.id) return default
        if (LayoutEngineRegistry.ids().isEmpty()) {
            LayoutEngineRegistry.register(ElkLayoutEngineProvider())
            LayoutEngineRegistry.register(GridLayoutEngineProvider())
        }
        return setup.engine()
    }

    private fun renderUml(
        extracted: ExtractedDiagram.Uml,
        env: RenderEnv,
    ): String {
        // UML-0024: same hints, sizes and engine choice as `kuml render`.
        val setup = DiagramLayoutSetup.derive(diagram = extracted.diagram)
        return env.layoutThenRender(
            graph = UmlLayoutBridge.toLayoutGraph(diagram = extracted.diagram, sizeProvider = setup.sizeProvider),
            hints = setup.hints,
            spec = extracted.diagram.layout,
            kind = setup.specKind,
            diagramName = extracted.diagram.name,
            engine = umlEngine(setup = setup, default = env.elkEngine),
        ) { layout ->
            KumlSvgRenderer.toSvg(diagram = extracted.diagram, layoutResult = layout, theme = env.theme, options = env.svgOptions)
        }
    }

    /** ERM: the shared [ErmRenderPlan] picks the notation-specific graph; layout and SVG as for the other families. */
    private fun renderErm(
        extracted: ExtractedDiagram.Erm,
        env: RenderEnv,
    ): String {
        val plan = ErmRenderPlan.of(model = extracted.model, diagram = extracted.diagram)
        return env.layoutThenRender(
            graph = plan.graph,
            hints = plan.hints,
            spec = extracted.diagram.layout,
            kind = dev.kuml.layout.bridge.SpecDiagramKind.ERM,
            diagramName = extracted.diagram.name,
        ) { layout ->
            KumlSvgRenderer.toSvg(
                model = extracted.model,
                diagram = extracted.diagram,
                layoutResult = layout,
                theme = env.theme,
                options = env.svgOptions,
                notation = plan.notation,
            )
        }
    }

    private fun renderC4(
        extracted: ExtractedDiagram.C4,
        env: RenderEnv,
    ): String {
        val graph =
            C4LayoutBridge.toLayoutGraph(
                diagram = extracted.diagram,
                model = extracted.model,
                sizeProvider = C4ContentSizeProvider(model = extracted.model),
            )
        return env.layoutThenRender(
            graph = graph,
            spec = extracted.diagram.layout,
            kind = dev.kuml.layout.bridge.SpecDiagramKind.C4,
            diagramName = extracted.diagram.name,
        ) { layout ->
            KumlSvgRenderer.toSvg(
                diagram = extracted.diagram,
                model = extracted.model,
                layoutResult = layout,
                theme = env.theme,
                options = env.svgOptions,
            )
        }
    }

    /**
     * The `Sysml2LayoutBridge.toLayoutGraph` and `KumlSvgRenderer.toSvg` overloads are per diagram
     * type, so each branch has to name its own type; everything else (ELK call, theme, options)
     * is shared. STM and ACT use [RenderEnv.paddingOptions], all others [RenderEnv.svgOptions].
     */
    private fun renderSysml2(
        extracted: ExtractedDiagram.Sysml2,
        env: RenderEnv,
    ): String {
        val model = extracted.model
        return when (val diagram = extracted.diagram) {
            is BdDiagram ->
                env.layoutThenRender(
                    graph = Sysml2LayoutBridge.toLayoutGraph(model = model, diagram = diagram),
                    hints = Sysml2LayoutBridge.layoutHintsFor(model = model, diagram = diagram),
                    spec = diagram.layout,
                    kind =
                        dev.kuml.layout.bridge.SpecDiagramKinds
                            .of(diagram),
                    diagramName = diagram.name,
                ) {
                    KumlSvgRenderer.toSvg(model = model, diagram = diagram, layoutResult = it, theme = env.theme, options = env.svgOptions)
                }
            is IbdDiagram -> {
                val ibdGraph = Sysml2LayoutBridge.toLayoutGraph(model = model, diagram = diagram)
                val ibdHints = Sysml2LayoutBridge.layoutHintsFor(model = model, diagram = diagram)
                val ibdKind =
                    dev.kuml.layout.bridge.SpecDiagramKinds
                        .of(diagram)
                env.layoutThenRender(
                    graph = ibdGraph,
                    hints = ibdHints,
                    spec = diagram.layout,
                    kind = ibdKind,
                    diagramName = diagram.name,
                ) {
                    KumlSvgRenderer.toSvg(
                        model = model,
                        diagram = diagram,
                        layoutResult = it,
                        theme = env.theme,
                        options = env.svgOptions,
                        // PAL Welle Y4: second layout with note room, only when the renderer asks for it.
                        relayout = { rooms ->
                            env.layoutQuietly(
                                graph = ibdGraph.withNoteRooms(rooms),
                                hints = ibdHints,
                                spec = diagram.layout,
                                kind = ibdKind,
                                diagramName = diagram.name,
                            )
                        },
                    )
                }
            }
            is UcDiagram ->
                env.layoutThenRender(
                    graph = Sysml2LayoutBridge.toLayoutGraph(model = model, diagram = diagram),
                    hints = Sysml2LayoutBridge.layoutHintsFor(model = model, diagram = diagram),
                    spec = diagram.layout,
                    kind =
                        dev.kuml.layout.bridge.SpecDiagramKinds
                            .of(diagram),
                    diagramName = diagram.name,
                ) {
                    KumlSvgRenderer.toSvg(model = model, diagram = diagram, layoutResult = it, theme = env.theme, options = env.svgOptions)
                }
            is ReqDiagram ->
                env.layoutThenRender(
                    graph = Sysml2LayoutBridge.toLayoutGraph(model = model, diagram = diagram),
                    hints = Sysml2LayoutBridge.layoutHintsFor(model = model, diagram = diagram),
                    spec = diagram.layout,
                    kind =
                        dev.kuml.layout.bridge.SpecDiagramKinds
                            .of(diagram),
                    diagramName = diagram.name,
                ) {
                    KumlSvgRenderer.toSvg(model = model, diagram = diagram, layoutResult = it, theme = env.theme, options = env.svgOptions)
                }
            is StmDiagram ->
                env.layoutThenRender(
                    graph = Sysml2LayoutBridge.toLayoutGraph(model = model, diagram = diagram),
                    hints = Sysml2LayoutBridge.layoutHintsFor(model = model, diagram = diagram),
                    spec = diagram.layout,
                    kind =
                        dev.kuml.layout.bridge.SpecDiagramKinds
                            .of(diagram),
                    diagramName = diagram.name,
                ) {
                    KumlSvgRenderer.toSvg(
                        model = model,
                        diagram = diagram,
                        layoutResult = it,
                        theme = env.theme,
                        options = env.paddingOptions,
                    )
                }
            is ActDiagram ->
                env.layoutThenRender(
                    graph = Sysml2LayoutBridge.toLayoutGraph(model = model, diagram = diagram),
                    hints = Sysml2LayoutBridge.layoutHintsFor(model = model, diagram = diagram),
                    spec = diagram.layout,
                    kind =
                        dev.kuml.layout.bridge.SpecDiagramKinds
                            .of(diagram),
                    diagramName = diagram.name,
                ) {
                    KumlSvgRenderer.toSvg(
                        model = model,
                        diagram = diagram,
                        layoutResult = it,
                        theme = env.theme,
                        options = env.paddingOptions,
                    )
                }
            is SeqDiagram ->
                env.layoutThenRender(
                    graph = Sysml2LayoutBridge.toLayoutGraph(model = model, diagram = diagram),
                    hints = Sysml2LayoutBridge.layoutHintsFor(model = model, diagram = diagram),
                    spec = diagram.layout,
                    kind =
                        dev.kuml.layout.bridge.SpecDiagramKinds
                            .of(diagram),
                    diagramName = diagram.name,
                ) {
                    KumlSvgRenderer.toSvg(model = model, diagram = diagram, layoutResult = it, theme = env.theme, options = env.svgOptions)
                }
            is ParDiagram ->
                env.layoutThenRender(
                    graph = Sysml2LayoutBridge.toLayoutGraph(model = model, diagram = diagram),
                    hints = Sysml2LayoutBridge.layoutHintsFor(model = model, diagram = diagram),
                    spec = diagram.layout,
                    kind =
                        dev.kuml.layout.bridge.SpecDiagramKinds
                            .of(diagram),
                    diagramName = diagram.name,
                ) {
                    // PAL 2C-b3: binding labels without a free spot are reported as KUML-LAYOUT-W005.
                    env.layoutFindings +=
                        Sysml2LayoutBridge
                            .parLabelWarnings(KumlSvgRenderer.parLabelPlan(model = model, diagram = diagram, layoutResult = it))
                            .map { f -> "[${f.code}] ${f.message}" }
                    KumlSvgRenderer.toSvg(model = model, diagram = diagram, layoutResult = it, theme = env.theme, options = env.svgOptions)
                }
            is dev.kuml.sysml2.Sysml2PackageDiagram ->
                env.layoutThenRender(
                    graph = Sysml2LayoutBridge.toLayoutGraph(model = model, diagram = diagram),
                    hints = Sysml2LayoutBridge.layoutHintsFor(model = model, diagram = diagram),
                    spec = diagram.layout,
                    kind =
                        dev.kuml.layout.bridge.SpecDiagramKinds
                            .of(diagram),
                    diagramName = diagram.name,
                ) {
                    KumlSvgRenderer.toSvg(model = model, diagram = diagram, layoutResult = it, theme = env.theme, options = env.svgOptions)
                }
        }
    }

    private fun renderBpmn(
        extracted: ExtractedDiagram.Bpmn,
        env: RenderEnv,
    ): String {
        val model = extracted.model
        // Only the ELK-based branches need it; the choreography grid layout does not.
        val sizeProvider by lazy { BpmnContentSizeProvider(model) }
        return when (val diagram = extracted.diagram) {
            is ProcessDiagram -> {
                // A process diagram renders as a plain KumlDiagram of the process' own elements.
                val process = model.processes.firstOrNull { it.id == diagram.processId }
                val elements =
                    if (process != null) {
                        process.flowNodes + process.sequenceFlows + process.dataObjects
                    } else {
                        emptyList()
                    }
                val kumlDiagram = KumlDiagram(name = diagram.name, type = DiagramType.BPMN_PROCESS, elements = elements)
                env.layoutThenRender(
                    graph = BpmnLayoutBridge.toLayoutGraph(model = model, diagram = diagram, sizeProvider = sizeProvider),
                ) { layout ->
                    KumlSvgRenderer.toSvg(diagram = kumlDiagram, layoutResult = layout, theme = env.theme, options = env.svgOptions)
                }
            }
            is CollaborationDiagram ->
                env.layoutThenRender(
                    graph = BpmnLayoutBridge.toLayoutGraph(model = model, diagram = diagram, sizeProvider = sizeProvider),
                ) { layout ->
                    KumlSvgRenderer.toSvg(
                        model = model,
                        diagram = diagram,
                        layoutResult = layout,
                        theme = env.theme,
                        options = env.svgOptions,
                    )
                }
            // V3.2.2 — Choreography bypasses ELK entirely: deterministic custom grid layout.
            is ChoreographyDiagram ->
                KumlSvgRenderer.toSvg(
                    model = model,
                    diagram = diagram,
                    layoutResult = ChoreographyGridLayout.layout(model = model, diagram = diagram),
                    theme = env.theme,
                    options = env.svgOptions,
                )
            is ConversationDiagram ->
                env.layoutThenRender(
                    graph = BpmnLayoutBridge.toLayoutGraph(model = model, diagram = diagram, sizeProvider = sizeProvider),
                ) { layout ->
                    KumlSvgRenderer.toSvg(
                        model = model,
                        diagram = diagram,
                        layoutResult = layout,
                        theme = env.theme,
                        options = env.svgOptions,
                    )
                }
        }
    }

    /**
     * Prepares a live simulation session for [script]: evaluates it, extracts a
     * [UmlStateMachine] (UML STATE diagram, or SysML-2 STM translated via
     * [Sysml2StateMachineAdapter]), lays it out exactly like [render] would, and renders one
     * SVG with EVERY vertex's highlight ring present but hidden
     * ([SvgRenderOptions.preparedHighlightVertexIds]) — the desktop then flips rings
     * visible/invisible per simulation step via a DOM patch instead of re-rendering.
     *
     * `paddingPx = DIAGRAM_PADDING_PX` for the SysML-2 STM path is INTENTIONAL and must stay identical to the
     * [RenderEnv.paddingOptions] used by the regular STM branch of [render] — otherwise the preview jumps when a
     * simulation starts (see the render pipeline's own `paddingOpts` comment).
     *
     * `watermark` is always `false` here regardless of the app's watermark setting — a
     * simulation session is a working view, not an export (see plan §7.2).
     */
    fun prepareSimulation(
        script: String,
        themeName: String,
    ): SimulationPrepareResult =
        try {
            when (val ctx = prepare(script = script, themeName = themeName)) {
                is PipelineContext.Failure -> SimulationPrepareResult.Failed(ctx.message)
                is PipelineContext.Ready -> prepareSimulationFromContext(ctx)
            }
        } catch (e: ScriptEvaluationException) {
            SimulationPrepareResult.Failed(e.message ?: "Script-Fehler")
        } catch (e: Exception) {
            SimulationPrepareResult.Failed(e.message ?: "Unerwarteter Fehler")
        }

    private fun prepareSimulationFromContext(ctx: PipelineContext.Ready): SimulationPrepareResult {
        val theme = ctx.theme
        val elkEngine = ctx.elkEngine
        return when (val extracted = ctx.extracted) {
            is ExtractedDiagram.Uml -> {
                if (extracted.diagram.type != DiagramType.STATE) {
                    return SimulationPrepareResult.Unsupported("diagram type is not simulatable")
                }
                val sm =
                    extracted.diagram.elements
                        .filterIsInstance<UmlStateMachine>()
                        .firstOrNull()
                        ?: return SimulationPrepareResult.Failed("STATE diagram has no UmlStateMachine element")
                // UML-0024: the simulated picture uses the same layout as the rendered one.
                val setup = DiagramLayoutSetup.derive(diagram = extracted.diagram)
                val layout = setup.layout(diagram = extracted.diagram, engine = umlEngine(setup = setup, default = elkEngine)).result
                val svg =
                    KumlSvgRenderer.toSvg(
                        diagram = extracted.diagram,
                        layoutResult = layout,
                        theme = theme,
                        options =
                            SvgRenderOptions(
                                watermark = false,
                                preparedHighlightVertexIds = allVertexIds(sm),
                                preparedHighlightEdgeIds = sm.transitions.map { it.id }.toSet(),
                            ),
                    )
                SimulationPrepareResult.Ready(stateMachine = sm, svg = svg)
            }
            is ExtractedDiagram.Sysml2 -> {
                val diagram = extracted.diagram
                if (diagram !is StmDiagram) return SimulationPrepareResult.Unsupported("diagram type is not simulatable")
                val model = extracted.model
                // Wave A2 simulates composite states, regions, all pseudo-states, timers and prose guards;
                // only a state machine the structural checker rejects is refused (the adapter names the
                // checker code). Surface its message as a Failed start so the editor shows it.
                val sm =
                    try {
                        Sysml2StateMachineAdapter.toUmlStateMachine(model = model, diagram = diagram)
                    } catch (ex: IllegalStateException) {
                        return SimulationPrepareResult.Failed(ex.message ?: "state machine is not simulatable")
                    }
                // Same `layout { }` handling as the render path, so the preview does not jump when a simulation starts.
                val layout =
                    dev.kuml.layout.bridge.LayoutSpecRunner
                        .layout(
                            engine = elkEngine,
                            graph = Sysml2LayoutBridge.toLayoutGraph(model = model, diagram = diagram),
                            hints = Sysml2LayoutBridge.layoutHintsFor(model = model, diagram = diagram),
                            spec = diagram.layout,
                            kind =
                                dev.kuml.layout.bridge.SpecDiagramKinds
                                    .of(diagram),
                            diagramName = diagram.name,
                        ).result
                val svg =
                    KumlSvgRenderer.toSvg(
                        model = model,
                        diagram = diagram,
                        layoutResult = layout,
                        theme = theme,
                        options =
                            SvgRenderOptions(
                                paddingPx = DIAGRAM_PADDING_PX,
                                watermark = false,
                                preparedHighlightVertexIds = allVertexIds(sm),
                                preparedHighlightEdgeIds = sm.transitions.map { it.id }.toSet(),
                            ),
                    )
                SimulationPrepareResult.Ready(stateMachine = sm, svg = svg)
            }
            else -> SimulationPrepareResult.Unsupported("diagram type is not simulatable")
        }
    }

    /** Recursively collects every vertex ID in [sm], including nested [UmlState.substates]. */
    private fun allVertexIds(sm: UmlStateMachine): Set<String> {
        val ids = mutableSetOf<String>()

        fun collect(vertices: List<UmlVertex>) {
            for (v in vertices) {
                ids += v.id
                if (v is UmlState && v.substates.isNotEmpty()) collect(v.substates)
                if (v is UmlState) v.regions.forEach { collect(it.vertices) }
            }
        }
        collect(sm.vertices)
        return ids
    }
}
