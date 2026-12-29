package dev.kuml.gradle.internal

import dev.kuml.c4.dsl.C4Ids
import dev.kuml.core.script.DiagramExtractor
import dev.kuml.core.script.ExtractedDiagram
import dev.kuml.core.script.KumlScript
import dev.kuml.core.script.ScriptEvaluationException
import dev.kuml.erm.constraint.ErmConstraintChecker
import dev.kuml.erm.constraint.ViolationSeverity
import dev.kuml.io.png.KumlPngRenderer
import dev.kuml.io.png.PngRenderOptions
import dev.kuml.profile.ProfileRegistry
import dev.kuml.render.ExtractedDiagramRenderer
import dev.kuml.render.RenderFormat
import dev.kuml.render.RenderOutput
import dev.kuml.render.RenderRequest
import dev.kuml.render.RenderUnsupportedException
import dev.kuml.render.diagnosticLines
import dev.kuml.render.displayName
import dev.kuml.renderer.theme.core.KumlTheme
import dev.kuml.renderer.theme.core.PlainTheme
import dev.kuml.renderer.theme.core.ThemeRegistry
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
 * Layout und Zeichnen jeder Diagrammfamilie übernimmt [ExtractedDiagramRenderer] (wie bei Markdown, AsciiDoc,
 * Web und MCP), damit das Ergebnis dem von `kuml render` entspricht (inklusive `layout { }`). Nur UI-Wireframes
 * laufen über [renderUi], weil sie mehrere Dateien liefern.
 */
internal object GradlePipeline {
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

    /**
     * Evaluiere ein Script und liefere die ExtractedDiagram-Variante (UML | C4).
     *
     * The C4 id counter and the script profiles are reset per script (as `KumlScriptHost` does), otherwise the daemon's history leaks into ids
     * and, in dense diagrams, into edge label positions. The counter is global, hence `@Synchronized`: a parallel
     * task must not reset it in the middle of another script.
     */
    @Synchronized
    internal fun evaluate(file: File): ExtractedDiagram =
        withPluginClassLoader {
            C4Ids.resetForScript()
            ProfileRegistry.resetForScript(loadInstalled = true)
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
        ExtractedDiagramRenderer.ensureRegistries()
        return ThemeRegistry.get(name)
            ?: error("Unknown theme '$name'. Registered themes: ${ThemeRegistry.names()}")
    }

    /** Only used for SVG, which has no pixel width. */
    private const val DEFAULT_WIDTH_PX = 1024

    /**
     * Render an extracted diagram to SVG (string).
     *
     * @param watermark "Powered by kUML" opt-in visible watermark; default `false`. Blueprint/Journey diagrams are
     *   drawn from a fixed grid without render options and without the theme (like `kuml render`), so it has no effect there.
     * @param warn receives ERM constraint violations and `layout { }` findings.
     */
    internal fun renderSvg(
        extracted: ExtractedDiagram,
        theme: KumlTheme,
        watermark: Boolean = false,
        warn: (String) -> Unit = {},
    ): String {
        val request = RenderRequest(theme = theme, format = RenderFormat.SVG, widthPx = DEFAULT_WIDTH_PX, watermark = watermark)
        return (render(extracted = extracted, request = request, warn = warn) as RenderOutput.Svg).svg
    }

    /**
     * Render an extracted diagram to PNG bytes. Parameters as in [renderSvg].
     */
    internal fun renderPng(
        extracted: ExtractedDiagram,
        theme: KumlTheme,
        widthPx: Int,
        watermark: Boolean = false,
        warn: (String) -> Unit = {},
    ): ByteArray {
        val request = RenderRequest(theme = theme, format = RenderFormat.PNG, widthPx = widthPx, watermark = watermark)
        return (render(extracted = extracted, request = request, warn = warn) as RenderOutput.Png).bytes
    }

    /**
     * ERM constraint violations never block the render (like `kuml render`); they and the `layout { }` findings go to
     * [warn]. Anything that cannot be rendered raises a [ScriptEvaluationException].
     */
    private fun render(
        extracted: ExtractedDiagram,
        request: RenderRequest,
        warn: (String) -> Unit,
    ): RenderOutput {
        // ADR-0019 1d-3a: a UI model yields several images (screens, variants, dialogs); the shared renderer would
        // silently draw only the first screen, see [renderUi].
        if (extracted is ExtractedDiagram.Ui) {
            throw ScriptEvaluationException(message = "UI diagrams yield several images; the render task uses GradlePipeline.renderUi")
        }
        if (extracted is ExtractedDiagram.Erm) reportErmViolations(extracted = extracted, warn = warn)
        val output =
            try {
                ExtractedDiagramRenderer.render(
                    extracted = extracted,
                    request = request.copy(blockOnErmErrors = false, themeBlueprint = false),
                )
            } catch (e: RenderUnsupportedException) {
                throw ScriptEvaluationException(message = e.message ?: "Rendering failed", cause = e)
            } catch (e: IllegalArgumentException) {
                if (extracted !is ExtractedDiagram.Erm) throw e
                throw ScriptEvaluationException(message = e.message ?: "ERM rendering failed", cause = e)
            }
        output.diagnosticLines().forEach(warn)
        return output
    }

    private fun reportErmViolations(
        extracted: ExtractedDiagram.Erm,
        warn: (String) -> Unit,
    ) {
        ErmConstraintChecker().check(extracted.model).forEach { violation ->
            val prefix = if (violation.severity == ViolationSeverity.ERROR) "ERM ERROR" else "ERM WARNING"
            warn("[$prefix] ${violation.elementId ?: "model"}: ${violation.message}")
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
    internal fun diagramName(extracted: ExtractedDiagram): String = extracted.displayName

    /** Default (fallback) theme — used when the user's pick fails to resolve. */
    internal fun defaultTheme(): KumlTheme = PlainTheme()
}
