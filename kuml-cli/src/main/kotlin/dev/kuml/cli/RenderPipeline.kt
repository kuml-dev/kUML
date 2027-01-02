package dev.kuml.cli

import dev.kuml.bpmn.constraint.BpmnConstraintChecker
import dev.kuml.bpmn.constraint.ViolationSeverity
import dev.kuml.bpmn.constraint.displayWarningLines
import dev.kuml.bpmn.model.ChoreographyDiagram
import dev.kuml.bpmn.model.CollaborationDiagram
import dev.kuml.bpmn.model.ConversationDiagram
import dev.kuml.bpmn.model.ProcessDiagram
import dev.kuml.cli.plugin.PluginOutputFile
import dev.kuml.cli.plugin.PluginSource
import dev.kuml.cli.validate.UiValidation
import dev.kuml.core.config.KumlConfig
import dev.kuml.core.model.DiagramType
import dev.kuml.core.model.KumlDiagram
import dev.kuml.core.model.KumlMetaValue
import dev.kuml.core.model.layout.LayoutMetaKeys
import dev.kuml.core.script.DiagramExtractor
import dev.kuml.core.script.ExtractedDiagram
import dev.kuml.core.script.KumlScriptHost
import dev.kuml.erm.constraint.ErmConstraintChecker
import dev.kuml.erm.model.ErmDiagram
import dev.kuml.erm.model.ErmNotation
import dev.kuml.io.anim.AnimEncoderException
import dev.kuml.io.anim.AnimFormat
import dev.kuml.io.anim.AnimRenderOptions
import dev.kuml.io.anim.KumlAnimRenderer
import dev.kuml.io.latex.KumlLatexRenderer
import dev.kuml.io.latex.LatexRenderOptions
import dev.kuml.io.png.KumlPngRenderer
import dev.kuml.io.png.PngRenderOptions
import dev.kuml.io.svg.SvgRenderOptions
import dev.kuml.io.svg.activity.smil.ActivityAnimationContext
import dev.kuml.io.svg.activity.smil.ActivitySmilRenderer
import dev.kuml.io.svg.bpmn.smil.BpmnAnimationContext
import dev.kuml.io.svg.bpmn.smil.BpmnSmilRenderer
import dev.kuml.io.svg.stm.smil.StmAnimationContext
import dev.kuml.io.svg.stm.smil.StmSmilRenderer
import dev.kuml.io.svg.ui.UiRenderException
import dev.kuml.io.svg.ui.UiRenderSelection
import dev.kuml.io.svg.ui.UiRendering
import dev.kuml.io.svg.ui.UiTheme
import dev.kuml.io.svg.uml.smil.SequenceAnimationContext
import dev.kuml.io.svg.uml.smil.SequenceSmilRenderer
import dev.kuml.layout.LayoutEngineRegistry
import dev.kuml.layout.LayoutResult
import dev.kuml.layout.bridge.DiagramLayoutSetup
import dev.kuml.layout.bridge.note.NotePlacementMissCollector
import dev.kuml.layout.bridge.note.NoteUndrawnCollector
import dev.kuml.layout.elk.ElkLayoutEngineProvider
import dev.kuml.layout.grid.GridLayoutEngineProvider
import dev.kuml.plugin.loader.error.PluginExecutionException
import dev.kuml.plugin.loader.renderer.PluginRenderer
import dev.kuml.render.DiagramEmitter
import dev.kuml.render.DiagramPreparation
import dev.kuml.render.PreparedDiagnostic
import dev.kuml.render.PreparedDiagram
import dev.kuml.render.smil.SmilTimeline
import dev.kuml.render.smil.SpeedFactor
import dev.kuml.renderer.theme.core.KumlTheme
import dev.kuml.renderer.theme.core.ThemeRegistry
import dev.kuml.runtime.TraceEntry
import dev.kuml.runtime.TraceFile
import dev.kuml.runtime.sysml2.Sysml2StateMachineAdapter
import dev.kuml.sysml2.ActDiagram
import dev.kuml.sysml2.StmDiagram
import dev.kuml.sysml2.Sysml2Model
import dev.kuml.sysml2.Sysml2PackageDiagram
import dev.kuml.ui.validate.DiagnosticLevel
import java.io.File
import java.io.IOException
import java.nio.file.Path
import kotlin.script.experimental.api.ResultWithDiagnostics
import kotlin.script.experimental.api.ScriptDiagnostic
import dev.kuml.erm.constraint.ViolationSeverity as ErmViolationSeverity

/**
 * Result of a successful [RenderPipeline.run].
 *
 * @property diagramCount Number of distinct renderable diagrams the script produced. Only the
 *   first is rendered; callers (e.g. `workspace render`) may warn when this is greater than 1.
 * @property noteFindings Note diagnostics of the rendered diagram (warnings, never abort the render).
 */
internal data class RenderOutcome(
    val diagramCount: Int,
    /** Note findings (unknown anchors, display limits, ...); also printed to stderr by [RenderPipeline.run]. */
    val noteFindings: List<NoteChecks.Finding> = emptyList(),
    /** `layout { }` findings (`KUML-LAYOUT-*`) of the rendered diagram; also printed to stderr. */
    val layoutFindings: List<dev.kuml.layout.bridge.LayoutSpecFinding> = emptyList(),
    /** Declared notes of the rendered diagram by kind (see [NoteChecks.statsOf]). */
    val noteKinds: Map<dev.kuml.core.model.note.NoteKind, Int> = emptyMap(),
    /** Files written by a run that may write several (UI diagrams); empty for the single-file diagram types. */
    val writtenFiles: List<Path> = emptyList(),
)

/**
 * What the command line asked for beyond the common options, as far as it only makes sense for UI diagrams
 * (ADR-0019 wave 1d-3a). [rejectedForUi] names the options the user set explicitly that a UI diagram cannot honour;
 * [themeExplicit] is the `--theme` value (not the config one).
 */
internal data class UiRenderRequest(
    val selection: UiRenderSelection = UiRenderSelection(),
    val selectionGiven: Boolean = false,
    val rejectedForUi: List<String> = emptyList(),
    val themeExplicit: String? = null,
    val scriptName: String = "diagram",
)

/** SVG text plus the extracted model of one rendered diagram, see [RenderPipeline.renderToSvg]. */
internal data class SvgRender(
    val svg: String,
    val extracted: ExtractedDiagram,
    val diagramCount: Int,
)

/**
 * Orchestrates the kUML render pipeline: Script → Layout → Renderer → File.
 *
 * Branches on UML vs C4 at the extraction step. The downstream stages
 * (layout, renderer, file write) are dispatched on [ExtractedDiagram].
 *
 * This object is the internal glue between all pipeline stages. It is not part
 * of the public API; all user-facing interaction goes through [RenderCommand].
 */
internal object RenderPipeline {
    // Registry is initialised lazily on first use; tests can pre-populate it.
    internal fun ensureEnginesRegistered() {
        if (LayoutEngineRegistry.ids().isEmpty()) {
            // Register ELK FIRST so pickFor(kind, null) prefers ELK over Grid
            // for diagram kinds that both engines support.
            // Grid layout is still available via --layout=grid (opt-in, experimental).
            LayoutEngineRegistry.register(ElkLayoutEngineProvider())
            LayoutEngineRegistry.register(GridLayoutEngineProvider())
        }
    }

    /** Findings of the current [run], see [RenderOutcome.layoutFindings]. */
    private val layoutFindingSink = ThreadLocal<MutableList<dev.kuml.layout.bridge.LayoutSpecFinding>?>()

    private fun report(findings: List<dev.kuml.layout.bridge.LayoutSpecFinding>) {
        layoutFindingSink.get()?.addAll(findings)
        findings.forEach { f ->
            System.err.println("[kuml] ${if (f.isError) "ERROR" else "WARNING"} [${f.code}] ${f.message}")
        }
    }

    /**
     * Layout and diagnostics come from [DiagramPreparation], the stage shared with the in-memory renderer; this prints
     * what it found (stderr, in order). `kuml render` calls it inside the note collectors of [run]; `kuml dump-json` is
     * the second caller and ships the resulting layout.
     */
    internal fun prepareAndReport(
        extracted: ExtractedDiagram,
        layoutEngineOverride: String? = null,
        notation: String? = null,
        watermark: Boolean = false,
    ): PreparedDiagram {
        // FIRST: the CLI registers ELK before Grid, the shared stage the other way round.
        ensureEnginesRegistered()
        val prepared =
            DiagramPreparation.prepare(
                extracted = extracted,
                layoutOverride = layoutEngineOverride,
                notation = notation,
                watermark = watermark,
                // The CLI reports ERM violations itself and renders anyway.
                blockOnErmErrors = false,
                ermLayoutOverride = layoutEngineOverride,
                logDisplayWarnings = false,
            )
        prepared.diagnostics.forEach { diagnostic ->
            when (diagnostic) {
                is PreparedDiagnostic.Layout -> report(listOf(diagnostic.finding))
                is PreparedDiagnostic.Warning -> System.err.println(diagnostic.line)
            }
        }
        return prepared
    }

    /** Writes the static output (`svg`, `png`, `latex`) of [prepared]. */
    private fun writeStatic(
        prepared: PreparedDiagram,
        format: String,
        output: Path,
        width: Int,
        theme: KumlTheme,
        latex: LatexRenderOptions,
        drawSvg: () -> String = { DiagramEmitter.svg(prepared = prepared, theme = theme) },
    ) {
        when (format) {
            "svg" -> writeText(out = output, text = drawSvg())
            "png" -> writeBinary(out = output, bytes = KumlPngRenderer.toPng(svg = drawSvg(), options = PngRenderOptions(widthPx = width)))
            "latex" -> writeText(out = output, text = DiagramEmitter.latex(prepared = prepared, options = latex))
            else -> throw ScriptEvaluationException(message = "Unsupported format: $format")
        }
    }

    /**
     * Runs the full render pipeline for the given input script.
     *
     * @param input Path to the `*.kuml.kts` script file.
     * @param output Destination path for the rendered output file.
     * @param format Output format: `"svg"`, `"png"`, or `"latex"`.
     * @param width Width in pixels (used only for PNG output).
     * @param themeName Optional theme name from CLI; takes precedence over config.
     * @param config Loaded `kuml.config.kts` configuration (or [KumlConfig.DEFAULT]).
     * @param layoutEngineOverride Optional CLI `--layout` flag value (`"auto"`, `"grid"`, `"elk"`).
     *   `"auto"` or `null` → ELK default for all diagram types; `"grid"` opts in to the experimental grid engine.
     * @param latexStandalone When `true` and format is `"latex"`, emit a complete
     *   `\documentclass{standalone}` document instead of a bare tikzpicture snippet.
     *   Only meaningful for LaTeX output — ignored for SVG / PNG.
     * @param latexSharedPreamble When `true` and format is `"latex"`, emit a snippet that relies on a shared
     *   preamble file (see [KumlLatexRenderer.sharedPreamble]) instead of embedding the `kuml-*` styles.
     *   Mutually exclusive with [latexStandalone].
     * @param latexFrame When `true` and format is `"latex"`, draw the diagram frame with its name tab around UML class
     *   and object diagrams (UML-0070). Off by default.
     * @param animated When `true` and format is `"svg"`, inject SMIL animations (V3.1.31).
     * @param traceFile Optional path to a `kuml.trace.v1` JSON file for trace-driven animation.
     *   When `null` and [animated] is `true`, a demo animation sequence is synthesised.
     * @param speed Playback speed multiplier for animation (default 1.0).
     * @param watermark When `true`, render the opt-in "Powered by kUML" visible watermark
     *   (SVG and PNG). Off by default. Independent of the always-on "Generated by kUML"
     *   XML comment, which every SVG carries regardless of this flag.
     * @param plugins Installed plugins to ask for a theme or layout engine that is not built in; none by default, so
     *   only `kuml render` runs plugin code.
     * @param pluginRenderer Renderer of an installed plugin that writes [output] instead of the built-in renderers;
     *   UML diagrams only. No theme, layout engine or layout is involved then.
     * @throws ScriptEvaluationException if the script fails to compile or evaluate.
     * @throws IOException if the output file cannot be written.
     */
    internal fun run(
        input: File,
        output: Path,
        format: String,
        width: Int,
        themeName: String?,
        config: KumlConfig = KumlConfig.DEFAULT,
        layoutEngineOverride: String? = null,
        latexStandalone: Boolean = false,
        animated: Boolean = false,
        traceFile: File? = null,
        speed: Double = 1.0,
        notation: String? = null,
        watermark: Boolean = false,
        extractedSink: ((ExtractedDiagram) -> Unit)? = null,
        latexSharedPreamble: Boolean = false,
        notePrefixKinds: dev.kuml.core.model.note.NotePrefixKinds = dev.kuml.core.model.note.NotePrefixKinds.EMPTY,
        latexFrame: Boolean = false,
        uiRequest: UiRenderRequest = UiRenderRequest(),
        plugins: PluginSource = PluginSource.None,
        pluginRenderer: PluginRenderer? = null,
    ): RenderOutcome {
        val latex = LatexRenderOptions(standalone = latexStandalone, sharedPreamble = latexSharedPreamble, frame = latexFrame)
        // 1. Evaluate script
        val evalResult = KumlScriptHost.eval(file = input)

        // Check for compilation/evaluation errors
        val errors = evalResult.reports.filter { it.severity == ScriptDiagnostic.Severity.ERROR }
        if (errors.isNotEmpty() || evalResult is ResultWithDiagnostics.Failure) {
            val message = errors.joinToString("\n") { it.message }
            throw ScriptEvaluationException(message = "Script evaluation failed:\n$message")
        }

        // 2. Extract diagram — UML or C4
        val successResult =
            evalResult as? ResultWithDiagnostics.Success
                ?: throw ScriptEvaluationException(message = "Script evaluation did not produce a result")

        val extracted = DiagramExtractor.extractAny(returnValue = successResult.value.returnValue, input = input)
        extractedSink?.invoke(extracted)
        // Computed from the same evaluation (no second script run) so callers can warn about
        // diagrams beyond the first, which extractAny silently drops.
        val noteFindings = NoteChecks.of(extracted = extracted, prefixKinds = notePrefixKinds)
        val diagramCount =
            runCatching { DiagramExtractor.countRenderableDiagrams(successResult.value.returnValue) }.getOrDefault(1)
        // Before the theme and the layout: a renderer plugin gets neither, and no other plugin code has to run.
        if (pluginRenderer != null) {
            printNoteFindings(noteFindings)
            renderWithPlugin(extracted = extracted, renderer = pluginRenderer, input = input, output = output, config = config)
            return RenderOutcome(
                diagramCount = diagramCount,
                noteFindings = noteFindings,
                noteKinds = runCatching { NoteChecks.statsOf(extracted) }.getOrDefault(emptyMap()),
            )
        }
        val collected = mutableListOf<dev.kuml.layout.bridge.LayoutSpecFinding>()
        layoutFindingSink.set(collected)

        // 3. Theme — layering: CLI flag > config file > built-in default "kuml"
        if (ThemeRegistry.names().isEmpty()) {
            ThemeRegistry.loadFromClasspath()
        }
        val isUi = extracted is ExtractedDiagram.Ui
        if (!isUi && uiRequest.selectionGiven) {
            throw ScriptEvaluationException(message = "--screen/--variant/--text-scale apply to UI diagrams only")
        }
        // UI diagrams have their own theme (wireframe); the UML theme registry does not apply to them.
        val resolvedThemeName =
            if (isUi) {
                "kuml"
            } else {
                themeName
                    ?: config.render.themeName
                    ?: "kuml"
            }
        if (!isUi) plugins.ensureTheme(resolvedThemeName)
        val baseTheme: KumlTheme =
            ThemeRegistry.get(resolvedThemeName)
                ?: throw ScriptEvaluationException(
                    message =
                        "Unknown theme: '$resolvedThemeName'. " +
                            "Registered themes: ${ThemeRegistry.names()}",
                )
        val theme: KumlTheme =
            config.render.stereotypeOverrides
                ?.let { patch -> baseTheme.copy(stereotypes = patch.applyTo(baseTheme.stereotypes)) }
                ?: baseTheme

        ensureLayoutEngineFor(extracted = extracted, override = layoutEngineOverride, plugins = plugins)

        // Note diagnostics (unknown anchors, NOTE_TRUNCATED) — printed as warnings, never abort the render.
        printNoteFindings(noteFindings)

        // 4–6. Branch on diagram kind: layout → render → write. The collector gathers the notes the diagram declared
        // but did not draw (KUML-NOTE-W002), which only the placement against the real layout can tell.
        var undrawnFindings: List<NoteChecks.Finding> = emptyList()
        val written = mutableListOf<Path>()
        try {
            val (rendered, undrawn) =
                NoteUndrawnCollector
                    .collecting {
                        NotePlacementMissCollector.collecting {
                            renderExtracted(
                                extracted = extracted,
                                output = output,
                                format = format,
                                width = width,
                                theme = theme,
                                layoutEngineOverride = layoutEngineOverride,
                                latex = latex,
                                animated = animated,
                                traceFile = traceFile,
                                speed = speed,
                                watermark = watermark,
                                notation = notation,
                                uiRequest = uiRequest.copy(scriptName = input.name.removeSuffix(".kuml.kts").removeSuffix(".kts")),
                                configThemeName = config.render.themeName,
                                written = written,
                            )
                        }
                    }
            undrawnFindings =
                NoteChecks.undrawn(undrawn = undrawn, alreadyReported = noteFindings) +
                NoteChecks.placementMisses(rendered.second)
            undrawnFindings.forEach { f ->
                System.err.println("[kuml] WARNING [${f.code}] ${f.message}${f.sourceLine?.let { " (line $it)" }.orEmpty()}")
            }
        } catch (e: IOException) {
            throw e
        } catch (e: PluginExecutionException) {
            throw ScriptEvaluationException(message = e.message.orEmpty())
        } catch (e: Exception) {
            if (e is ScriptEvaluationException) throw e
            if (e is IllegalArgumentException) throw e
            if (e is AnimEncoderException) throw e
            throw IOException("Failed to write output file: ${e.message}", e)
        } finally {
            layoutFindingSink.remove()
        }
        return RenderOutcome(
            diagramCount = diagramCount,
            noteFindings = noteFindings + undrawnFindings,
            layoutFindings = collected.toList(),
            noteKinds = runCatching { NoteChecks.statsOf(extracted) }.getOrDefault(emptyMap()),
            writtenFiles = written.toList(),
        )
    }

    private fun printNoteFindings(findings: List<NoteChecks.Finding>) {
        findings.forEach { f ->
            System.err.println(
                "[kuml] ${if (f.isError) "ERROR" else "WARNING"} [${f.code}] ${f.message}${f.sourceLine?.let { " (line $it)" }.orEmpty()}",
            )
        }
    }

    /** Hands the model of a UML diagram to [renderer] and writes what it returns to [output]. */
    private fun renderWithPlugin(
        extracted: ExtractedDiagram,
        renderer: PluginRenderer,
        input: File,
        output: Path,
        config: KumlConfig,
    ) {
        val uml =
            extracted as? ExtractedDiagram.Uml
                ?: throw ScriptEvaluationException(message = "Installed renderer plugins render UML diagrams only")
        val diagram = uml.diagram
        if (!renderer.supports(diagram.type)) {
            throw ScriptEvaluationException(
                message =
                    "The renderer for format '${renderer.format}' does not support " +
                        "uml-${diagram.type.name.lowercase().replace('_', '-')} diagrams. It declares: ${renderer.diagramTypes}",
            )
        }
        config.render.themeName?.let {
            System.err.println("note: config theme '$it' does not apply to the plugin format '${renderer.format}'")
        }
        // Before the plugin renders, and again when writing.
        PluginOutputFile.check(target = output, input = input)
        val bytes =
            try {
                renderer.render(diagram)
            } catch (e: PluginExecutionException) {
                throw ScriptEvaluationException(message = e.message.orEmpty())
            }
        PluginOutputFile.write(target = output, input = input, bytes = bytes)
    }

    /**
     * Loads the plugin layout engine that `--layout` or the diagram names, if it is not built in. Only UML and ERM
     * diagrams have a selectable engine.
     */
    private fun ensureLayoutEngineFor(
        extracted: ExtractedDiagram,
        override: String?,
        plugins: PluginSource,
    ) {
        ensureEnginesRegistered()
        val requested = override?.takeUnless { it == "auto" }
        when (extracted) {
            is ExtractedDiagram.Uml ->
                (requested ?: (extracted.diagram.metadata[LayoutMetaKeys.ENGINE] as? KumlMetaValue.Text)?.value)
                    ?.let { plugins.ensureLayoutEngine(it) }
            is ExtractedDiagram.Erm -> requested?.let { plugins.ensureLayoutEngine(it) }
            is ExtractedDiagram.Ui -> Unit
            else ->
                // Would otherwise be ignored and silently laid out with ELK.
                if (requested != null &&
                    plugins !== PluginSource.None &&
                    DiagramLayoutSetup.normaliseEngineId(requested) !in LayoutEngineRegistry.ids()
                ) {
                    throw ScriptEvaluationException(message = "--layout applies to UML and ERM diagrams only")
                }
        }
    }

    @Suppress("LongParameterList")
    private fun renderExtracted(
        extracted: ExtractedDiagram,
        output: Path,
        format: String,
        width: Int,
        theme: KumlTheme,
        layoutEngineOverride: String?,
        latex: LatexRenderOptions,
        animated: Boolean,
        traceFile: File?,
        speed: Double,
        watermark: Boolean,
        notation: String?,
        uiRequest: UiRenderRequest,
        configThemeName: String?,
        written: MutableList<Path>,
    ) {
        when (extracted) {
            is ExtractedDiagram.Uml ->
                renderUml(
                    extracted = extracted,
                    output = output,
                    format = format,
                    width = width,
                    theme = theme,
                    layoutEngineOverride = layoutEngineOverride,
                    latex = latex,
                    animated = animated,
                    traceFile = traceFile,
                    speed = speed,
                    watermark = watermark,
                )
            is ExtractedDiagram.C4 ->
                renderC4(
                    extracted = extracted,
                    output = output,
                    format = format,
                    width = width,
                    theme = theme,
                    watermark = watermark,
                    latex = latex,
                )
            is ExtractedDiagram.Sysml2 ->
                renderSysml2(
                    extracted = extracted,
                    output = output,
                    format = format,
                    width = width,
                    theme = theme,
                    animated = animated,
                    traceFile = traceFile,
                    speed = speed,
                    watermark = watermark,
                    latex = latex,
                )
            is ExtractedDiagram.Bpmn ->
                renderBpmn(
                    extracted = extracted,
                    output = output,
                    format = format,
                    width = width,
                    theme = theme,
                    animated = animated,
                    traceFile = traceFile,
                    speed = speed,
                    watermark = watermark,
                    latex = latex,
                )
            is ExtractedDiagram.Blueprint ->
                renderBlueprint(
                    extracted = extracted,
                    output = output,
                    format = format,
                    width = width,
                    theme = theme,
                    latex = latex,
                )
            is ExtractedDiagram.Erm ->
                renderErm(
                    extracted = extracted,
                    output = output,
                    format = format,
                    width = width,
                    theme = theme,
                    notationOverride = notation,
                    layoutEngineOverride = layoutEngineOverride,
                    watermark = watermark,
                    latex = latex,
                )
            is ExtractedDiagram.Ui ->
                renderUi(
                    extracted = extracted,
                    output = output,
                    format = format,
                    width = width,
                    request = uiRequest,
                    configThemeName = configThemeName,
                    written = written,
                )
        }
    }

    /**
     * Renders [input] to an in-memory SVG string and also hands back the extracted model, for callers (the
     * workspace PDF export) that need the SVG plus facts about the diagram. Goes through exactly the same
     * [run] path as `kuml render`; only the output location is a throw-away temporary file.
     */
    internal fun renderToSvg(
        input: File,
        themeName: String?,
        config: KumlConfig = KumlConfig.DEFAULT,
    ): SvgRender {
        val tempDir =
            java.nio.file.Files
                .createTempDirectory("kuml-svg-render")
        try {
            val out = tempDir.resolve("diagram.svg")
            var extracted: ExtractedDiagram? = null
            val outcome =
                run(
                    input = input,
                    output = out,
                    format = "svg",
                    width = 0,
                    themeName = themeName,
                    config = config,
                    extractedSink = { extracted = it },
                )
            return SvgRender(
                svg =
                    java.nio.file.Files
                        .readString(out),
                extracted = extracted ?: throw IOException("Render produced no diagram model"),
                diagramCount = outcome.diagramCount,
            )
        } finally {
            tempDir.toFile().deleteRecursively()
        }
    }

    /**
     * Renders a UI wireframe model (ADR-0019 wave 1d-3a). Everything is checked and rendered in memory first;
     * only then are the files written, so a failure never leaves half a result behind. One image goes to exactly
     * [output]; several go to `<stem>.<suffix>.<ext>` where the stem is [output] without extension (or, when
     * [output] is an existing directory, `<directory>/<script name>`).
     */
    private fun renderUi(
        extracted: ExtractedDiagram.Ui,
        output: Path,
        format: String,
        width: Int,
        request: UiRenderRequest,
        configThemeName: String?,
        written: MutableList<Path>,
    ) {
        if (format != "svg" && format != "png") {
            throw ScriptEvaluationException(message = "UI diagrams support svg and png, not $format")
        }
        if (request.rejectedForUi.isNotEmpty()) {
            throw ScriptEvaluationException(
                message = "${request.rejectedForUi.joinToString(", ")} do not apply to UI diagrams (svg and png of the wireframe only)",
            )
        }
        val themeName = request.themeExplicit
        if (themeName != null && themeName != "wireframe") {
            throw ScriptEvaluationException(message = "UI diagrams support theme 'wireframe' only, got '$themeName'")
        }
        if (themeName == null && configThemeName != null && configThemeName != "wireframe") {
            System.err.println("note: config theme '$configThemeName' does not apply to UI diagrams; using wireframe")
        }
        val model = extracted.model
        val diagnostics = UiValidation.check(model)
        val errors = diagnostics.filter { it.level == DiagnosticLevel.Error }
        diagnostics.filter { it.level == DiagnosticLevel.Warning }.forEach {
            val v = UiValidation.toViolation(it)
            System.err.println("[kuml] WARNING [${v.id}] ${v.message} (${v.location})")
        }
        if (errors.isNotEmpty()) {
            val lines =
                errors.joinToString("\n") {
                    val v = UiValidation.toViolation(it)
                    "ERROR [${v.id}] ${v.location}: ${v.message}"
                }
            throw ScriptEvaluationException(message = "UI validation failed, nothing was written:\n$lines")
        }
        val out =
            try {
                UiRendering.render(model = model, selection = request.selection, theme = UiTheme.Wireframe)
            } catch (e: UiRenderException) {
                throw ScriptEvaluationException(message = e.message ?: "UI rendering failed")
            }
        out.notes.forEach { System.err.println("[kuml] NOTE $it") }
        out.warnings.forEach { System.err.println("[kuml] WARNING [${it.code}] ${UiValidation.sanitize(text = it.message)}") }

        val ext = format
        val targets = LinkedHashMap<Path, ByteArray>()
        // Case-folded keys: on case-insensitive file systems (macOS, Windows) "Login" and "login" are one file.
        val seenKeys = HashSet<String>()
        val dirOutput = output.toFile().isDirectory
        val scriptName = request.scriptName
        val single = out.artefacts.size == 1 && out.artefacts[0].suffix == null
        val stem: Path =
            if (dirOutput) {
                output.resolve(scriptName)
            } else {
                val name = output.fileName.toString()
                val dot = name.lastIndexOf('.')
                val bare = if (dot > 0 && name.substring(dot + 1).lowercase() in setOf("svg", "png")) name.substring(0, dot) else name
                (output.parent ?: Path.of(".")).resolve(bare)
            }
        val parent = (stem.parent ?: Path.of(".")).toAbsolutePath().normalize()
        for (artefact in out.artefacts) {
            val target =
                if (single) {
                    if (dirOutput) stem.resolveSibling("${stem.fileName}.$ext") else output
                } else {
                    stem.resolveSibling("${stem.fileName}.${artefact.suffix}.$ext")
                }
            val fileName = target.fileName.toString()
            if (fileName.contains('/') || fileName.contains('\\') || target.toAbsolutePath().normalize().parent != parent) {
                throw ScriptEvaluationException(
                    message = "Refusing to write outside the output directory: '${UiValidation.sanitize(text = fileName)}'",
                )
            }
            val bytes =
                if (format == "png") {
                    KumlPngRenderer.toPng(svg = artefact.svg, options = PngRenderOptions(widthPx = width))
                } else {
                    artefact.svg.toByteArray(Charsets.UTF_8)
                }
            val key = target.toAbsolutePath().normalize()
            if (!seenKeys.add(key.toString().lowercase())) {
                throw ScriptEvaluationException(message = "Two UI images would be written to the same file: $fileName")
            }
            targets[key] = bytes
        }
        for ((path, bytes) in targets) {
            writeBinary(out = path, bytes = bytes)
            written.add(path)
        }
    }

    /**
     * UML render branch. The static output is [writeStatic]; `--animated` adds the SMIL overlay of [animateUml]
     * for state, activity and sequence diagrams.
     */
    private fun renderUml(
        extracted: ExtractedDiagram.Uml,
        output: Path,
        format: String,
        width: Int,
        theme: KumlTheme,
        layoutEngineOverride: String? = null,
        latex: LatexRenderOptions = LatexRenderOptions(),
        animated: Boolean = false,
        traceFile: File? = null,
        speed: Double = 1.0,
        watermark: Boolean = false,
    ) {
        val diagram = extracted.diagram
        val prepared =
            prepareAndReport(extracted = extracted, layoutEngineOverride = layoutEngineOverride, watermark = watermark)
        when (format) {
            "svg", "apng", "webp", "mp4" -> {
                val smil =
                    if (animated) {
                        animateUml(prepared = prepared, diagram = diagram, theme = theme, traceFile = traceFile, speed = speed)
                    } else {
                        null
                    }
                when {
                    smil != null -> writeSmil(output = output, smil = smil, format = format, width = width)
                    // A state diagram without a state machine writes the static SVG for every format.
                    animated && diagram.type != DiagramType.STATE && format in setOf("apng", "webp", "mp4") -> {
                        throw ScriptEvaluationException(
                            message =
                                "Animated ${format.uppercase()} export is not supported for diagram type ${diagram.type}. " +
                                    "Supported types: STATE, ACTIVITY, SEQUENCE.",
                        )
                    }
                    else ->
                        writeStatic(prepared = prepared, format = "svg", output = output, width = width, theme = theme, latex = latex)
                }
            }
            // PNG is rasterised from the static SVG, so no SMIL can end up in it.
            "png", "latex" ->
                writeStatic(prepared = prepared, format = format, output = output, width = width, theme = theme, latex = latex)
            else -> throw ScriptEvaluationException(message = "Unsupported format: $format")
        }
    }

    /** Animated SVG and its timeline, the common result of the SMIL renderers. */
    private data class SmilRender(
        val svg: String,
        val timeline: SmilTimeline,
    )

    /**
     * SMIL animation of a UML state, activity or sequence diagram on top of the static SVG of [prepared].
     * `null` = nothing to animate (another diagram type, or a state diagram without a state machine; the trace
     * file is then not read).
     */
    private fun animateUml(
        prepared: PreparedDiagram,
        diagram: KumlDiagram,
        theme: KumlTheme,
        traceFile: File?,
        speed: Double,
    ): SmilRender? {
        val layoutResult: LayoutResult = requireNotNull(prepared.layoutResult)
        return when (diagram.type) {
            DiagramType.STATE -> {
                val sm = diagram.elements.filterIsInstance<dev.kuml.uml.UmlStateMachine>().firstOrNull() ?: return null
                val trace = loadOrSynthesiseStmTrace(file = traceFile, sm = sm)
                val context = StmAnimationContext(speedFactor = SpeedFactor(speed))
                val baseSvg = DiagramEmitter.svg(prepared = prepared, theme = theme)
                val result =
                    TraceInput.animating(traceFile = traceFile) {
                        StmSmilRenderer.renderWithBaseSvg(
                            baseSvg = baseSvg,
                            stateMachine = sm,
                            layoutResult = layoutResult,
                            options = prepared.svgOptions,
                            trace = trace,
                            context = context,
                        )
                    }
                SmilRender(svg = result.svg, timeline = result.timeline)
            }
            DiagramType.ACTIVITY -> {
                val actEdges = diagram.elements.filterIsInstance<dev.kuml.uml.UmlActivityEdge>()
                val trace = loadOrSynthesiseActivityTrace(file = traceFile, edges = actEdges)
                val context = ActivityAnimationContext(speedFactor = SpeedFactor(speed))
                val baseSvg = DiagramEmitter.svg(prepared = prepared, theme = theme)
                val result =
                    TraceInput.animating(traceFile = traceFile) {
                        ActivitySmilRenderer.renderWithBaseSvg(
                            baseSvg = baseSvg,
                            activityEdges = actEdges,
                            layoutResult = layoutResult,
                            options = prepared.svgOptions,
                            trace = trace,
                            context = context,
                        )
                    }
                SmilRender(svg = result.svg, timeline = result.timeline)
            }
            DiagramType.SEQUENCE -> {
                // Trace-driven: requires a kuml.trace.v1 JSON file with MessageSent entries, else static SVG.
                val trace = traceFile?.let { TraceInput.load(file = it) }
                if (trace == null) {
                    System.err.println(
                        "[kuml] WARNING: --animated requested for UML Sequence but no --trace file provided. " +
                            "Sequence animation requires a kuml.trace.v1 JSON file with MessageSent entries. " +
                            "Falling back to static SVG.",
                    )
                }
                val context = SequenceAnimationContext(speedFactor = SpeedFactor(speed))
                val baseSvg = DiagramEmitter.svg(prepared = prepared, theme = theme)
                val result =
                    TraceInput.animating(traceFile = traceFile) {
                        SequenceSmilRenderer.renderWithBaseSvg(
                            baseSvg = baseSvg,
                            diagram = diagram,
                            layoutResult = layoutResult,
                            options = prepared.svgOptions,
                            trace = trace,
                            context = context,
                        )
                    }
                SmilRender(svg = result.svg, timeline = result.timeline)
            }
            else -> null
        }
    }

    /** `svg` writes the animated SVG, every other format encodes its timeline, see [writeAnimated]. */
    private fun writeSmil(
        output: Path,
        smil: SmilRender,
        format: String,
        width: Int,
    ) {
        if (format == "svg") {
            writeText(out = output, text = smil.svg)
        } else {
            writeAnimated(output = output, animatedSvg = smil.svg, timeline = smil.timeline, format = format, width = width)
        }
    }

    /**
     * Loads a [TraceFile] from [file] or synthesises a demo STM trace over [sm]'s vertices.
     * Demo mode emits [TraceEntry.StateEntered] for each vertex in declaration order.
     */
    private fun loadOrSynthesiseStmTrace(
        file: File?,
        sm: dev.kuml.uml.UmlStateMachine,
    ): TraceFile =
        if (file != null) {
            TraceInput.load(file = file)
        } else {
            // Demo mode: synthesise StateEntered for each vertex
            val entries =
                sm.vertices.mapIndexed { idx, vertex ->
                    TraceEntry.StateEntered(
                        seqNo = idx.toLong(),
                        timestamp = "2026-01-01T00:00:${idx.toString().padStart(2, '0')}Z",
                        vertexId = vertex.id,
                    )
                }
            TraceFile(entries = entries)
        }

    /**
     * Loads a [TraceFile] from [file] or synthesises a demo Activity trace over [edges].
     * Demo mode emits [TraceEntry.TokenPlaced] for each edge source then target in order.
     */
    private fun loadOrSynthesiseActivityTrace(
        file: File?,
        edges: List<dev.kuml.uml.UmlActivityEdge>,
    ): TraceFile =
        if (file != null) {
            TraceInput.load(file = file)
        } else {
            // Demo mode: synthesise TokenPlaced for each edge sourceId then targetId in order.
            // When `edges` is empty (e.g. an ACTIVITY diagram with only nodes and no
            // UmlActivityEdge elements) there is nothing to animate.  Emit a diagnostic so the
            // user understands why the SVG contains no SMIL animations instead of silently
            // falling back to static output that looks identical to a non-animated render.
            if (edges.isEmpty()) {
                System.err.println(
                    "[kuml] WARNING: --animated requested but no activity edges found in diagram. " +
                        "Demo animation requires at least one edge (control flow or object flow). " +
                        "Rendering static SVG without SMIL animations.",
                )
                return TraceFile(entries = emptyList())
            }
            val nodeIds =
                buildList {
                    for (edge in edges) {
                        if (isEmpty() || last() != edge.sourceId) add(edge.sourceId)
                        add(edge.targetId)
                    }
                }
            val entries =
                nodeIds.mapIndexed { idx, nodeId ->
                    TraceEntry.TokenPlaced(
                        seqNo = idx.toLong(),
                        timestamp = "2026-01-01T00:00:${idx.toString().padStart(2, '0')}Z",
                        nodeId = nodeId,
                        clock = idx.toLong(),
                    )
                }
            TraceFile(entries = entries)
        }

    /**
     * SysML 2 render branch. Layout and diagnostics come from [DiagramPreparation]; STM and ACT additionally
     * feed the static SVG of [DiagramEmitter] into the SMIL renderers ([writeSmil]), everything else is [writeStatic].
     */
    private fun renderSysml2(
        extracted: ExtractedDiagram.Sysml2,
        output: Path,
        format: String,
        width: Int,
        theme: KumlTheme,
        animated: Boolean = false,
        traceFile: File? = null,
        speed: Double = 1.0,
        watermark: Boolean = false,
        latex: LatexRenderOptions = LatexRenderOptions(),
    ) {
        val model = extracted.model
        val diagram = extracted.diagram
        // Wave 2I-a: refuse an unsupported format before any layout work, with a plain message instead of a stack trace.
        if (diagram is Sysml2PackageDiagram && format == "latex") {
            throw ScriptEvaluationException(message = KumlLatexRenderer.PACKAGE_DIAGRAM_UNSUPPORTED)
        }
        val prepared = prepareAndReport(extracted = extracted, watermark = watermark)
        val layoutResult: LayoutResult = requireNotNull(prepared.layoutResult)
        val wantsSvgOrAnimation = format in setOf("svg", "apng", "webp", "mp4")
        when {
            diagram is StmDiagram && wantsSvgOrAnimation -> {
                val baseSvg = DiagramEmitter.svg(prepared = prepared, theme = theme)
                val wantsAnimation = animated || format != "svg"
                // A plain static render must not trip over the simulator adapter's error for a
                // state machine the structural checker rejects, so skip the (unused) animation
                // preparation for it; asking for an animation still fails loudly.
                if (!wantsAnimation && Sysml2StateMachineAdapter.simulationBlockReason(model = model, diagram = diagram) != null) {
                    writeText(out = output, text = baseSvg)
                } else {
                    val umlSm = Sysml2StateMachineAdapter.toUmlStateMachine(model = model, diagram = diagram)
                    val trace = loadOrSynthesiseStmTrace(file = traceFile, sm = umlSm)
                    val ctx = StmAnimationContext(speedFactor = SpeedFactor(speed))
                    val result =
                        TraceInput.animating(traceFile = traceFile) {
                            StmSmilRenderer.renderWithBaseSvg(
                                baseSvg = baseSvg,
                                stateMachine = umlSm,
                                layoutResult = layoutResult,
                                options = prepared.svgOptions,
                                trace = trace,
                                context = ctx,
                            )
                        }
                    if (format == "svg" && !animated) {
                        writeText(out = output, text = baseSvg)
                    } else {
                        writeSmil(
                            output = output,
                            smil = SmilRender(svg = result.svg, timeline = result.timeline),
                            format = format,
                            width = width,
                        )
                    }
                }
            }
            diagram is ActDiagram && wantsSvgOrAnimation -> {
                val baseSvg = DiagramEmitter.svg(prepared = prepared, theme = theme)
                val actEdges = sysml2ActivityEdges(model = model, diagram = diagram)
                val trace = loadOrSynthesiseActivityTrace(file = traceFile, edges = actEdges)
                val ctx = ActivityAnimationContext(speedFactor = SpeedFactor(speed))
                val result =
                    TraceInput.animating(traceFile = traceFile) {
                        ActivitySmilRenderer.renderWithBaseSvg(
                            baseSvg = baseSvg,
                            activityEdges = actEdges,
                            layoutResult = layoutResult,
                            options = prepared.svgOptions,
                            trace = trace,
                            context = ctx,
                        )
                    }
                if (format == "svg" && !animated) {
                    writeText(out = output, text = baseSvg)
                } else {
                    writeSmil(
                        output = output,
                        smil = SmilRender(svg = result.svg, timeline = result.timeline),
                        format = format,
                        width = width,
                    )
                }
            }
            else -> writeStatic(prepared = prepared, format = format, output = output, width = width, theme = theme, latex = latex)
        }
    }

    /** Control and object flows of [model] whose ends are both shown in [diagram], for the token animation. */
    private fun sysml2ActivityEdges(
        model: Sysml2Model,
        diagram: ActDiagram,
    ): List<dev.kuml.uml.UmlActivityEdge> {
        val visible = diagram.elementIds.toSet()
        return buildList {
            for (usage in model.usages) {
                when (usage) {
                    is dev.kuml.sysml2.ControlFlowUsage ->
                        if (usage.sourceNodeId in visible && usage.targetNodeId in visible) {
                            add(
                                dev.kuml.uml.UmlActivityEdge(
                                    id = usage.id,
                                    sourceId = usage.sourceNodeId,
                                    targetId = usage.targetNodeId,
                                    isObjectFlow = false,
                                ),
                            )
                        }
                    is dev.kuml.sysml2.ObjectFlowUsage ->
                        if (usage.sourceNodeId in visible && usage.targetNodeId in visible) {
                            add(
                                dev.kuml.uml.UmlActivityEdge(
                                    id = usage.id,
                                    sourceId = usage.sourceNodeId,
                                    targetId = usage.targetNodeId,
                                    isObjectFlow = true,
                                ),
                            )
                        }
                    else -> Unit
                }
            }
        }
    }

    private fun renderC4(
        extracted: ExtractedDiagram.C4,
        output: Path,
        format: String,
        width: Int,
        theme: KumlTheme,
        watermark: Boolean = false,
        latex: LatexRenderOptions = LatexRenderOptions(),
    ) {
        val prepared = prepareAndReport(extracted = extracted, watermark = watermark)
        writeStatic(prepared = prepared, format = format, output = output, width = width, theme = theme, latex = latex)
    }

    /**
     * BPMN render branch (V3.1.6).
     *
     * Dispatches on the concrete [BpmnDiagram] type:
     * - [ProcessDiagram] → `BpmnLayoutBridge.toLayoutGraph` + `KumlSvgRenderer.toSvg(KumlDiagram, …)`
     * - [CollaborationDiagram] → `BpmnLayoutBridge.toLayoutGraph(collab)` + `KumlSvgRenderer.toSvg(model, collab, …)`
     *
     * Before rendering, [BpmnConstraintChecker] is run. ERROR violations are printed as
     * warnings (not thrown) — the model may still be partially renderable and the user
     * should see the diagram even if some constraints are violated. WARNING violations
     * are printed as informational messages.
     */
    private fun renderBpmn(
        extracted: ExtractedDiagram.Bpmn,
        output: Path,
        format: String,
        width: Int,
        theme: dev.kuml.renderer.theme.core.KumlTheme,
        animated: Boolean = false,
        traceFile: File? = null,
        speed: Double = 1.0,
        watermark: Boolean = false,
        latex: LatexRenderOptions = LatexRenderOptions(),
    ) {
        val model = extracted.model
        val bpmnDiagram = extracted.diagram

        // Run constraint checker and report violations
        val violations = BpmnConstraintChecker().check(model)
        violations.forEach { v ->
            val prefix = if (v.severity == ViolationSeverity.ERROR) "BPMN ERROR" else "BPMN WARNING"
            System.err.println("[$prefix] ${v.elementId ?: "model"}: ${v.message}")
        }
        // What the model has but the diagram cannot show; LaTeX has its own layout.
        if (format != "latex") {
            model.displayWarningLines(diagram = bpmnDiagram).forEach { System.err.println("[BPMN WARNING] $it") }
        }

        val prepared = prepareAndReport(extracted = extracted, watermark = watermark)
        val supported =
            when (bpmnDiagram) {
                is ProcessDiagram, is CollaborationDiagram -> setOf("svg", "png", "latex")
                is ChoreographyDiagram, is ConversationDiagram -> setOf("svg", "png")
            }
        // Process diagrams also go through the animation branch.
        if (bpmnDiagram is ProcessDiagram && format in setOf("svg", "apng", "webp", "mp4") && animated) {
            // BPMN animated rendering — trace-driven via BpmnSmilRenderer.
            // Unlike STM/Activity, no demo trace is synthesised for BPMN without a
            // trace file; passing null falls back to static output (same as non-animated).
            val trace = traceFile?.let { TraceInput.load(file = it) }
            if (trace == null) {
                System.err.println(
                    "[kuml] WARNING: --animated requested for BPMN but no --trace file provided. " +
                        "BPMN animation requires a kuml.trace.v1 JSON file. Falling back to static SVG.",
                )
            }
            val processView = requireNotNull(prepared.bpmnProcessView)
            val layoutResult = requireNotNull(prepared.layoutResult)
            val context = BpmnAnimationContext(speedFactor = SpeedFactor(speed))
            val result =
                TraceInput.animating(traceFile = traceFile) {
                    BpmnSmilRenderer.render(
                        diagram = processView,
                        layoutResult = layoutResult,
                        theme = theme,
                        options = prepared.svgOptions,
                        trace = trace,
                        context = context,
                    )
                }
            writeSmil(output = output, smil = SmilRender(svg = result.svg, timeline = result.timeline), format = format, width = width)
            return
        }
        // Without --animated, apng/webp/mp4 of a process diagram write the static SVG.
        val staticFormat = if (bpmnDiagram is ProcessDiagram && format in setOf("apng", "webp", "mp4")) "svg" else format
        if (staticFormat !in supported) {
            throw ScriptEvaluationException(
                message = "Unsupported format for BPMN: $format (supported: ${supported.joinToString(", ")})",
            )
        }
        writeStatic(prepared = prepared, format = staticFormat, output = output, width = width, theme = theme, latex = latex)
    }

    /**
     * Blueprint / Journey-Map render branch (V3.1.24).
     *
     * Blueprint diagrams bypass ELK entirely — the layout is deterministic
     * grid geometry (phases = columns, layers = rows). SVG, PNG and (V3.1.26)
     * LaTeX/TikZ export are supported.
     *
     * Note: `--watermark` has no effect on Blueprint output. Unlike every
     * other diagram type, `KumlSvgRenderer.toSvg(BlueprintModel, BlueprintDiagram, …)`
     * takes no [SvgRenderOptions] at all — the renderer builds its own root
     * `<svg>` tag directly via [dev.kuml.io.svg.blueprint.BlueprintGridSvg]
     * instead of going through `SvgDocument.render`. The always-on
     * "Generated by kUML" attribution comment is still emitted (see
     * `renderBlueprintJourney`'s explicit call to `SvgDocument.attributionComment()`);
     * only the opt-in visible watermark is unavailable here.
     */
    private fun renderBlueprint(
        extracted: ExtractedDiagram.Blueprint,
        output: Path,
        format: String,
        width: Int,
        theme: KumlTheme,
        latex: LatexRenderOptions = LatexRenderOptions(),
    ) {
        // Reports the layout options as having no effect (the grid is fixed geometry), before the format check.
        val prepared = prepareAndReport(extracted = extracted)
        if (format !in setOf("svg", "png", "latex")) {
            throw ScriptEvaluationException(
                message = "Unsupported format for Blueprint: $format (supported: svg, png, latex)",
            )
        }
        writeStatic(prepared = prepared, format = format, output = output, width = width, theme = theme, latex = latex)
    }

    /**
     * ERM render branch (V3.4.2; IDEF1X notation added in V3.4.5).
     *
     * ERM entities/relationships are laid out via ELK — structurally
     * identical to a UML class diagram (see [ErmLayoutBridge]'s KDoc).
     * [ErmConstraintChecker] runs first; like [renderBpmn], violations are
     * printed as warnings/errors to stderr but never block the render — the
     * model may still be partially renderable.
     *
     * [notationOverride] is the raw `--notation` CLI flag value (already
     * validated against the `martin|bachman|chen|idef1x` choice list by
     * Clikt); `null` means "use the notation declared in the DSL script"
     * (`diagram.notation`).
     *
     * [layoutEngineOverride] is the raw `--layout` CLI flag value, same
     * semantics as in [renderUml]. ERM has no DSL-level
     * `KumlDiagram.metadata`-style engine override ([ErmDiagram] carries no
     * diagram-level metadata map), so the priority chain is just
     * CLI-override → ELK default — no middle "DSL metadata" tier.
     */
    private fun renderErm(
        extracted: ExtractedDiagram.Erm,
        output: Path,
        format: String,
        width: Int,
        theme: KumlTheme,
        notationOverride: String? = null,
        layoutEngineOverride: String? = null,
        watermark: Boolean = false,
        latex: LatexRenderOptions = LatexRenderOptions(),
    ) {
        val model = extracted.model
        val diagram = extracted.diagram

        // Nacharbeit 123/126: LaTeX supports Martin, Bachman and IDEF1X (not Chen); refuse before any layout work, using the effective notation
        // (the --notation override wins over the diagram's own).
        if (format == "latex") {
            val effective = notationOverride?.let { ErmNotation.valueOf(it.uppercase()) } ?: diagram.notation
            if (!KumlLatexRenderer.ermLatexSupports(effective)) {
                throw ScriptEvaluationException(message = KumlLatexRenderer.ermUnsupportedNotationMessage(effective))
            }
        }

        ErmConstraintChecker().check(model).forEach { v ->
            val prefix = if (v.severity == ErmViolationSeverity.ERROR) "ERM ERROR" else "ERM WARNING"
            System.err.println("[$prefix] ${v.elementId ?: "model"}: ${v.message}")
        }
        val prepared =
            prepareAndReport(
                extracted = extracted,
                layoutEngineOverride = layoutEngineOverride,
                notation = notationOverride,
                watermark = watermark,
            )

        if (format !in setOf("svg", "png", "latex")) {
            throw ScriptEvaluationException(
                message = "Unsupported format for ERM: $format (supported: svg, png, latex)",
            )
        }
        writeStatic(
            prepared = prepared,
            format = format,
            output = output,
            width = width,
            theme = theme,
            latex = latex,
            drawSvg = { ermToSvg(prepared = prepared, theme = theme) },
        )
    }

    /**
     * Renders an ERM diagram to SVG, translating any [IllegalArgumentException]
     * that the renderer throws into a [ScriptEvaluationException].
     *
     * As of V3.4.5 all four [dev.kuml.erm.model.ErmNotation] values (MARTIN, BACHMAN, CHEN,
     * IDEF1X) are implemented and no longer throw for being unsupported —
     * this wrapper remains as a defensive translation layer for any future
     * `IllegalArgumentException` the renderer might raise.
     *
     * Narrowly scoped to this single renderer call so that unrelated
     * `require(...)`-style precondition failures elsewhere in the render
     * pipeline are not misreported as user-facing script errors — they
     * propagate as-is and crash loudly, as they should.
     */
    private fun ermToSvg(
        prepared: PreparedDiagram,
        theme: KumlTheme,
    ): String =
        try {
            DiagramEmitter.svg(prepared = prepared, theme = theme)
        } catch (e: IllegalArgumentException) {
            throw ScriptEvaluationException(message = e.message ?: "Unsupported ERM notation: ${prepared.ermNotation}", cause = e)
        }

    /**
     * Encode [animatedSvg] + [timeline] to APNG, WebP, or MP4 and write to [output].
     *
     * @param format Must be `"apng"`, `"webp"`, or `"mp4"`.
     * @throws ScriptEvaluationException if the timeline is empty (no animations).
     */
    private fun writeAnimated(
        output: Path,
        animatedSvg: String,
        timeline: SmilTimeline,
        format: String,
        width: Int,
    ) {
        if (!timeline.animations.any()) {
            throw ScriptEvaluationException(
                message =
                    "Cannot export animated $format: the diagram produced no SMIL animations. " +
                        "Check that the trace file contains relevant entries or that the diagram type supports animation.",
            )
        }
        val animFormat =
            when (format) {
                "apng" -> AnimFormat.APNG
                "webp" -> AnimFormat.WEBP
                "mp4" -> AnimFormat.MP4
                else -> error("Unreachable: unsupported animated format '$format'")
            }
        // MP4/H.264 has no standard alpha channel — force an opaque white background
        // instead of surfacing AnimEncoderException for the common case of a user simply
        // switching --format from webp/apng to mp4 without also flipping --animated options.
        // (KumlAnimRenderer still enforces the invariant defensively for direct API callers.)
        val opts =
            if (animFormat == AnimFormat.MP4) {
                AnimRenderOptions(format = animFormat, widthPx = width, transparent = false)
            } else {
                AnimRenderOptions(format = animFormat, widthPx = width)
            }
        val bytes = KumlAnimRenderer.toAnimated(animatedSvg = animatedSvg, timeline = timeline, options = opts)
        writeBinary(out = output, bytes = bytes)
    }

    private fun writeBinary(
        out: Path,
        bytes: ByteArray,
    ) {
        val file = out.toFile()
        file.parentFile?.mkdirs()
        file.writeBytes(bytes)
    }

    private fun writeText(
        out: Path,
        text: String,
    ) {
        val file = out.toFile()
        file.parentFile?.mkdirs()
        file.writeText(text, Charsets.UTF_8)
    }
}
