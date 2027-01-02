package dev.kuml.desktop.render

import dev.kuml.cli.NoteChecks
import dev.kuml.cli.Severity
import dev.kuml.cli.ValidationService
import dev.kuml.core.model.DiagramType
import dev.kuml.core.script.DiagramExtractor
import dev.kuml.core.script.ExtractedDiagram
import dev.kuml.core.script.KumlScriptHost
import dev.kuml.core.script.ScriptEvaluationException
import dev.kuml.desktop.preview.isLatexCapable
import dev.kuml.desktop.simulation.isSimulatable
import dev.kuml.layout.bridge.LayoutSpecFinding
import dev.kuml.layout.bridge.note.NotePlacementMissCollector
import dev.kuml.layout.bridge.note.NoteUndrawnCollector
import dev.kuml.render.DiagramEmitter
import dev.kuml.render.DiagramPreparation
import dev.kuml.render.ExtractedDiagramRenderer
import dev.kuml.render.RenderOutput
import dev.kuml.render.RenderRequest
import dev.kuml.renderer.theme.core.KumlTheme
import dev.kuml.renderer.theme.core.ThemeRegistry
import dev.kuml.runtime.sysml2.Sysml2StateMachineAdapter
import dev.kuml.sysml2.StmDiagram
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

    /** Shared eval → extract → theme front for [render] and [prepareSimulation]. */
    private sealed interface PipelineContext {
        data class Ready(
            val extracted: ExtractedDiagram,
            val theme: KumlTheme,
        ) : PipelineContext

        data class Failure(
            val message: String,
        ) : PipelineContext
    }

    /**
     * Evaluates [script], extracts its diagram and resolves [themeName] — the front half every render (and
     * simulation start) needs, factored out once so [render] and [prepareSimulation] never duplicate the
     * eval/extract/theme-lookup logic (Rams: "nicht zweimal fast gleich").
     */
    private fun evaluate(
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

        return PipelineContext.Ready(extracted = extracted, theme = theme)
    }

    fun render(
        script: String,
        themeName: String,
        watermark: Boolean = false,
        uiArtefact: String? = null,
    ): DesktopRenderResult {
        return try {
            val ctx =
                when (val evaluated = evaluate(script = script, themeName = themeName)) {
                    is PipelineContext.Failure -> return DesktopRenderResult.Error(evaluated.message)
                    is PipelineContext.Ready -> evaluated
                }
            val extracted = ctx.extracted
            if (extracted is ExtractedDiagram.Ui) return renderUi(extracted = extracted, theme = ctx.theme, uiArtefact = uiArtefact)
            // The collector gathers the notes the diagram declared but did not draw (KUML-NOTE-W002). Preparing AND
            // drawing run inside: the IBD re-layout for notes only happens while drawing.
            val (rendered, undrawn) =
                NoteUndrawnCollector.collecting {
                    NotePlacementMissCollector.collecting { draw(extracted = extracted, theme = ctx.theme, watermark = watermark) }
                }
            val drawing = rendered.first
            val undrawnWarnings =
                (
                    NoteChecks.undrawn(undrawn = undrawn, alreadyReported = NoteChecks.of(extracted = extracted)) +
                        NoteChecks.placementMisses(rendered.second)
                ).map { "[${it.code}] ${it.message}" }
            DesktopRenderResult.Svg(
                svg = drawing.svg,
                simulatable = isSimulatable(extracted),
                latexCapable = isLatexCapable(extracted),
                warnings =
                    ValidationService
                        .findingsOf(extracted)
                        .filter { !it.code.startsWith("KUML-LAYOUT") }
                        .map { it.text() } +
                        undrawnWarnings +
                        drawing.layoutFindings.map { "[${it.code}] ${it.message}" },
            )
        } catch (e: ScriptEvaluationException) {
            DesktopRenderResult.Error(e.message ?: "Script-Fehler")
        } catch (e: Exception) {
            DesktopRenderResult.Error(e.message ?: "Unerwarteter Fehler")
        }
    }

    /** SVG of a laid-out diagram plus the `KUML-LAYOUT-*` findings of the preparation. */
    private class Drawing(
        val svg: String,
        val layoutFindings: List<LayoutSpecFinding>,
    )

    /**
     * The same layout stage as `kuml render` ([DiagramPreparation]). ERM diagrams with structural errors are drawn
     * anyway and BPMN display warnings are not logged. Blueprint/Journey diagrams keep the desktop theme.
     */
    private fun draw(
        extracted: ExtractedDiagram,
        theme: KumlTheme,
        watermark: Boolean,
    ): Drawing {
        val prepared =
            DiagramPreparation.prepare(
                extracted = extracted,
                watermark = watermark,
                blockOnErmErrors = false,
                logDisplayWarnings = false,
            )
        return Drawing(
            svg = DiagramEmitter.svg(prepared = prepared, theme = theme, themeBlueprint = true),
            layoutFindings = prepared.layoutFindings,
        )
    }

    /**
     * UI wireframe preview (ADR-0019 wave 1d-3a): validation errors become an error result (the message of the
     * `RenderUnsupportedException`), otherwise exactly one view is shown: [uiArtefact] (a catalog key), else the base
     * screen of that key, else the first screen. The catalog of all views and the layout warnings go to
     * [DesktopRenderResult.Svg.ui]. The UML theme does not apply; there is no LaTeX export and no simulation.
     */
    private fun renderUi(
        extracted: ExtractedDiagram.Ui,
        theme: KumlTheme,
        uiArtefact: String?,
    ): DesktopRenderResult {
        val view =
            ExtractedDiagramRenderer.renderUiView(extracted = extracted, wantedKey = uiArtefact, request = RenderRequest(theme = theme))
        val out = view.output as RenderOutput.Svg
        return DesktopRenderResult.Svg(
            svg = out.svg,
            simulatable = false,
            latexCapable = false,
            warnings = out.notes,
            ui = UiViewInfo(catalog = view.catalog, shownKey = view.shown?.key, warnings = out.notes),
        )
    }

    /**
     * Prepares a live simulation session for [script]: evaluates it, extracts a
     * [UmlStateMachine] (UML STATE diagram, or SysML-2 STM translated via
     * [Sysml2StateMachineAdapter]), lays it out exactly like [render] does ([DiagramPreparation]), and renders one
     * SVG with EVERY vertex's highlight ring present but hidden
     * ([dev.kuml.io.svg.SvgRenderOptions.preparedHighlightVertexIds]) — the desktop then flips rings
     * visible/invisible per simulation step via a DOM patch instead of re-rendering.
     *
     * The canvas padding comes from the prepared diagram, so the preview does not jump when a simulation starts.
     *
     * `watermark` is always `false` here regardless of the app's watermark setting — a
     * simulation session is a working view, not an export (see plan §7.2).
     */
    fun prepareSimulation(
        script: String,
        themeName: String,
    ): SimulationPrepareResult =
        try {
            when (val ctx = evaluate(script = script, themeName = themeName)) {
                is PipelineContext.Failure -> SimulationPrepareResult.Failed(ctx.message)
                is PipelineContext.Ready -> prepareSimulationFromContext(ctx)
            }
        } catch (e: ScriptEvaluationException) {
            SimulationPrepareResult.Failed(e.message ?: "Script-Fehler")
        } catch (e: Exception) {
            SimulationPrepareResult.Failed(e.message ?: "Unerwarteter Fehler")
        }

    /** Checks whether the diagram can be simulated (before any layout), then draws the prepared base SVG. */
    private fun prepareSimulationFromContext(ctx: PipelineContext.Ready): SimulationPrepareResult {
        val extracted = ctx.extracted
        val sm =
            when (extracted) {
                is ExtractedDiagram.Uml -> {
                    if (extracted.diagram.type != DiagramType.STATE) {
                        return SimulationPrepareResult.Unsupported("diagram type is not simulatable")
                    }
                    extracted.diagram.elements
                        .filterIsInstance<UmlStateMachine>()
                        .firstOrNull()
                        ?: return SimulationPrepareResult.Failed("STATE diagram has no UmlStateMachine element")
                }
                is ExtractedDiagram.Sysml2 -> {
                    val diagram = extracted.diagram
                    if (diagram !is StmDiagram) return SimulationPrepareResult.Unsupported("diagram type is not simulatable")
                    // Wave A2 simulates composite states, regions, all pseudo-states, timers and prose guards;
                    // only a state machine the structural checker rejects is refused (the adapter names the
                    // checker code). Surface its message as a Failed start so the editor shows it.
                    try {
                        Sysml2StateMachineAdapter.toUmlStateMachine(model = extracted.model, diagram = diagram)
                    } catch (ex: IllegalStateException) {
                        return SimulationPrepareResult.Failed(ex.message ?: "state machine is not simulatable")
                    }
                }
                else -> return SimulationPrepareResult.Unsupported("diagram type is not simulatable")
            }
        return SimulationPrepareResult.Ready(
            stateMachine = sm,
            svg = simulationSvg(extracted = extracted, theme = ctx.theme, sm = sm),
        )
    }

    /** Base SVG of a simulation: every vertex ring and transition overlay is present but hidden, no watermark. */
    private fun simulationSvg(
        extracted: ExtractedDiagram,
        theme: KumlTheme,
        sm: UmlStateMachine,
    ): String {
        val prepared = DiagramPreparation.prepare(extracted = extracted)
        return DiagramEmitter.svg(
            prepared = prepared,
            theme = theme,
            options =
                prepared.svgOptions.copy(
                    preparedHighlightVertexIds = allVertexIds(sm),
                    preparedHighlightEdgeIds = sm.transitions.map { it.id }.toSet(),
                ),
        )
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
