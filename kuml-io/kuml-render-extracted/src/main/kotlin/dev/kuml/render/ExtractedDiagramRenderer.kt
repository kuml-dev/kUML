package dev.kuml.render

import dev.kuml.core.script.ExtractedDiagram
import dev.kuml.erm.model.ErmNotation
import dev.kuml.io.latex.LatexExportSupport
import dev.kuml.io.latex.LatexRenderOptions
import dev.kuml.io.png.KumlPngRenderer
import dev.kuml.io.png.PngRenderOptions
import dev.kuml.io.svg.ui.UiCatalog
import dev.kuml.io.svg.ui.UiCatalogEntry
import dev.kuml.io.svg.ui.UiRenderException
import dev.kuml.io.svg.ui.UiRenderOutput
import dev.kuml.io.svg.ui.UiRenderSelection
import dev.kuml.io.svg.ui.UiRendering
import dev.kuml.layout.LayoutEngineRegistry
import dev.kuml.layout.LayoutResult
import dev.kuml.layout.bridge.LayoutSpecFinding
import dev.kuml.layout.elk.ElkLayoutEngineProvider
import dev.kuml.layout.grid.GridLayoutEngineProvider
import dev.kuml.renderer.theme.core.KumlTheme
import dev.kuml.renderer.theme.core.ThemeRegistry

/** Output formats of [ExtractedDiagramRenderer]. */
public enum class RenderFormat(
    public val wireName: String,
) {
    SVG("svg"),
    PNG("png"),
    LATEX("latex"),
    ;

    public companion object {
        /** Case-insensitive lookup by wire name; `null` for an unknown format. */
        public fun parse(value: String): RenderFormat? = entries.firstOrNull { it.wireName.equals(value.trim(), ignoreCase = true) }
    }
}

/** Everything [ExtractedDiagramRenderer.render] needs besides the diagram. [theme] is resolved by the caller. */
public data class RenderRequest(
    val theme: KumlTheme,
    val format: RenderFormat = RenderFormat.SVG,
    val widthPx: Int = 1024,
    /** `null`/`auto`/`elk`/`grid`; UML only. */
    val layoutOverride: String? = null,
    /** ERM notation override (`martin`, `bachman`, `chen`, `idef1x`); `null` keeps the diagram's own. */
    val notation: String? = null,
    val standaloneTex: Boolean = false,
    val watermark: Boolean = false,
    /** UI wireframes only: which screen/variant, text scale. */
    val ui: UiRenderSelection = UiRenderSelection(),
    /** `false` draws ERM diagrams with structural errors anyway (for callers that report them themselves). */
    val blockOnErmErrors: Boolean = true,
    /** `true` passes [theme] to Blueprint/Journey diagrams; `false` draws them without theme, like `kuml render`. */
    val themeBlueprint: Boolean = false,
)

/**
 * Rendered result. [notes] carry hints that are not part of the picture (UI wireframes: what is not shown),
 * [layoutFindings] the diagnostics of the `layout { }` block (not shown by web and MCP yet).
 */
public sealed interface RenderOutput {
    public val notes: List<String>
    public val layoutFindings: List<LayoutSpecFinding>

    /** The entries of [notes] that are warnings (UI wireframes only). */
    public val warningNotes: List<String> get() = emptyList()

    public data class Svg(
        val svg: String,
        override val notes: List<String> = emptyList(),
        /** Layout the SVG was drawn from; only set for UML (lets callers derive node geometry without re-layouting). */
        val layoutResult: LayoutResult? = null,
        override val layoutFindings: List<LayoutSpecFinding> = emptyList(),
        override val warningNotes: List<String> = emptyList(),
    ) : RenderOutput

    public class Png(
        public val bytes: ByteArray,
        override val notes: List<String> = emptyList(),
        override val layoutFindings: List<LayoutSpecFinding> = emptyList(),
        override val warningNotes: List<String> = emptyList(),
    ) : RenderOutput

    public data class Latex(
        val tex: String,
        override val notes: List<String> = emptyList(),
        override val layoutFindings: List<LayoutSpecFinding> = emptyList(),
    ) : RenderOutput
}

/** One rendered view of a UI model: the image, the catalog of all views and the view that is shown. */
public data class UiViewOutput(
    val output: RenderOutput,
    val catalog: UiCatalog,
    val shown: UiCatalogEntry?,
)

/** stderr lines in the `[kuml]` style of the CLI: UI notes/warnings and `layout { }` findings. */
public fun RenderOutput.diagnosticLines(): List<String> =
    buildList {
        notes.forEach { note -> add(if (note in warningNotes) "[kuml] WARNING $note" else "[kuml] NOTE $note") }
        layoutFindings.forEach { finding ->
            add("[kuml] ${if (finding.isError) "ERROR" else "WARNING"} [${finding.code}] ${finding.message}")
        }
    }

/** Name used for image alt texts. */
public val ExtractedDiagram.displayName: String
    get() =
        when (this) {
            is ExtractedDiagram.Uml -> diagram.name
            is ExtractedDiagram.C4 -> diagram.name
            is ExtractedDiagram.Sysml2 -> diagram.name
            is ExtractedDiagram.Bpmn -> diagram.name
            is ExtractedDiagram.Blueprint -> diagram.name
            is ExtractedDiagram.Erm -> diagram.name
            is ExtractedDiagram.Ui -> model.name
        }

/**
 * The diagram cannot be rendered as requested. [code] is one of [CODE_FORMAT_UNSUPPORTED] / [CODE_RENDER_FAILED];
 * the message never contains stack traces, paths or script content.
 */
public class RenderUnsupportedException(
    public val code: String,
    message: String,
    public val validFormats: List<String>,
) : RuntimeException(message) {
    public companion object {
        public const val CODE_FORMAT_UNSUPPORTED: String = "FORMAT_UNSUPPORTED"
        public const val CODE_RENDER_FAILED: String = "RENDER_FAILED"
        public const val CODE_UNKNOWN_NOTATION: String = "UNKNOWN_NOTATION"
    }
}

/**
 * In-memory render of an [ExtractedDiagram] of any family (UML, C4, SysML 2, BPMN, Blueprint, ERM, UI) to SVG, PNG
 * or LaTeX. No files, no network. Shared by the MCP server and the web server (wave B2).
 */
public object ExtractedDiagramRenderer {
    private val registryLock = Any()

    /** Registers layout engines (grid first, then ELK — `pickFor` prefers the first) and themes. Idempotent, thread-safe. */
    public fun ensureRegistries() {
        synchronized(registryLock) {
            if (LayoutEngineRegistry.ids().isEmpty()) {
                LayoutEngineRegistry.register(GridLayoutEngineProvider())
                LayoutEngineRegistry.register(ElkLayoutEngineProvider())
            }
            if (ThemeRegistry.names().isEmpty()) {
                ThemeRegistry.loadFromClasspath()
            }
        }
    }

    /** Formats that have an output for [extracted]; [notation] is the ERM override (it can change LaTeX support). */
    public fun supportedFormats(
        extracted: ExtractedDiagram,
        notation: String? = null,
    ): List<RenderFormat> {
        val latexReason = latexUnsupportedReason(extracted = extracted, notation = notation)
        return if (latexReason == null) RenderFormat.entries else listOf(RenderFormat.SVG, RenderFormat.PNG)
    }

    /** Why [extracted] has no LaTeX output, or `null` when it has. Texts come from [LatexExportSupport] (same as the CLI). */
    public fun latexUnsupportedReason(
        extracted: ExtractedDiagram,
        notation: String? = null,
    ): String? =
        when (extracted) {
            is ExtractedDiagram.Erm ->
                LatexExportSupport.ermReason(
                    notation =
                        notation
                            ?.let { runCatching { ErmNotation.valueOf(it.uppercase()) }.getOrNull() }
                            ?: extracted.diagram.notation,
                )
            is ExtractedDiagram.Sysml2 -> LatexExportSupport.sysml2Reason(extracted.diagram)
            is ExtractedDiagram.Bpmn -> LatexExportSupport.bpmnReason(extracted.diagram)
            is ExtractedDiagram.Ui -> "LaTeX export is not available for UI diagrams"
            is ExtractedDiagram.Uml, is ExtractedDiagram.C4, is ExtractedDiagram.Blueprint -> null
        }

    /**
     * @throws RenderUnsupportedException if the format has no output for this diagram or rendering fails in a
     *   reportable way (invalid ERM notation, structural ERM errors, unavailable layout engine).
     * @throws UiRenderException never: UI problems are mapped to [RenderUnsupportedException] with `RENDER_FAILED`.
     */
    public fun render(
        extracted: ExtractedDiagram,
        request: RenderRequest,
    ): RenderOutput {
        ensureRegistries()
        val supported = supportedFormats(extracted = extracted, notation = request.notation)
        if (request.format !in supported) {
            throw RenderUnsupportedException(
                code = RenderUnsupportedException.CODE_FORMAT_UNSUPPORTED,
                message =
                    latexUnsupportedReason(extracted = extracted, notation = request.notation)
                        ?: "Format '${request.format.wireName}' is not supported for this diagram",
                validFormats = supported.map { it.wireName },
            )
        }
        if (extracted is ExtractedDiagram.Ui) return renderUi(extracted = extracted, request = request)
        if (request.format == RenderFormat.LATEX &&
            (extracted is ExtractedDiagram.Bpmn || extracted is ExtractedDiagram.Blueprint)
        ) {
            // Nacharbeit 128: no layout engine needed, like the CLI.
            return RenderOutput.Latex(
                tex =
                    DiagramEmitter.layoutFreeLatex(
                        extracted = extracted,
                        options = LatexRenderOptions(standalone = request.standaloneTex),
                    ),
                layoutFindings =
                    (extracted as? ExtractedDiagram.Blueprint)?.let { DiagramPreparation.blueprintFindings(it) }.orEmpty(),
            )
        }
        val prepared =
            DiagramPreparation.prepare(
                extracted = extracted,
                layoutOverride = request.layoutOverride,
                notation = request.notation,
                watermark = request.watermark,
                blockOnErmErrors = request.blockOnErmErrors,
            )
        return when (request.format) {
            RenderFormat.SVG ->
                RenderOutput.Svg(
                    svg =
                        DiagramEmitter.svg(
                            prepared = prepared,
                            theme = request.theme,
                            themeBlueprint = request.themeBlueprint,
                        ),
                    layoutResult = prepared.layoutResult.takeIf { extracted is ExtractedDiagram.Uml },
                    layoutFindings = prepared.layoutFindings,
                )
            RenderFormat.PNG ->
                RenderOutput.Png(
                    bytes =
                        DiagramEmitter.png(
                            prepared = prepared,
                            theme = request.theme,
                            widthPx = request.widthPx,
                            themeBlueprint = request.themeBlueprint,
                        ),
                    layoutFindings = prepared.layoutFindings,
                )
            RenderFormat.LATEX ->
                RenderOutput.Latex(
                    tex =
                        DiagramEmitter.latex(
                            prepared = prepared,
                            options = LatexRenderOptions(standalone = request.standaloneTex),
                        ),
                    layoutFindings = prepared.layoutFindings,
                )
        }
    }

    /**
     * UI wireframes for front ends that show one view at a time (web, desktop): renders the view [wantedKey], else
     * the base screen of that key, else the first view, and returns the catalog of all views. Validation errors stop
     * the render like in [render]; the notes are only the layout warnings (the front end shows what else there is).
     *
     * @throws RenderUnsupportedException for LaTeX and for a model that cannot be rendered
     */
    public fun renderUiView(
        extracted: ExtractedDiagram.Ui,
        wantedKey: String?,
        request: RenderRequest,
    ): UiViewOutput {
        ensureRegistries()
        if (request.format == RenderFormat.LATEX) {
            throw RenderUnsupportedException(
                code = RenderUnsupportedException.CODE_FORMAT_UNSUPPORTED,
                message = latexUnsupportedReason(extracted = extracted) ?: "LaTeX export is not available for UI diagrams",
                validFormats = listOf(RenderFormat.SVG.wireName, RenderFormat.PNG.wireName),
            )
        }
        return mappingUiErrors {
            UiRendering.requireRenderable(model = extracted.model)
            val catalog = UiRendering.catalog(model = extracted.model)
            val shown = catalog.resolve(wantedKey)
            val (svg, out) =
                if (shown == null) {
                    // No screens: same message as before.
                    UiRendering.singleSvg(model = extracted.model, selection = request.ui)
                } else {
                    val view =
                        UiRendering.renderEntry(
                            model = extracted.model,
                            entry = shown,
                            textScalePercent = request.ui.textScalePercent,
                        )
                    view.artefacts[0].svg to view
                }
            UiViewOutput(output = uiOutput(svg = svg, out = out, request = request), catalog = catalog, shown = shown)
        }
    }

    /**
     * UI wireframes (ADR-0019 1d-3a): validation errors stop the render; one screen is shown and the notes say what
     * is not. The UML theme does not apply to wireframes. All text that reaches the client is sanitized.
     */
    private fun renderUi(
        extracted: ExtractedDiagram.Ui,
        request: RenderRequest,
    ): RenderOutput =
        mappingUiErrors {
            UiRendering.requireRenderable(model = extracted.model)
            val (svg, out) = UiRendering.singleSvg(model = extracted.model, selection = request.ui)
            uiOutput(svg = svg, out = out, request = request)
        }

    private inline fun <T> mappingUiErrors(block: () -> T): T =
        try {
            block()
        } catch (e: UiRenderException) {
            throw RenderUnsupportedException(
                code = RenderUnsupportedException.CODE_RENDER_FAILED,
                message = e.message ?: "UI rendering failed",
                validFormats = listOf(RenderFormat.SVG.wireName, RenderFormat.PNG.wireName),
            )
        }

    private fun uiOutput(
        svg: String,
        out: UiRenderOutput,
        request: RenderRequest,
    ): RenderOutput {
        val warnings = out.warnings.map { "[${it.code}] ${UiRendering.sanitize(text = it.message)}" }
        val notes = out.notes + warnings
        return if (request.format == RenderFormat.PNG) {
            RenderOutput.Png(
                bytes = KumlPngRenderer.toPng(svg = svg, options = PngRenderOptions(widthPx = request.widthPx)),
                notes = notes,
                warningNotes = warnings,
            )
        } else {
            RenderOutput.Svg(svg = svg, notes = notes, warningNotes = warnings)
        }
    }
}
