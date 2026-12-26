package dev.kuml.cli

import dev.kuml.blueprint.model.BlueprintDiagram
import dev.kuml.blueprint.model.BlueprintModel
import dev.kuml.bpmn.constraint.BpmnConstraintChecker
import dev.kuml.bpmn.constraint.ViolationSeverity
import dev.kuml.bpmn.constraint.displayWarningLines
import dev.kuml.bpmn.model.ChoreographyDiagram
import dev.kuml.bpmn.model.CollaborationDiagram
import dev.kuml.bpmn.model.ConversationDiagram
import dev.kuml.bpmn.model.ProcessDiagram
import dev.kuml.bpmn.model.renderableElements
import dev.kuml.cli.validate.UiValidation
import dev.kuml.core.config.KumlConfig
import dev.kuml.core.model.DiagramType
import dev.kuml.core.model.KumlDiagram
import dev.kuml.core.script.DiagramExtractor
import dev.kuml.core.script.ExtractedDiagram
import dev.kuml.core.script.KumlScriptHost
import dev.kuml.erm.model.ErmDiagram
import dev.kuml.erm.model.ErmModel
import dev.kuml.erm.model.ErmNotation
import dev.kuml.io.anim.AnimEncoderException
import dev.kuml.io.anim.AnimFormat
import dev.kuml.io.anim.AnimRenderOptions
import dev.kuml.io.anim.KumlAnimRenderer
import dev.kuml.io.latex.KumlLatexRenderer
import dev.kuml.io.latex.LatexRenderOptions
import dev.kuml.io.png.KumlPngRenderer
import dev.kuml.io.png.PngRenderOptions
import dev.kuml.io.svg.KumlSvgRenderer
import dev.kuml.io.svg.SvgRenderOptions
import dev.kuml.io.svg.activity.smil.ActivityAnimationContext
import dev.kuml.io.svg.activity.smil.ActivitySmilRenderer
import dev.kuml.io.svg.bpmn.smil.BpmnAnimationContext
import dev.kuml.io.svg.bpmn.smil.BpmnSmilRenderer
import dev.kuml.io.svg.stm.smil.StmAnimationContext
import dev.kuml.io.svg.stm.smil.StmSmilRenderer
import dev.kuml.io.svg.toSvgFile
import dev.kuml.io.svg.ui.UiRenderException
import dev.kuml.io.svg.ui.UiRenderSelection
import dev.kuml.io.svg.ui.UiRendering
import dev.kuml.io.svg.ui.UiTheme
import dev.kuml.io.svg.uml.smil.SequenceAnimationContext
import dev.kuml.io.svg.uml.smil.SequenceSmilRenderer
import dev.kuml.layout.DiagramKind
import dev.kuml.layout.LayoutEngineId
import dev.kuml.layout.LayoutEngineRegistry
import dev.kuml.layout.LayoutHints
import dev.kuml.layout.LayoutResult
import dev.kuml.layout.bridge.C4ContentSizeProvider
import dev.kuml.layout.bridge.C4LayoutBridge
import dev.kuml.layout.bridge.DiagramLayoutSetup
import dev.kuml.layout.bridge.ElementLayoutHintCheck
import dev.kuml.layout.bridge.LayoutSpecRunner
import dev.kuml.layout.bridge.SpecDiagramKind
import dev.kuml.layout.bridge.Sysml2LayoutBridge
import dev.kuml.layout.bridge.UmlLayoutBridge
import dev.kuml.layout.bridge.actAspectFinding
import dev.kuml.layout.bridge.bddAspectFinding
import dev.kuml.layout.bridge.bpmn.BpmnContentSizeProvider
import dev.kuml.layout.bridge.bpmn.BpmnLayoutBridge
import dev.kuml.layout.bridge.bpmn.ChoreographyGridLayout
import dev.kuml.layout.bridge.erm.ErmRenderPlan
import dev.kuml.layout.bridge.layoutHintsFor
import dev.kuml.layout.bridge.normalizeActLayout
import dev.kuml.layout.bridge.note.NotePlacementMissCollector
import dev.kuml.layout.bridge.note.NoteUndrawnCollector
import dev.kuml.layout.bridge.stmAspectFinding
import dev.kuml.layout.bridge.ucAspectFinding
import dev.kuml.layout.bridge.withNoteRooms
import dev.kuml.layout.elk.ElkLayoutEngineProvider
import dev.kuml.layout.grid.GridLayoutEngineProvider
import dev.kuml.render.smil.SpeedFactor
import dev.kuml.render.smil.TraceFileLoader
import dev.kuml.renderer.theme.core.KumlTheme
import dev.kuml.renderer.theme.core.ThemeRegistry
import dev.kuml.runtime.TraceEntry
import dev.kuml.runtime.TraceFile
import dev.kuml.runtime.sysml2.Sysml2StateMachineAdapter
import dev.kuml.sysml2.ActDiagram
import dev.kuml.sysml2.BdDiagram
import dev.kuml.sysml2.IbdDiagram
import dev.kuml.sysml2.ParDiagram
import dev.kuml.sysml2.ReqDiagram
import dev.kuml.sysml2.SeqDiagram
import dev.kuml.sysml2.StmDiagram
import dev.kuml.sysml2.UcDiagram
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
    private const val PAR_INCLUDE_NO_EFFECT_CODE = 442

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

    /** Prints the `PAR442` finding (and only that one) of [diagram] to stderr in the same format as [report]. */
    private fun reportParIncludeWarnings(
        model: dev.kuml.sysml2.Sysml2Model,
        diagram: ParDiagram,
    ) {
        dev.kuml.sysml2.constraint.Sysml2ParChecker
            .check(model = model, diagram = diagram)
            .filter { it.code == PAR_INCLUDE_NO_EFFECT_CODE }
            .forEach { System.err.println("[kuml] WARNING [PAR${it.code}] ${it.message} Hint: ${it.hint}") }
    }

    /**
     * Runs [engine] with the diagram's `layout { }` spec applied (PAL wave 2B) and prints the spec
     * diagnostics (`KUML-LAYOUT-*`) as warnings. Never aborts the render.
     */
    private fun layoutWithSpec(
        engine: dev.kuml.layout.KumlLayoutEngine,
        graph: dev.kuml.layout.LayoutGraph,
        hints: LayoutHints,
        spec: dev.kuml.core.model.layout.LayoutSpec?,
        kind: SpecDiagramKind,
        diagramName: String? = null,
    ): LayoutResult {
        val outcome =
            LayoutSpecRunner.layout(engine = engine, graph = graph, hints = hints, spec = spec, kind = kind, diagramName = diagramName)
        report(outcome.findings)
        return outcome.result
    }

    /**
     * Nacharbeit 73: like [layoutWithSpec] for state machines, but `layout.aspectRatio` is measured on the FINAL image
     * (engine canvas plus the 64 px renderer padding on each side), not on the engine canvas the runner sees.
     */
    private fun layoutWithSpecMeasuredOnFinalImage(
        engine: dev.kuml.layout.KumlLayoutEngine,
        graph: dev.kuml.layout.LayoutGraph,
        hints: LayoutHints,
        spec: dev.kuml.core.model.layout.LayoutSpec?,
        kind: SpecDiagramKind,
        diagramName: String? = null,
        paddingPx: Float = 64f,
    ): LayoutResult {
        val outcome =
            LayoutSpecRunner.layout(engine = engine, graph = graph, hints = hints, spec = spec, kind = kind, diagramName = diagramName)
        report(outcome.findings.filter { it.code != dev.kuml.core.model.layout.LayoutCodes.ASPECT_UNREACHED })
        spec?.aspectRatio?.let { target ->
            val padding = 2.0 * paddingPx
            report(
                listOfNotNull(
                    stmAspectFinding(
                        canvasWidth = outcome.result.canvas.width + padding,
                        canvasHeight = outcome.result.canvas.height + padding,
                        target = target,
                        directionExplicit = spec.direction != null,
                    ),
                ),
            )
        }
        return outcome.result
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

        // Note diagnostics (unknown anchors, NOTE_TRUNCATED) — printed as warnings, never abort the render.
        noteFindings.forEach { f ->
            System.err.println(
                "[kuml] ${if (f.isError) "ERROR" else "WARNING"} [${f.code}] ${f.message}${f.sourceLine?.let { " (line $it)" }.orEmpty()}",
            )
        }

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
        run {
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
        // UML-0024: hints, sizes and engine come from the derivation shared by all render paths.
        ensureEnginesRegistered()
        val setup = DiagramLayoutSetup.derive(diagram = diagram, engineOverride = layoutEngineOverride)
        val hints = setup.hints
        val layoutGraph = UmlLayoutBridge.toLayoutGraph(diagram = diagram, sizeProvider = setup.sizeProvider)
        val engine = setup.engine()
        val umlSpecKind = setup.specKind
        report(
            ElementLayoutHintCheck.findings(
                graph = layoutGraph,
                engineId = engine.id,
                capabilities = engine.capabilities,
                kind = umlSpecKind,
            ),
        )
        val layoutResult: LayoutResult =
            if (diagram.type == DiagramType.STATE) {
                layoutWithSpecMeasuredOnFinalImage(
                    engine = engine,
                    graph = layoutGraph,
                    hints = hints,
                    spec = diagram.layout,
                    kind = umlSpecKind,
                    diagramName = diagram.name,
                    paddingPx = SvgRenderOptions().paddingPx,
                )
            } else {
                layoutWithSpec(
                    engine = engine,
                    graph = layoutGraph,
                    hints = hints,
                    spec = diagram.layout,
                    kind = umlSpecKind,
                    diagramName = diagram.name,
                )
            }
        when (format) {
            "svg", "apng", "webp", "mp4" -> {
                when {
                    animated && diagram.type == DiagramType.STATE -> {
                        val sm = diagram.elements.filterIsInstance<dev.kuml.uml.UmlStateMachine>().firstOrNull()
                        if (sm != null) {
                            val trace = loadOrSynthesiseStmTrace(file = traceFile, sm = sm)
                            val svgOptions = SvgRenderOptions(watermark = watermark)
                            val result =
                                StmSmilRenderer.render(
                                    diagram = diagram,
                                    stateMachine = sm,
                                    layoutResult = layoutResult,
                                    theme = theme,
                                    options = svgOptions,
                                    trace = trace,
                                    context = StmAnimationContext(speedFactor = SpeedFactor(speed)),
                                )
                            if (format == "svg") {
                                writeText(out = output, text = result.svg)
                            } else {
                                writeAnimated(
                                    output = output,
                                    animatedSvg = result.svg,
                                    timeline = result.timeline,
                                    format = format,
                                    width = width,
                                )
                            }
                        } else {
                            KumlSvgRenderer.toSvgFile(
                                diagram = diagram,
                                layoutResult = layoutResult,
                                out = output,
                                theme = theme,
                                options = SvgRenderOptions(watermark = watermark),
                            )
                        }
                    }
                    animated && diagram.type == DiagramType.ACTIVITY -> {
                        val actEdges = diagram.elements.filterIsInstance<dev.kuml.uml.UmlActivityEdge>()
                        val trace = loadOrSynthesiseActivityTrace(file = traceFile, edges = actEdges)
                        val svgOptions = SvgRenderOptions(watermark = watermark)
                        val result =
                            ActivitySmilRenderer.render(
                                diagram = diagram,
                                activityEdges = actEdges,
                                layoutResult = layoutResult,
                                theme = theme,
                                options = svgOptions,
                                trace = trace,
                                context = ActivityAnimationContext(speedFactor = SpeedFactor(speed)),
                            )
                        if (format == "svg") {
                            writeText(out = output, text = result.svg)
                        } else {
                            writeAnimated(
                                output = output,
                                animatedSvg = result.svg,
                                timeline = result.timeline,
                                format = format,
                                width = width,
                            )
                        }
                    }
                    animated && diagram.type == DiagramType.SEQUENCE -> {
                        // Sequence Diagram animated rendering — trace-driven via SequenceSmilRenderer.
                        // Requires a kuml.trace.v1 JSON file with MessageSent entries.
                        // Falls back to static SVG when no trace file is provided.
                        val trace = traceFile?.let { TraceFileLoader.load(file = it) }
                        if (trace == null) {
                            System.err.println(
                                "[kuml] WARNING: --animated requested for UML Sequence but no --trace file provided. " +
                                    "Sequence animation requires a kuml.trace.v1 JSON file with MessageSent entries. " +
                                    "Falling back to static SVG.",
                            )
                        }
                        val result =
                            SequenceSmilRenderer.render(
                                diagram = diagram,
                                layoutResult = layoutResult,
                                theme = theme,
                                options = SvgRenderOptions(watermark = watermark),
                                trace = trace,
                                context = SequenceAnimationContext(speedFactor = SpeedFactor(speed)),
                            )
                        if (format == "svg") {
                            writeText(out = output, text = result.svg)
                        } else {
                            writeAnimated(
                                output = output,
                                animatedSvg = result.svg,
                                timeline = result.timeline,
                                format = format,
                                width = width,
                            )
                        }
                    }
                    animated && format in setOf("apng", "webp", "mp4") -> {
                        throw ScriptEvaluationException(
                            message =
                                "Animated ${format.uppercase()} export is not supported for diagram type ${diagram.type}. " +
                                    "Supported types: STATE, ACTIVITY, SEQUENCE.",
                        )
                    }
                    else ->
                        KumlSvgRenderer.toSvgFile(
                            diagram = diagram,
                            layoutResult = layoutResult,
                            out = output,
                            theme = theme,
                            options = SvgRenderOptions(watermark = watermark),
                        )
                }
            }
            "png" -> {
                // StaticSnapshotMode.STRIPPED is always correct for PNG: the KumlPngRenderer
                // rasterises the static SVG produced by KumlSvgRenderer directly (no SMIL is
                // injected into that path). If `animated=true` reaches here (bypassing the CLI
                // guard), SMIL stripping is still guaranteed because SMIL is never generated for
                // PNG — we only use the non-SMIL renderer branch. This comment documents the
                // design intent so the guarantee is explicit rather than incidental.
                val pngBytes =
                    KumlPngRenderer.toPng(
                        diagram = diagram,
                        layoutResult = layoutResult,
                        theme = theme,
                        options = PngRenderOptions(widthPx = width),
                        svgOptions = SvgRenderOptions(watermark = watermark),
                    )
                writeBinary(out = output, bytes = pngBytes)
            }
            "latex" -> {
                val opts = latex
                val tex = KumlLatexRenderer.toLatex(diagram = diagram, layoutResult = layoutResult, options = opts)
                writeText(out = output, text = tex)
            }
            else -> throw ScriptEvaluationException(message = "Unsupported format: $format")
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
            TraceFileLoader.load(file = file)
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
            TraceFileLoader.load(file = file)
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
     * SysML 2 render-Branch (V2.0.4 BDD, V2.0.6 IBD, V2.0.7 UC, V2.0.8 REQ,
     * V2.0.9 STM, V2.0.10 ACT, V2.0.11 SEQ, V2.0.12 PAR).
     *
     * Bridge → ELK Layout → Render (SVG / LaTeX / PNG). Dispatch in zwei
     * Stufen:
     *  1. auf den Diagrammtyp (BDD/IBD/UC/REQ/STM/ACT/SEQ/PAR) — Bridge-Aufruf
     *     + Renderer-Wahl.
     *  2. auf das Ausgabeformat (svg/latex/png).
     *
     * Seit V2.0.14 unterstützen alle acht Diagramm-Typen den PNG-Export. Der
     * SVG-Pfad ist seit V2.0.13 vollständig (Stereotyp-Labels, gestrichelte
     * Linien, Pfeilköpfe), Batik rasterisiert den SVG-String unverändert zu
     * PNG. Es gibt keine SysML-2-spezifischen Render-Optionen für PNG — die
     * Stereotyp-Styles sind im SVG bereits vorhanden.
     *
     * Die acht Diagramm-Typ-Branches haben weitgehend dieselbe Form
     * (Bridge → Layout → Format-Dispatch); das `width` für PNG wird
     * durchgereicht.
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
        // SysML 2 uses ELK (same as all other diagram types)
        ensureEnginesRegistered()
        val sysml2Engine =
            LayoutEngineRegistry.get("elk.layered")
                ?: error("ELK layout engine not available for SysML 2 diagrams.")
        when (val diagram = extracted.diagram) {
            is BdDiagram -> {
                val layoutGraph = Sysml2LayoutBridge.toLayoutGraph(model = model, diagram = diagram)
                // Nacharbeit 83: with an explicit aspectRatio the runner's ASPECT_UNREACHED (engine canvas) is replaced by a
                // measurement on the final image, label overhang included. Without it the runner's behaviour is unchanged.
                val bddOutcome =
                    LayoutSpecRunner.layout(
                        engine = sysml2Engine,
                        graph = layoutGraph,
                        hints = Sysml2LayoutBridge.layoutHintsFor(model = model, diagram = diagram),
                        spec = diagram.layout,
                        kind = SpecDiagramKind.SYSML2_BDD,
                        diagramName = diagram.name,
                    )
                val bddTarget = diagram.layout?.aspectRatio
                if (bddTarget == null) {
                    report(bddOutcome.findings)
                } else {
                    report(bddOutcome.findings.filter { it.code != dev.kuml.core.model.layout.LayoutCodes.ASPECT_UNREACHED })
                    val final =
                        KumlSvgRenderer.bddFinalCanvas(
                            model = model,
                            diagram = diagram,
                            layoutResult = bddOutcome.result,
                            paddingPx = SvgRenderOptions.DEFAULT.paddingPx,
                        )
                    report(
                        listOfNotNull(
                            bddAspectFinding(
                                canvasWidth = final.width.toDouble(),
                                canvasHeight = final.height.toDouble(),
                                target = bddTarget,
                                directionExplicit = diagram.layout?.direction != null,
                            ),
                        ),
                    )
                }
                val layoutResult: LayoutResult = bddOutcome.result
                when (format) {
                    "svg" ->
                        writeText(
                            out = output,
                            text =
                                KumlSvgRenderer.toSvg(
                                    model = model,
                                    diagram = diagram,
                                    layoutResult = layoutResult,
                                    theme = theme,
                                    options = SvgRenderOptions(watermark = watermark),
                                ),
                        )
                    "latex" ->
                        writeText(
                            out = output,
                            text =
                                KumlLatexRenderer.toLatex(
                                    model = model,
                                    diagram = diagram,
                                    layoutResult = layoutResult,
                                    options = latex,
                                ),
                        )
                    "png" ->
                        writeSysml2Png(
                            model = model,
                            diagram = diagram,
                            layoutResult = layoutResult,
                            theme = theme,
                            width = width,
                            output = output,
                            watermark = watermark,
                        )
                    else -> throw ScriptEvaluationException(message = "Unsupported format: $format")
                }
            }
            is IbdDiagram -> {
                val layoutGraph = Sysml2LayoutBridge.toLayoutGraph(model = model, diagram = diagram)
                val layoutResult: LayoutResult =
                    layoutWithSpec(
                        engine = sysml2Engine,
                        graph = layoutGraph,
                        hints = Sysml2LayoutBridge.layoutHintsFor(model = model, diagram = diagram),
                        spec = diagram.layout,
                        kind = SpecDiagramKind.SYSML2_IBD,
                        diagramName = diagram.name,
                    )
                // PAL Welle Y4: second layout with note room, asked for by the renderer only when a note hint is missed; its
                // layout findings are not reported (the findings of the first layout stand).
                val ibdRelayout: (Map<dev.kuml.layout.NodeId, dev.kuml.layout.NoteRoom>) -> LayoutResult = { rooms ->
                    LayoutSpecRunner
                        .layout(
                            engine = sysml2Engine,
                            graph = layoutGraph.withNoteRooms(rooms),
                            hints = Sysml2LayoutBridge.layoutHintsFor(model = model, diagram = diagram),
                            spec = diagram.layout,
                            kind = SpecDiagramKind.SYSML2_IBD,
                            diagramName = diagram.name,
                        ).result
                }
                when (format) {
                    "svg" ->
                        writeText(
                            out = output,
                            text =
                                KumlSvgRenderer.toSvg(
                                    model = model,
                                    diagram = diagram,
                                    layoutResult = layoutResult,
                                    theme = theme,
                                    options = SvgRenderOptions(watermark = watermark),
                                    relayout = ibdRelayout,
                                ),
                        )
                    "latex" ->
                        writeText(
                            out = output,
                            text =
                                KumlLatexRenderer.toLatex(
                                    model = model,
                                    diagram = diagram,
                                    layoutResult = layoutResult,
                                    options = latex,
                                ),
                        )
                    "png" ->
                        writeSysml2Png(
                            model = model,
                            diagram = diagram,
                            layoutResult = layoutResult,
                            theme = theme,
                            width = width,
                            output = output,
                            watermark = watermark,
                            ibdRelayout = ibdRelayout,
                        )
                    else -> throw ScriptEvaluationException(message = "Unsupported format: $format")
                }
            }
            is UcDiagram -> {
                val layoutGraph = Sysml2LayoutBridge.toLayoutGraph(model = model, diagram = diagram)
                // Nacharbeit 74: with an explicit aspectRatio the runner's ASPECT_UNREACHED (engine canvas, one direction) is
                // replaced by a measurement on the final image. Without it the runner's behaviour is unchanged.
                val ucOutcome =
                    LayoutSpecRunner.layout(
                        engine = sysml2Engine,
                        graph = layoutGraph,
                        hints = Sysml2LayoutBridge.layoutHintsFor(model = model, diagram = diagram),
                        spec = diagram.layout,
                        kind = SpecDiagramKind.SYSML2_UC,
                        diagramName = diagram.name,
                    )
                val ucTarget = diagram.layout?.aspectRatio
                if (ucTarget == null) {
                    report(ucOutcome.findings)
                } else {
                    report(ucOutcome.findings.filter { it.code != dev.kuml.core.model.layout.LayoutCodes.ASPECT_UNREACHED })
                    val final =
                        KumlSvgRenderer.ucFinalCanvas(
                            model = model,
                            diagram = diagram,
                            layoutResult = ucOutcome.result,
                            paddingPx = SvgRenderOptions.DEFAULT.paddingPx,
                        )
                    report(
                        listOfNotNull(
                            ucAspectFinding(
                                canvasWidth = final.width.toDouble(),
                                canvasHeight = final.height.toDouble(),
                                target = ucTarget,
                                wrapColumnsExplicit = diagram.layout?.wrapColumns != null,
                            ),
                        ),
                    )
                }
                val layoutResult: LayoutResult = ucOutcome.result
                when (format) {
                    "svg" ->
                        writeText(
                            out = output,
                            text =
                                KumlSvgRenderer.toSvg(
                                    model = model,
                                    diagram = diagram,
                                    layoutResult = layoutResult,
                                    theme = theme,
                                    options = SvgRenderOptions(watermark = watermark),
                                ),
                        )
                    "latex" ->
                        writeText(
                            out = output,
                            text =
                                KumlLatexRenderer.toLatex(
                                    model = model,
                                    diagram = diagram,
                                    layoutResult = layoutResult,
                                    options = latex,
                                ),
                        )
                    "png" ->
                        writeSysml2Png(
                            model = model,
                            diagram = diagram,
                            layoutResult = layoutResult,
                            theme = theme,
                            width = width,
                            output = output,
                            watermark = watermark,
                        )
                    else -> throw ScriptEvaluationException(message = "Unsupported format: $format")
                }
            }
            is ReqDiagram -> {
                val layoutGraph = Sysml2LayoutBridge.toLayoutGraph(model = model, diagram = diagram)
                // V2.0.8+: REQ diagrams carry stereotype labels on every edge
                // («satisfy», «verify», «deriveReq», «containment»). With the
                // default 40 px node-to-node spacing these labels overlap adjacent
                // nodes and each other. Increase spacing analogously to what was
                // done for STM (V2.0.44) and ACT (V2.0.45):
                //  - `nodeToNode = 80f` — gives room for label text between
                //    requirement boxes (280 px wide each).
                //  - `layerToLayer = 100f` — edge labels sit at the midpoint of
                //    inter-layer arrows; the wider gap clears them of node borders.
                //  - `edgeToEdge = 20f` — multiple parallel satisfy-edges fan out
                //    from Vehicle; a bit more room reduces ribbon bundling.
                val layoutResult: LayoutResult =
                    layoutWithSpec(
                        engine = sysml2Engine,
                        graph = layoutGraph,
                        hints = Sysml2LayoutBridge.layoutHintsFor(model = model, diagram = diagram),
                        spec = diagram.layout,
                        kind = SpecDiagramKind.SYSML2_REQ,
                        diagramName = diagram.name,
                    )
                when (format) {
                    "svg" ->
                        writeText(
                            out = output,
                            text =
                                KumlSvgRenderer.toSvg(
                                    model = model,
                                    diagram = diagram,
                                    layoutResult = layoutResult,
                                    theme = theme,
                                    options = SvgRenderOptions(paddingPx = 64f, watermark = watermark),
                                ),
                        )
                    "latex" ->
                        writeText(
                            out = output,
                            text =
                                KumlLatexRenderer.toLatex(
                                    model = model,
                                    diagram = diagram,
                                    layoutResult = layoutResult,
                                    options = latex,
                                ),
                        )
                    "png" ->
                        writeSysml2Png(
                            model = model,
                            diagram = diagram,
                            layoutResult = layoutResult,
                            theme = theme,
                            width = width,
                            output = output,
                            watermark = watermark,
                            paddingPx = 64f,
                        )
                    else -> throw ScriptEvaluationException(message = "Unsupported format: $format")
                }
            }
            is StmDiagram -> {
                val layoutGraph = Sysml2LayoutBridge.toLayoutGraph(model = model, diagram = diagram)
                // V2.0.44: STM diagrams pack many edge labels (`event [guard] / action`)
                // around shared states (e.g. a global Off-state reached from every
                // other state on `powerOff`). Default spacing of 40px node-to-node
                // and 12px edge-to-edge causes label overlap. Increase both so the
                // routing pass has room to place labels without crowding.
                val layoutResult: LayoutResult =
                    layoutWithSpecMeasuredOnFinalImage(
                        engine = sysml2Engine,
                        graph = layoutGraph,
                        hints = Sysml2LayoutBridge.layoutHintsFor(model = model, diagram = diagram),
                        spec = diagram.layout,
                        kind = SpecDiagramKind.SYSML2_STM,
                        diagramName = diagram.name,
                    )
                val stmOptions = SvgRenderOptions(paddingPx = 64f, watermark = watermark)
                when (format) {
                    "svg", "apng", "webp", "mp4" -> {
                        val baseSvg =
                            KumlSvgRenderer.toSvg(
                                model = model,
                                diagram = diagram,
                                layoutResult = layoutResult,
                                theme = theme,
                                options = stmOptions,
                            )
                        val wantsAnimation = animated || format in setOf("apng", "webp", "mp4")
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
                                StmSmilRenderer.renderWithBaseSvg(
                                    baseSvg = baseSvg,
                                    stateMachine = umlSm,
                                    layoutResult = layoutResult,
                                    options = stmOptions,
                                    trace = trace,
                                    context = ctx,
                                )
                            when {
                                format in setOf("apng", "webp", "mp4") ->
                                    writeAnimated(
                                        output = output,
                                        animatedSvg = result.svg,
                                        timeline = result.timeline,
                                        format = format,
                                        width = width,
                                    )
                                animated -> writeText(out = output, text = result.svg)
                                else -> writeText(out = output, text = baseSvg)
                            }
                        }
                    }
                    "latex" ->
                        writeText(
                            out = output,
                            text =
                                KumlLatexRenderer.toLatex(
                                    model = model,
                                    diagram = diagram,
                                    layoutResult = layoutResult,
                                    options = latex,
                                ),
                        )
                    "png" ->
                        writeSysml2Png(
                            model = model,
                            diagram = diagram,
                            layoutResult = layoutResult,
                            theme = theme,
                            width = width,
                            output = output,
                            watermark = watermark,
                            paddingPx = 64f,
                        )
                    else -> throw ScriptEvaluationException(message = "Unsupported format: $format")
                }
            }
            is ActDiagram -> {
                val layoutGraph = Sysml2LayoutBridge.toLayoutGraph(model = model, diagram = diagram)
                // V2.0.45 — ACT diagrams need roomier spacing than the global
                // default to keep pin labels off neighbouring action boxes and
                // to keep edge labels (`[guard]`, `[ObjectType]`) clear of
                // partition header bars.
                //  - `nodeToNode = 100f` (was 40f) — pin labels are up to ~70 px
                //    wide; two opposing labels need ≥ 140 px between adjacent
                //    actions plus breathing room.
                //  - `layerToLayer = 100f` (was 60f) — edge labels live on the
                //    midpoint of inter-layer arrows; the wider gap pushes them
                //    out of the partition header band (24 px) underneath the
                //    upstream partition's bottom edge.
                // Nacharbeit 71: the runner measures the engine canvas, which swimlane columns and note columns change
                // afterwards. Its ASPECT_UNREACHED is therefore dropped here and re-measured on the final image below.
                val actOutcome =
                    LayoutSpecRunner.layout(
                        engine = sysml2Engine,
                        graph = layoutGraph,
                        hints = Sysml2LayoutBridge.layoutHintsFor(model = model, diagram = diagram),
                        spec = diagram.layout,
                        kind = SpecDiagramKind.SYSML2_ACT,
                        diagramName = diagram.name,
                    )
                report(actOutcome.findings.filter { it.code != dev.kuml.core.model.layout.LayoutCodes.ASPECT_UNREACHED })
                val layoutResult: LayoutResult = actOutcome.result
                diagram.layout?.aspectRatio?.let { target ->
                    val final =
                        KumlSvgRenderer.actFinalCanvas(model = model, diagram = diagram, layoutResult = layoutResult, paddingPx = 64f)
                    report(
                        listOfNotNull(
                            actAspectFinding(
                                canvasWidth = final.width.toDouble(),
                                canvasHeight = final.height.toDouble(),
                                target = target,
                                hasNoteColumns = final.hasNotes,
                            ),
                        ),
                    )
                }
                // PAL 2F: a region frame that still overlaps a foreign node after the displacement rounds is reported as
                // KUML-LAYOUT-W006 (the render itself still succeeds). Same normalisation the SVG renderer applies.
                report(
                    Sysml2LayoutBridge
                        .normalizeActLayout(model = model, diagram = diagram, layoutResult = layoutResult)
                        .warnings
                        .filter { it.code == dev.kuml.core.model.layout.LayoutCodes.REGION_OVERLAP }
                        .map { w ->
                            dev.kuml.layout.bridge
                                .LayoutSpecFinding(code = w.code, message = w.message)
                        },
                )
                val actOptions = SvgRenderOptions(paddingPx = 64f, watermark = watermark)
                when (format) {
                    "svg", "apng", "webp", "mp4" -> {
                        val baseSvg =
                            KumlSvgRenderer.toSvg(
                                model = model,
                                diagram = diagram,
                                layoutResult = layoutResult,
                                theme = theme,
                                options = actOptions,
                            )
                        // Build UmlActivityEdge list from model for path resolution
                        val visible = diagram.elementIds.toSet()
                        val actEdges =
                            buildList<dev.kuml.uml.UmlActivityEdge> {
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
                        val trace = loadOrSynthesiseActivityTrace(file = traceFile, edges = actEdges)
                        val ctx = ActivityAnimationContext(speedFactor = SpeedFactor(speed))
                        val result =
                            ActivitySmilRenderer.renderWithBaseSvg(
                                baseSvg = baseSvg,
                                activityEdges = actEdges,
                                layoutResult = layoutResult,
                                options = actOptions,
                                trace = trace,
                                context = ctx,
                            )
                        when {
                            format in setOf("apng", "webp", "mp4") ->
                                writeAnimated(
                                    output = output,
                                    animatedSvg = result.svg,
                                    timeline = result.timeline,
                                    format = format,
                                    width = width,
                                )
                            animated -> writeText(out = output, text = result.svg)
                            else -> writeText(out = output, text = baseSvg)
                        }
                    }
                    "latex" ->
                        writeText(
                            out = output,
                            text =
                                KumlLatexRenderer.toLatex(
                                    model = model,
                                    diagram = diagram,
                                    layoutResult = layoutResult,
                                    options = latex,
                                ),
                        )
                    "png" ->
                        writeSysml2Png(
                            model = model,
                            diagram = diagram,
                            layoutResult = layoutResult,
                            theme = theme,
                            width = width,
                            output = output,
                            watermark = watermark,
                            paddingPx = 64f,
                        )
                    else -> throw ScriptEvaluationException(message = "Unsupported format: $format")
                }
            }
            is SeqDiagram -> {
                val layoutGraph = Sysml2LayoutBridge.toLayoutGraph(model = model, diagram = diagram)
                val layoutResult: LayoutResult =
                    layoutWithSpec(
                        engine = sysml2Engine,
                        graph = layoutGraph,
                        hints = Sysml2LayoutBridge.layoutHintsFor(model = model, diagram = diagram),
                        spec = diagram.layout,
                        kind = SpecDiagramKind.SYSML2_SEQ,
                        diagramName = diagram.name,
                    )
                when (format) {
                    "svg" ->
                        writeText(
                            out = output,
                            text =
                                KumlSvgRenderer.toSvg(
                                    model = model,
                                    diagram = diagram,
                                    layoutResult = layoutResult,
                                    theme = theme,
                                    options = SvgRenderOptions(watermark = watermark),
                                ),
                        )
                    "latex" ->
                        writeText(
                            out = output,
                            text =
                                KumlLatexRenderer.toLatex(
                                    model = model,
                                    diagram = diagram,
                                    layoutResult = layoutResult,
                                    options = latex,
                                ),
                        )
                    "png" ->
                        writeSysml2Png(
                            model = model,
                            diagram = diagram,
                            layoutResult = layoutResult,
                            theme = theme,
                            width = width,
                            output = output,
                            watermark = watermark,
                        )
                    else -> throw ScriptEvaluationException(message = "Unsupported format: $format")
                }
            }
            is ParDiagram -> {
                val layoutGraph =
                    Sysml2LayoutBridge.toLayoutGraph(
                        model = model,
                        diagram = diagram,
                        sizeProvider = Sysml2LayoutBridge.parContentAwareSizeProvider(model),
                    )
                val layoutResult: LayoutResult =
                    layoutWithSpec(
                        engine = sysml2Engine,
                        graph = layoutGraph,
                        hints = Sysml2LayoutBridge.layoutHintsFor(model = model, diagram = diagram),
                        spec = diagram.layout,
                        kind = SpecDiagramKind.SYSML2_PAR,
                        diagramName = diagram.name,
                    )
                // PAR442: include(attributeDef) has no effect in a parametric diagram. `kuml validate` reports it; render says so too.
                reportParIncludeWarnings(model = model, diagram = diagram)
                // PAL 2C-b3: a binding label without a free spot is reported as KUML-LAYOUT-W005 (the render itself still succeeds).
                report(
                    Sysml2LayoutBridge.parLabelWarnings(
                        KumlSvgRenderer.parLabelPlan(model = model, diagram = diagram, layoutResult = layoutResult),
                    ),
                )
                when (format) {
                    "svg" ->
                        writeText(
                            out = output,
                            text =
                                KumlSvgRenderer.toSvg(
                                    model = model,
                                    diagram = diagram,
                                    layoutResult = layoutResult,
                                    theme = theme,
                                    options = SvgRenderOptions(watermark = watermark),
                                ),
                        )
                    "latex" ->
                        writeText(
                            out = output,
                            text =
                                KumlLatexRenderer.toLatex(
                                    model = model,
                                    diagram = diagram,
                                    layoutResult = layoutResult,
                                    options = latex,
                                ),
                        )
                    "png" ->
                        writeSysml2Png(
                            model = model,
                            diagram = diagram,
                            layoutResult = layoutResult,
                            theme = theme,
                            width = width,
                            output = output,
                            watermark = watermark,
                        )
                    else -> throw ScriptEvaluationException(message = "Unsupported format: $format")
                }
            }
            is dev.kuml.sysml2.Sysml2PackageDiagram -> {
                // Wave 2I-a: refuse an unsupported format before any layout work, with a plain message instead of a stack trace.
                if (format == "latex") throw ScriptEvaluationException(message = KumlLatexRenderer.PACKAGE_DIAGRAM_UNSUPPORTED)
                val layoutGraph = Sysml2LayoutBridge.toLayoutGraph(model = model, diagram = diagram)
                val layoutResult: LayoutResult =
                    layoutWithSpec(
                        engine = sysml2Engine,
                        graph = layoutGraph,
                        hints = Sysml2LayoutBridge.layoutHintsFor(model = model, diagram = diagram),
                        spec = diagram.layout,
                        kind = SpecDiagramKind.SYSML2_PKG,
                        diagramName = diagram.name,
                    )
                when (format) {
                    "svg" ->
                        writeText(
                            out = output,
                            text =
                                KumlSvgRenderer.toSvg(
                                    model = model,
                                    diagram = diagram,
                                    layoutResult = layoutResult,
                                    theme = theme,
                                    options = SvgRenderOptions(paddingPx = 64f, watermark = watermark),
                                ),
                        )
                    "png" ->
                        writeSysml2Png(
                            model = model,
                            diagram = diagram,
                            layoutResult = layoutResult,
                            theme = theme,
                            width = width,
                            output = output,
                            watermark = watermark,
                            paddingPx = 64f,
                        )
                    else -> throw ScriptEvaluationException(message = "Unsupported format: $format")
                }
            }
        }
    }

    /**
     * Gemeinsamer PNG-Helfer für alle acht SysML-2-Diagrammtypen (V2.0.14).
     * Nutzt den generischen `toPng(Sysml2Model, Sysml2Diagram, …)`-Overload
     * von [KumlPngRenderer], der intern auf den versiegelten Subtyp dispatcht.
     */
    private fun writeSysml2Png(
        model: dev.kuml.sysml2.Sysml2Model,
        diagram: dev.kuml.sysml2.Sysml2Diagram,
        layoutResult: LayoutResult,
        theme: KumlTheme,
        width: Int,
        output: Path,
        watermark: Boolean = false,
        // PAL Welle D (Punkt 11): must equal the padding of the SVG branch of the same diagram type, otherwise the PNG
        // is rasterised from a different SVG (different canvas, aspect ratio) than the file `--format svg` writes.
        paddingPx: Float = SvgRenderOptions.DEFAULT.paddingPx,
        ibdRelayout: ((Map<dev.kuml.layout.NodeId, dev.kuml.layout.NoteRoom>) -> LayoutResult)? = null,
    ) {
        val pngBytes =
            KumlPngRenderer.toPng(
                model = model,
                diagram = diagram,
                layoutResult = layoutResult,
                theme = theme,
                options = PngRenderOptions(widthPx = width),
                svgOptions = SvgRenderOptions(paddingPx = paddingPx, watermark = watermark),
                ibdRelayout = ibdRelayout,
            )
        writeBinary(out = output, bytes = pngBytes)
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
        val diagram = extracted.diagram
        val model = extracted.model
        // V2.0.x: content-aware sizing for C4 — boxes grow to fit header,
        // bold name, and (wrapped) description. Without this, every C4 node
        // got the constant 160×80 fallback and long descriptions overflowed
        // visibly past the box edge (see "Enterprise Banking Landscape").
        val sizeProvider = C4ContentSizeProvider(model = model)
        val layoutGraph = C4LayoutBridge.toLayoutGraph(diagram = diagram, model = model, sizeProvider = sizeProvider)
        ensureEnginesRegistered()
        val c4Engine =
            LayoutEngineRegistry.get("elk.layered")
                ?: error("ELK layout engine not available for C4 diagrams.")
        report(
            ElementLayoutHintCheck.findings(
                graph = layoutGraph,
                engineId = c4Engine.id,
                capabilities = c4Engine.capabilities,
                kind = SpecDiagramKind.C4,
            ),
        )
        // Dynamic-Diagramme tragen typischerweise Request/Response-Paare
        // zwischen denselben Knoten — ELK platziert die beiden Pfeile auf
        // engen Parallelbahnen, sodass die Sequenznummer-Labels (jeweils
        // mit Description + optionalem `[Tech]`-Suffix) sich bei Default-
        // Spacing visuell stapeln. Wir geben dem Layout deutlich mehr Luft,
        // analog zu den Spacing-Tweaks für REQ/STM/ACT in renderSysml2:
        //  - nodeToNode: doppelte Bahn-Distanz, damit das Request/Response-
        //    Bündel zwischen den Knoten breit genug ist
        //  - layerToLayer: längere Pfeile, damit die paar-bewussten ⅓/⅔-
        //    Längsversätze in renderC4Interaction tatsächlich Distanz
        //    schaffen statt nur Phasenshift
        //  - edgeToEdge: parallele Bahnen weiter auseinander
        val hints: LayoutHints =
            if (diagram is dev.kuml.c4.model.DynamicDiagram) {
                LayoutHints.DEFAULT.copy(
                    spacing =
                        LayoutHints.DEFAULT.spacing.copy(
                            nodeToNode = 100f,
                            edgeToEdge = 28f,
                            layerToLayer = 120f,
                        ),
                )
            } else {
                LayoutHints.DEFAULT
            }
        val layoutResult: LayoutResult =
            layoutWithSpec(
                engine = c4Engine,
                graph = layoutGraph,
                hints = hints,
                spec = diagram.layout,
                kind = SpecDiagramKind.C4,
                diagramName = diagram.name,
            )
        when (format) {
            "svg" -> {
                val svg =
                    KumlSvgRenderer.toSvg(
                        diagram = diagram,
                        model = model,
                        layoutResult = layoutResult,
                        theme = theme,
                        options = SvgRenderOptions(watermark = watermark),
                    )
                writeText(out = output, text = svg)
            }
            "png" -> {
                val pngBytes =
                    KumlPngRenderer.toPng(
                        diagram = diagram,
                        model = model,
                        layoutResult = layoutResult,
                        theme = theme,
                        options = PngRenderOptions(widthPx = width),
                        svgOptions = SvgRenderOptions(watermark = watermark),
                    )
                writeBinary(out = output, bytes = pngBytes)
            }
            "latex" -> {
                val tex =
                    KumlLatexRenderer.toLatex(
                        diagram = diagram,
                        model = model,
                        layoutResult = layoutResult,
                        options = latex,
                    )
                writeText(out = output, text = tex)
            }
            else -> throw ScriptEvaluationException(message = "Unsupported format: $format")
        }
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

        ensureEnginesRegistered()
        val bpmnEngine =
            LayoutEngineRegistry.get("elk.layered")
                ?: error("ELK layout engine not available for BPMN diagrams.")

        when (bpmnDiagram) {
            is ProcessDiagram -> {
                // Build a KumlDiagram view for the SVG renderer:
                // collect all flow nodes + sequence flows of the referenced process.
                val elements: List<dev.kuml.core.model.KumlElement> =
                    model.renderableElements(bpmnDiagram)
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
                    "svg", "apng", "webp", "mp4" -> {
                        if (animated) {
                            // BPMN animated rendering — trace-driven via BpmnSmilRenderer.
                            // Unlike STM/Activity, no demo trace is synthesised for BPMN without a
                            // trace file; passing null falls back to static output (same as non-animated).
                            val trace = traceFile?.let { TraceFileLoader.load(file = it) }
                            if (trace == null) {
                                System.err.println(
                                    "[kuml] WARNING: --animated requested for BPMN but no --trace file provided. " +
                                        "BPMN animation requires a kuml.trace.v1 JSON file. Falling back to static SVG.",
                                )
                            }
                            val ctx = BpmnAnimationContext(speedFactor = SpeedFactor(speed))
                            val result =
                                BpmnSmilRenderer.render(
                                    diagram = kumlDiagram,
                                    layoutResult = layoutResult,
                                    theme = theme,
                                    options = SvgRenderOptions(watermark = watermark),
                                    trace = trace,
                                    context = ctx,
                                )
                            if (format == "svg") {
                                writeText(out = output, text = result.svg)
                            } else {
                                writeAnimated(
                                    output = output,
                                    animatedSvg = result.svg,
                                    timeline = result.timeline,
                                    format = format,
                                    width = width,
                                )
                            }
                        } else {
                            writeText(
                                out = output,
                                text =
                                    KumlSvgRenderer.toSvg(
                                        diagram = kumlDiagram,
                                        layoutResult = layoutResult,
                                        theme = theme,
                                        options = SvgRenderOptions(watermark = watermark),
                                    ),
                            )
                        }
                    }
                    "png" -> {
                        val pngBytes =
                            KumlPngRenderer.toPng(
                                diagram = kumlDiagram,
                                layoutResult = layoutResult,
                                theme = theme,
                                options = PngRenderOptions(widthPx = width),
                                svgOptions = SvgRenderOptions(watermark = watermark),
                            )
                        writeBinary(out = output, bytes = pngBytes)
                    }
                    "latex" ->
                        writeText(
                            out = output,
                            text = KumlLatexRenderer.toLatex(model = model, diagram = bpmnDiagram, options = latex),
                        )
                    else -> throw ScriptEvaluationException(message = "Unsupported format for BPMN: $format (supported: svg, png, latex)")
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
                val svgOptions = SvgRenderOptions(watermark = watermark)
                when (format) {
                    "svg" ->
                        writeText(
                            out = output,
                            text =
                                KumlSvgRenderer.toSvg(
                                    model = model,
                                    diagram = bpmnDiagram,
                                    layoutResult = layoutResult,
                                    theme = theme,
                                    options = svgOptions,
                                ),
                        )
                    "png" -> {
                        val svg =
                            KumlSvgRenderer.toSvg(
                                model = model,
                                diagram = bpmnDiagram,
                                layoutResult = layoutResult,
                                theme = theme,
                                options = svgOptions,
                            )
                        val pngBytes = KumlPngRenderer.toPng(svg = svg, options = PngRenderOptions(widthPx = width))
                        writeBinary(out = output, bytes = pngBytes)
                    }
                    "latex" ->
                        writeText(
                            out = output,
                            text = KumlLatexRenderer.toLatex(model = model, diagram = bpmnDiagram, options = latex),
                        )
                    else -> throw ScriptEvaluationException(message = "Unsupported format for BPMN: $format (supported: svg, png, latex)")
                }
            }
            is ChoreographyDiagram -> {
                // V3.2.2 — Choreography bypasses ELK entirely: deterministic custom grid layout.
                val layoutResult: LayoutResult = ChoreographyGridLayout.layout(model = model, diagram = bpmnDiagram)
                val svgOptions = SvgRenderOptions(watermark = watermark)
                when (format) {
                    "svg" ->
                        writeText(
                            out = output,
                            text =
                                KumlSvgRenderer.toSvg(
                                    model = model,
                                    diagram = bpmnDiagram,
                                    layoutResult = layoutResult,
                                    theme = theme,
                                    options = svgOptions,
                                ),
                        )
                    "png" -> {
                        val svg =
                            KumlSvgRenderer.toSvg(
                                model = model,
                                diagram = bpmnDiagram,
                                layoutResult = layoutResult,
                                theme = theme,
                                options = svgOptions,
                            )
                        val pngBytes = KumlPngRenderer.toPng(svg = svg, options = PngRenderOptions(widthPx = width))
                        writeBinary(out = output, bytes = pngBytes)
                    }
                    else -> throw ScriptEvaluationException(message = "Unsupported format for BPMN: $format (supported: svg, png)")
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
                val svgOptions = SvgRenderOptions(watermark = watermark)
                when (format) {
                    "svg" ->
                        writeText(
                            out = output,
                            text =
                                KumlSvgRenderer.toSvg(
                                    model = model,
                                    diagram = bpmnDiagram,
                                    layoutResult = layoutResult,
                                    theme = theme,
                                    options = svgOptions,
                                ),
                        )
                    "png" -> {
                        val svg =
                            KumlSvgRenderer.toSvg(
                                model = model,
                                diagram = bpmnDiagram,
                                layoutResult = layoutResult,
                                theme = theme,
                                options = svgOptions,
                            )
                        val pngBytes = KumlPngRenderer.toPng(svg = svg, options = PngRenderOptions(widthPx = width))
                        writeBinary(out = output, bytes = pngBytes)
                    }
                    else -> throw ScriptEvaluationException(message = "Unsupported format for BPMN: $format (supported: svg, png)")
                }
            }
        }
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
        @Suppress("UNUSED_PARAMETER") theme: KumlTheme,
        latex: LatexRenderOptions = LatexRenderOptions(),
    ) {
        val model: BlueprintModel = extracted.model
        val diagram: BlueprintDiagram = extracted.diagram
        // The Service Blueprint grid is fixed geometry: every layout option is reported as W001.
        LayoutSpecRunner
            .noEffectFindings(
                spec = diagram.layout,
                kind = if (diagram is dev.kuml.blueprint.model.JourneyDiagram) SpecDiagramKind.JOURNEY else SpecDiagramKind.BLUEPRINT,
                diagramName = diagram.name,
            ).let { report(it) }
        when (format) {
            "svg" -> KumlSvgRenderer.toSvgFile(model = model, diagram = diagram, out = output)
            "png" -> {
                val svg = KumlSvgRenderer.toSvg(model = model, diagram = diagram)
                val pngBytes = KumlPngRenderer.toPng(svg = svg, options = PngRenderOptions(widthPx = width))
                writeBinary(out = output, bytes = pngBytes)
            }
            "latex" -> {
                val opts = latex
                val tex = KumlLatexRenderer.toLatex(model = model, diagram = diagram, options = opts)
                writeText(out = output, text = tex)
            }
            else -> throw ScriptEvaluationException(
                message = "Unsupported format for Blueprint: $format (supported: svg, png, latex)",
            )
        }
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

        val plan =
            ErmRenderPlan.of(
                model = model,
                diagram = diagram,
                notationOverride = notationOverride?.let { ErmNotation.valueOf(it.uppercase()) },
            )
        plan.violations.forEach { v ->
            val prefix = if (v.severity == ErmViolationSeverity.ERROR) "ERM ERROR" else "ERM WARNING"
            System.err.println("[$prefix] ${v.elementId ?: "model"}: ${v.message}")
        }
        val notation = plan.notation
        val hints = plan.hints
        val graph = plan.graph

        ensureEnginesRegistered()
        val engine =
            if (layoutEngineOverride != null && layoutEngineOverride != "auto") {
                val engineId = DiagramLayoutSetup.normaliseEngineId(layoutEngineOverride)
                LayoutEngineRegistry.get(engineId)
                    ?: error(
                        "Layout engine '$layoutEngineOverride' not found. Available: ${LayoutEngineRegistry.ids().map { it.value }}",
                    )
            } else {
                LayoutEngineRegistry.pickFor(kind = DiagramKind.Generic, preferredEngineId = LayoutEngineId("elk.layered"))
                    ?: error("No layout engine available for ERM diagrams.")
            }
        val layout: LayoutResult =
            layoutWithSpec(
                engine = engine,
                graph = graph,
                hints = hints,
                spec = diagram.layout,
                kind = SpecDiagramKind.ERM,
                diagramName = diagram.name,
            )

        when (format) {
            "svg" ->
                writeText(
                    out = output,
                    text =
                        ermToSvg(
                            model = model,
                            diagram = diagram,
                            layout = layout,
                            theme = theme,
                            notation = notation,
                            watermark = watermark,
                        ),
                )
            "png" -> {
                val svg =
                    ermToSvg(model = model, diagram = diagram, layout = layout, theme = theme, notation = notation, watermark = watermark)
                val pngBytes = KumlPngRenderer.toPng(svg = svg, options = PngRenderOptions(widthPx = width))
                writeBinary(out = output, bytes = pngBytes)
            }
            "latex" ->
                writeText(
                    out = output,
                    text =
                        KumlLatexRenderer.toLatex(
                            model = model,
                            diagram = diagram,
                            layoutResult = layout,
                            notation = notation,
                            options = latex,
                        ),
                )
            else -> throw ScriptEvaluationException(
                message = "Unsupported format for ERM: $format (supported: svg, png, latex)",
            )
        }
    }

    /**
     * Renders an ERM diagram to SVG, translating any [IllegalArgumentException]
     * that [KumlSvgRenderer.toSvg] throws into a [ScriptEvaluationException].
     *
     * As of V3.4.5 all four [ErmNotation] values (MARTIN, BACHMAN, CHEN,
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
        model: ErmModel,
        diagram: ErmDiagram,
        layout: LayoutResult,
        theme: KumlTheme,
        notation: ErmNotation,
        watermark: Boolean = false,
    ): String =
        try {
            KumlSvgRenderer.toSvg(
                model = model,
                diagram = diagram,
                layoutResult = layout,
                theme = theme,
                options = SvgRenderOptions(watermark = watermark),
                notation = notation,
            )
        } catch (e: IllegalArgumentException) {
            throw ScriptEvaluationException(message = e.message ?: "Unsupported ERM notation: $notation", cause = e)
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
        timeline: dev.kuml.render.smil.SmilTimeline,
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
