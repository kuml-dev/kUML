package dev.kuml.gradle.internal

import dev.kuml.bpmn.model.ChoreographyDiagram
import dev.kuml.bpmn.model.CollaborationDiagram
import dev.kuml.bpmn.model.ConversationDiagram
import dev.kuml.bpmn.model.ProcessDiagram
import dev.kuml.core.model.DiagramType
import dev.kuml.core.model.KumlDiagram
import dev.kuml.core.script.DiagramExtractor
import dev.kuml.core.script.ExtractedDiagram
import dev.kuml.core.script.KumlScript
import dev.kuml.core.script.ScriptEvaluationException
import dev.kuml.io.png.KumlPngRenderer
import dev.kuml.io.png.PngRenderOptions
import dev.kuml.io.svg.KumlSvgRenderer
import dev.kuml.io.svg.SvgRenderOptions
import dev.kuml.layout.LayoutEngineRegistry
import dev.kuml.layout.LayoutHints
import dev.kuml.layout.bridge.C4ContentSizeProvider
import dev.kuml.layout.bridge.C4LayoutBridge
import dev.kuml.layout.bridge.DiagramLayoutSetup
import dev.kuml.layout.bridge.Sysml2LayoutBridge
import dev.kuml.layout.bridge.bpmn.BpmnContentSizeProvider
import dev.kuml.layout.bridge.bpmn.BpmnLayoutBridge
import dev.kuml.layout.bridge.bpmn.ChoreographyGridLayout
import dev.kuml.layout.bridge.layoutHintsFor
import dev.kuml.layout.bridge.withNoteRooms
import dev.kuml.layout.elk.ElkLayoutEngine
import dev.kuml.layout.elk.ElkLayoutEngineProvider
import dev.kuml.layout.grid.GridLayoutEngineProvider
import dev.kuml.renderer.theme.core.KumlTheme
import dev.kuml.renderer.theme.core.PlainTheme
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
import kotlin.script.experimental.api.KotlinType
import kotlin.script.experimental.api.ResultWithDiagnostics
import kotlin.script.experimental.api.ScriptCompilationConfiguration
import kotlin.script.experimental.api.ScriptDiagnostic
import kotlin.script.experimental.host.ScriptingHostConfiguration
import kotlin.script.experimental.host.createCompilationConfigurationFromTemplate
import kotlin.script.experimental.host.toScriptSource
import kotlin.script.experimental.host.withDefaultsFrom
import kotlin.script.experimental.jvm.baseClassLoader
import kotlin.script.experimental.jvm.defaultJvmScriptingHostConfiguration
import kotlin.script.experimental.jvm.jvm
import kotlin.script.experimental.jvmhost.BasicJvmScriptingHost

/**
 * Geteilter Render-/Extraction-Glue zwischen den Gradle-Tasks.
 *
 * Spiegelt die `RenderPipeline` aus `kuml-cli` 1:1, ohne deren `internal`-Visibility
 * zu durchbrechen. Identisch zu `MarkdownRenderPipeline` / `AsciidocRenderPipeline`.
 */
internal object GradlePipeline {
    private val layoutEngine = ElkLayoutEngine()

    /** UML-0024: layout of a UML diagram, derived like `kuml render` does it. */
    private fun umlLayoutOf(diagram: dev.kuml.core.model.KumlDiagram): dev.kuml.layout.LayoutResult {
        if (LayoutEngineRegistry.ids().isEmpty()) {
            LayoutEngineRegistry.register(ElkLayoutEngineProvider())
            LayoutEngineRegistry.register(GridLayoutEngineProvider())
        }
        return DiagramLayoutSetup.derive(diagram = diagram).layout(diagram = diagram).result
    }

    /**
     * Plugin-eigener Scripting-Host für Gradle-Worker-Klassen­hierarchien.
     *
     * **Warum kein `KumlScriptHost`?**
     * `createJvmCompilationConfigurationFromTemplate<T>()` ruft intern
     * `createCompilationConfigurationFromTemplate(KotlinType(T::class), …,
     * contextClass = ScriptCompilationConfiguration::class)`. Der hardcodierte
     * `contextClass` bestimmt über `contextClass.java.classLoader`, welcher
     * Classloader die Template-Klasse `KumlScript` findet.
     *
     * In Gradle-Workern lädt der **Parent-Classloader** `kotlin-scripting-common`
     * (und damit auch `ScriptCompilationConfiguration`), während der
     * **Plugin-Child-Classloader** `kuml-core-script` (und damit `KumlScript`)
     * lädt. `JvmGetScriptingClass.invoke` läuft daher den Parent-Chain ab und
     * findet `KumlScript` nicht — `ClassNotFoundException: KumlScript`.
     *
     * Workaround: wir umgehen die `<reified T>`-Variante und rufen direkt
     * [createCompilationConfigurationFromTemplate] mit `contextClass = KumlScript::class`
     * auf. Damit ist der Plugin-Classloader der "Wurzel" des Lookups und alles
     * funktioniert auch in einem isolierten Gradle-Worker.
     */
    private val pluginClassLoader: ClassLoader = KumlScript::class.java.classLoader

    private val hostConfiguration =
        ScriptingHostConfiguration(defaultJvmScriptingHostConfiguration) {
            jvm {
                baseClassLoader(pluginClassLoader)
            }
        }

    private val scriptingHost = BasicJvmScriptingHost(baseHostConfiguration = hostConfiguration)

    private val compilationConfig: ScriptCompilationConfiguration by lazy {
        createCompilationConfigurationFromTemplate(
            baseClassType = KotlinType(KumlScript::class),
            baseHostConfiguration = hostConfiguration.withDefaultsFrom(defaultJvmScriptingHostConfiguration),
            contextClass = KumlScript::class,
        )
    }

    /** Evaluiere ein Script und liefere die ExtractedDiagram-Variante (UML | C4). */
    internal fun evaluate(file: File): ExtractedDiagram =
        withPluginClassLoader {
            val result =
                scriptingHost.eval(
                    script = file.toScriptSource(),
                    compilationConfiguration = compilationConfig,
                    evaluationConfiguration = null,
                )
            val errors = result.reports.filter { it.severity == ScriptDiagnostic.Severity.ERROR }
            if (errors.isNotEmpty() || result is ResultWithDiagnostics.Failure) {
                throw ScriptEvaluationException(
                    message =
                        "Script evaluation failed for '${file.path}':\n" +
                            errors.joinToString("\n") { it.message },
                )
            }
            val success =
                result as? ResultWithDiagnostics.Success
                    ?: throw ScriptEvaluationException(message = "Script '${file.name}' produced no result")
            DiagramExtractor.extractAny(returnValue = success.value.returnValue, input = file)
        }

    /**
     * Setzt zusätzlich noch den Thread-Context-Classloader, weil
     * `dependenciesFromCurrentContext(wholeClasspath = true)` in
     * `KumlScriptCompilationConfiguration` zur Laufzeit als Fallback ebenfalls
     * den Context-Classloader anzapft, wenn der host config das tut.
     */
    private inline fun <T> withPluginClassLoader(block: () -> T): T {
        val thread = Thread.currentThread()
        val previous = thread.contextClassLoader
        return try {
            thread.contextClassLoader = pluginClassLoader
            block()
        } finally {
            thread.contextClassLoader = previous
        }
    }

    /** Resolve a theme by name via the ServiceLoader-driven registry. */
    internal fun resolveTheme(name: String): KumlTheme {
        if (ThemeRegistry.names().isEmpty()) ThemeRegistry.loadFromClasspath()
        return ThemeRegistry.get(name)
            ?: error("Unknown theme '$name'. Registered themes: ${ThemeRegistry.names()}")
    }

    /**
     * Render an extracted diagram to SVG (string).
     *
     * @param watermark "Powered by kUML" opt-in visible watermark; default `false`.
     *   Blueprint diagrams are the one exception — see the KDoc on the
     *   CLI's `RenderPipeline.renderBlueprint` for why that renderer has no
     *   [SvgRenderOptions] plumbing at all.
     */
    internal fun renderSvg(
        extracted: ExtractedDiagram,
        theme: KumlTheme,
        watermark: Boolean = false,
    ): String {
        val svgOptions = SvgRenderOptions(watermark = watermark)
        return when (extracted) {
            is ExtractedDiagram.Uml -> {
                val layout =
                    umlLayoutOf(diagram = extracted.diagram)
                KumlSvgRenderer.toSvg(diagram = extracted.diagram, layoutResult = layout, theme = theme, options = svgOptions)
            }
            is ExtractedDiagram.C4 -> {
                val sizeProvider = C4ContentSizeProvider(model = extracted.model)
                val layout =
                    layoutEngine.layout(
                        graph =
                            C4LayoutBridge.toLayoutGraph(
                                diagram = extracted.diagram,
                                model = extracted.model,
                                sizeProvider = sizeProvider,
                            ),
                        hints = LayoutHints.DEFAULT,
                    )
                KumlSvgRenderer.toSvg(
                    diagram = extracted.diagram,
                    model = extracted.model,
                    layoutResult = layout,
                    theme = theme,
                    options = svgOptions,
                )
            }
            is ExtractedDiagram.Sysml2 ->
                when (val diagram = extracted.diagram) {
                    is BdDiagram -> {
                        val layout =
                            layoutEngine.layout(
                                graph = Sysml2LayoutBridge.toLayoutGraph(model = extracted.model, diagram = diagram),
                                hints = Sysml2LayoutBridge.layoutHintsFor(model = extracted.model, diagram = diagram),
                            )
                        KumlSvgRenderer.toSvg(
                            model = extracted.model,
                            diagram = diagram,
                            layoutResult = layout,
                            theme = theme,
                            options = svgOptions,
                        )
                    }
                    is IbdDiagram -> {
                        val graph = Sysml2LayoutBridge.toLayoutGraph(model = extracted.model, diagram = diagram)
                        val ibdHints = Sysml2LayoutBridge.layoutHintsFor(model = extracted.model, diagram = diagram)
                        val layout = layoutEngine.layout(graph = graph, hints = ibdHints)
                        KumlSvgRenderer.toSvg(
                            model = extracted.model,
                            diagram = diagram,
                            layoutResult = layout,
                            theme = theme,
                            options = svgOptions,
                            // PAL Welle Y4: second layout with note room, only when the renderer asks for it.
                            relayout = { rooms -> layoutEngine.layout(graph = graph.withNoteRooms(rooms), hints = ibdHints) },
                        )
                    }
                    is UcDiagram -> {
                        val layout =
                            layoutEngine.layout(
                                graph = Sysml2LayoutBridge.toLayoutGraph(model = extracted.model, diagram = diagram),
                                hints = Sysml2LayoutBridge.layoutHintsFor(model = extracted.model, diagram = diagram),
                            )
                        KumlSvgRenderer.toSvg(
                            model = extracted.model,
                            diagram = diagram,
                            layoutResult = layout,
                            theme = theme,
                            options = svgOptions,
                        )
                    }
                    is ReqDiagram -> {
                        val layout =
                            layoutEngine.layout(
                                graph = Sysml2LayoutBridge.toLayoutGraph(model = extracted.model, diagram = diagram),
                                hints = Sysml2LayoutBridge.layoutHintsFor(model = extracted.model, diagram = diagram),
                            )
                        KumlSvgRenderer.toSvg(
                            model = extracted.model,
                            diagram = diagram,
                            layoutResult = layout,
                            theme = theme,
                            options = svgOptions,
                        )
                    }
                    is StmDiagram -> {
                        val layout =
                            layoutEngine.layout(
                                graph = Sysml2LayoutBridge.toLayoutGraph(model = extracted.model, diagram = diagram),
                                hints = Sysml2LayoutBridge.layoutHintsFor(model = extracted.model, diagram = diagram),
                            )
                        KumlSvgRenderer.toSvg(
                            model = extracted.model,
                            diagram = diagram,
                            layoutResult = layout,
                            theme = theme,
                            options = svgOptions,
                        )
                    }
                    is ActDiagram -> {
                        val layout =
                            layoutEngine.layout(
                                graph = Sysml2LayoutBridge.toLayoutGraph(model = extracted.model, diagram = diagram),
                                hints = Sysml2LayoutBridge.layoutHintsFor(model = extracted.model, diagram = diagram),
                            )
                        KumlSvgRenderer.toSvg(
                            model = extracted.model,
                            diagram = diagram,
                            layoutResult = layout,
                            theme = theme,
                            options = svgOptions,
                        )
                    }
                    is SeqDiagram -> {
                        val layout =
                            layoutEngine.layout(
                                graph = Sysml2LayoutBridge.toLayoutGraph(model = extracted.model, diagram = diagram),
                                hints = Sysml2LayoutBridge.layoutHintsFor(model = extracted.model, diagram = diagram),
                            )
                        KumlSvgRenderer.toSvg(
                            model = extracted.model,
                            diagram = diagram,
                            layoutResult = layout,
                            theme = theme,
                            options = svgOptions,
                        )
                    }
                    is ParDiagram -> {
                        val layout =
                            layoutEngine.layout(
                                graph = Sysml2LayoutBridge.toLayoutGraph(model = extracted.model, diagram = diagram),
                                hints = Sysml2LayoutBridge.layoutHintsFor(model = extracted.model, diagram = diagram),
                            )
                        KumlSvgRenderer.toSvg(
                            model = extracted.model,
                            diagram = diagram,
                            layoutResult = layout,
                            theme = theme,
                            options = svgOptions,
                        )
                    }
                    is dev.kuml.sysml2.Sysml2PackageDiagram -> {
                        val layout =
                            layoutEngine.layout(
                                graph = Sysml2LayoutBridge.toLayoutGraph(model = extracted.model, diagram = diagram),
                                hints = Sysml2LayoutBridge.layoutHintsFor(model = extracted.model, diagram = diagram),
                            )
                        KumlSvgRenderer.toSvg(
                            model = extracted.model,
                            diagram = diagram,
                            layoutResult = layout,
                            theme = theme,
                            options = svgOptions,
                        )
                    }
                }
            is ExtractedDiagram.Bpmn -> {
                when (val diagram = extracted.diagram) {
                    is ProcessDiagram -> {
                        val process = extracted.model.processes.firstOrNull { it.id == diagram.processId }
                        val elements: List<dev.kuml.core.model.KumlElement> =
                            if (process != null) process.flowNodes + process.sequenceFlows + process.dataObjects else emptyList()
                        val kumlDiagram = KumlDiagram(name = diagram.name, type = DiagramType.BPMN_PROCESS, elements = elements)
                        val layout =
                            layoutEngine.layout(
                                graph =
                                    BpmnLayoutBridge.toLayoutGraph(
                                        model = extracted.model,
                                        diagram = diagram,
                                        sizeProvider = BpmnContentSizeProvider(extracted.model),
                                    ),
                                hints = LayoutHints.DEFAULT,
                            )
                        KumlSvgRenderer.toSvg(diagram = kumlDiagram, layoutResult = layout, theme = theme, options = svgOptions)
                    }
                    is CollaborationDiagram -> {
                        val layout =
                            layoutEngine.layout(
                                graph =
                                    BpmnLayoutBridge.toLayoutGraph(
                                        model = extracted.model,
                                        diagram = diagram,
                                        sizeProvider = BpmnContentSizeProvider(extracted.model),
                                    ),
                                hints = LayoutHints.DEFAULT,
                            )
                        KumlSvgRenderer.toSvg(
                            model = extracted.model,
                            diagram = diagram,
                            layoutResult = layout,
                            theme = theme,
                            options = svgOptions,
                        )
                    }
                    is ChoreographyDiagram -> {
                        // V3.2.2 — Choreography bypasses ELK entirely: deterministic custom grid layout.
                        val layout = ChoreographyGridLayout.layout(model = extracted.model, diagram = diagram)
                        KumlSvgRenderer.toSvg(
                            model = extracted.model,
                            diagram = diagram,
                            layoutResult = layout,
                            theme = theme,
                            options = svgOptions,
                        )
                    }
                    is ConversationDiagram -> {
                        val layout =
                            layoutEngine.layout(
                                graph =
                                    BpmnLayoutBridge.toLayoutGraph(
                                        model = extracted.model,
                                        diagram = diagram,
                                        sizeProvider = BpmnContentSizeProvider(extracted.model),
                                    ),
                                hints = LayoutHints.DEFAULT,
                            )
                        KumlSvgRenderer.toSvg(
                            model = extracted.model,
                            diagram = diagram,
                            layoutResult = layout,
                            theme = theme,
                            options = svgOptions,
                        )
                    }
                }
            }
            // V3.1.24: Blueprint / Journey-Map — no ELK, deterministic grid. No
            // SvgRenderOptions plumbing exists for this renderer (see KDoc above),
            // so `watermark` has no effect here; the always-on attribution comment
            // is still emitted (BlueprintGridSvg calls SvgDocument.attributionComment()).
            is ExtractedDiagram.Blueprint -> KumlSvgRenderer.toSvg(model = extracted.model, diagram = extracted.diagram)
            // V3.4.1: ERM rendering is out of scope — planned for V3.4.2.
            is ExtractedDiagram.Erm ->
                throw ScriptEvaluationException(
                    message =
                        "ERM-Rendering wird noch nicht unterstützt — geplant für kUML V3.4.2. " +
                            "V3.4.1 unterstützt für ERM-Skripte nur `kuml validate`.",
                )
            // ADR-0019 1d-3a: a UI model yields several images (screens, variants, dialogs); see [renderUi].
            is ExtractedDiagram.Ui ->
                throw ScriptEvaluationException(message = "UI diagrams yield several images; the render task uses GradlePipeline.renderUi")
        }
    }

    /**
     * Render an extracted diagram to PNG bytes.
     *
     * @param watermark "Powered by kUML" opt-in visible watermark; default `false`.
     *   See [renderSvg]'s KDoc for the Blueprint exception.
     */
    internal fun renderPng(
        extracted: ExtractedDiagram,
        theme: KumlTheme,
        widthPx: Int,
        watermark: Boolean = false,
    ): ByteArray {
        val options = PngRenderOptions(widthPx = widthPx)
        val svgOptions = SvgRenderOptions(watermark = watermark)
        return when (extracted) {
            is ExtractedDiagram.Uml -> {
                val layout =
                    umlLayoutOf(diagram = extracted.diagram)
                KumlPngRenderer.toPng(
                    diagram = extracted.diagram,
                    layoutResult = layout,
                    theme = theme,
                    options = options,
                    svgOptions = svgOptions,
                )
            }
            is ExtractedDiagram.C4 -> {
                val sizeProvider = C4ContentSizeProvider(model = extracted.model)
                val layout =
                    layoutEngine.layout(
                        graph =
                            C4LayoutBridge.toLayoutGraph(
                                diagram = extracted.diagram,
                                model = extracted.model,
                                sizeProvider = sizeProvider,
                            ),
                        hints = LayoutHints.DEFAULT,
                    )
                KumlPngRenderer.toPng(
                    diagram = extracted.diagram,
                    model = extracted.model,
                    layoutResult = layout,
                    theme = theme,
                    options = options,
                    svgOptions = svgOptions,
                )
            }
            // V2.0.4 (BDD) / V2.0.6 (IBD): PNG-Export für SysML 2 ist V2.x.
            // Spiegelt das CLI-Verhalten in `RenderPipeline.renderSysml2`.
            is ExtractedDiagram.Sysml2 -> throw ScriptEvaluationException(
                message =
                    "PNG-Export für SysML 2 (${extracted.diagram::class.simpleName}) ist V2.x — " +
                        "bis dahin bitte SVG oder LaTeX nutzen.",
            )
            is ExtractedDiagram.Bpmn -> {
                when (val diagram = extracted.diagram) {
                    is ProcessDiagram -> {
                        val process = extracted.model.processes.firstOrNull { it.id == diagram.processId }
                        val elements: List<dev.kuml.core.model.KumlElement> =
                            if (process != null) process.flowNodes + process.sequenceFlows + process.dataObjects else emptyList()
                        val kumlDiagram = KumlDiagram(name = diagram.name, type = DiagramType.BPMN_PROCESS, elements = elements)
                        val layout =
                            layoutEngine.layout(
                                graph =
                                    BpmnLayoutBridge.toLayoutGraph(
                                        model = extracted.model,
                                        diagram = diagram,
                                        sizeProvider = BpmnContentSizeProvider(extracted.model),
                                    ),
                                hints = LayoutHints.DEFAULT,
                            )
                        KumlPngRenderer.toPng(
                            diagram = kumlDiagram,
                            layoutResult = layout,
                            theme = theme,
                            options = options,
                            svgOptions = svgOptions,
                        )
                    }
                    is CollaborationDiagram -> {
                        val layout =
                            layoutEngine.layout(
                                graph =
                                    BpmnLayoutBridge.toLayoutGraph(
                                        model = extracted.model,
                                        diagram = diagram,
                                        sizeProvider = BpmnContentSizeProvider(extracted.model),
                                    ),
                                hints = LayoutHints.DEFAULT,
                            )
                        val svg =
                            KumlSvgRenderer.toSvg(
                                model = extracted.model,
                                diagram = diagram,
                                layoutResult = layout,
                                theme = theme,
                                options = svgOptions,
                            )
                        KumlPngRenderer.toPng(svg = svg, options = options)
                    }
                    is ChoreographyDiagram -> {
                        // V3.2.2 — Choreography bypasses ELK entirely: deterministic custom grid layout.
                        val layout = ChoreographyGridLayout.layout(model = extracted.model, diagram = diagram)
                        val svg =
                            KumlSvgRenderer.toSvg(
                                model = extracted.model,
                                diagram = diagram,
                                layoutResult = layout,
                                theme = theme,
                                options = svgOptions,
                            )
                        KumlPngRenderer.toPng(svg = svg, options = options)
                    }
                    is ConversationDiagram -> {
                        val layout =
                            layoutEngine.layout(
                                graph =
                                    BpmnLayoutBridge.toLayoutGraph(
                                        model = extracted.model,
                                        diagram = diagram,
                                        sizeProvider = BpmnContentSizeProvider(extracted.model),
                                    ),
                                hints = LayoutHints.DEFAULT,
                            )
                        val svg =
                            KumlSvgRenderer.toSvg(
                                model = extracted.model,
                                diagram = diagram,
                                layoutResult = layout,
                                theme = theme,
                                options = svgOptions,
                            )
                        KumlPngRenderer.toPng(svg = svg, options = options)
                    }
                }
            }
            // V3.1.24: Blueprint / Journey-Map — no ELK, deterministic grid. No
            // SvgRenderOptions plumbing exists for this renderer, so `watermark`
            // has no effect here (same exception documented on [renderSvg]).
            is ExtractedDiagram.Blueprint -> {
                val svg = KumlSvgRenderer.toSvg(model = extracted.model, diagram = extracted.diagram)
                KumlPngRenderer.toPng(svg = svg, options = options)
            }
            // V3.4.1: ERM rendering is out of scope — planned for V3.4.2.
            is ExtractedDiagram.Erm ->
                throw ScriptEvaluationException(
                    message =
                        "ERM-Rendering wird noch nicht unterstützt — geplant für kUML V3.4.2. " +
                            "V3.4.1 unterstützt für ERM-Skripte nur `kuml validate`.",
                )
            // ADR-0019 1d-3a: a UI model yields several images (screens, variants, dialogs); see [renderUi].
            is ExtractedDiagram.Ui ->
                throw ScriptEvaluationException(message = "UI diagrams yield several images; the render task uses GradlePipeline.renderUi")
        }
    }

    /** One image of a UI model: [suffix] is `null` for a single image, see [dev.kuml.io.svg.ui.UiRendering]. */
    internal class UiFile(
        val suffix: String?,
        val bytes: ByteArray,
    )

    /**
     * Renders a UI wireframe model (ADR-0019 wave 1d-3a) to [format] (`svg` or `png`): one file per screen, variant and
     * dialog. Errors of the validator stop the render before anything is produced; warnings are handed to [warn].
     */
    internal fun renderUi(
        model: dev.kuml.ui.UiModel,
        format: String,
        widthPx: Int,
        warn: (String) -> Unit,
    ): List<UiFile> {
        if (format != "svg" && format != "png") {
            throw ScriptEvaluationException(message = "UI diagrams support svg and png, not $format")
        }
        val out =
            try {
                dev.kuml.io.svg.ui.UiRendering
                    .requireRenderable(model = model)
                dev.kuml.io.svg.ui.UiRendering
                    .render(model = model)
            } catch (e: dev.kuml.io.svg.ui.UiRenderException) {
                throw ScriptEvaluationException(message = e.message ?: "UI rendering failed")
            }
        out.notes.forEach { warn(it) }
        out.warnings.forEach { warn("[${it.code}] ${dev.kuml.io.svg.ui.UiRendering.sanitize(text = it.message)}") }
        return out.artefacts.map { a ->
            UiFile(
                suffix = a.suffix,
                bytes =
                    if (format == "png") {
                        KumlPngRenderer.toPng(svg = a.svg, options = PngRenderOptions(widthPx = widthPx))
                    } else {
                        a.svg.toByteArray(Charsets.UTF_8)
                    },
            )
        }
    }

    /** Get the diagram name from an extracted variant. */
    internal fun diagramName(extracted: ExtractedDiagram): String =
        when (extracted) {
            is ExtractedDiagram.Uml -> extracted.diagram.name
            is ExtractedDiagram.C4 -> extracted.diagram.name
            is ExtractedDiagram.Sysml2 -> extracted.diagram.name
            is ExtractedDiagram.Bpmn -> extracted.diagram.name
            is ExtractedDiagram.Blueprint -> extracted.diagram.name
            is ExtractedDiagram.Erm -> extracted.diagram.name
            is ExtractedDiagram.Ui -> extracted.model.name
        }

    /** Default (fallback) theme — used when the user's pick fails to resolve. */
    internal fun defaultTheme(): KumlTheme = PlainTheme()
}
