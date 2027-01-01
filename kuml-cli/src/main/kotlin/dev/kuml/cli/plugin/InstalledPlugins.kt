package dev.kuml.cli.plugin

import dev.kuml.cli.ScriptEvaluationException
import dev.kuml.codegen.api.CodeGenRegistry
import dev.kuml.codegen.reverse.KumlReverseEngine
import dev.kuml.codegen.reverse.registry.ReverseEngineRegistry
import dev.kuml.layout.LayoutEngineRegistry
import dev.kuml.layout.bridge.DiagramLayoutSetup
import dev.kuml.plugin.loader.loader.PluginContributionKind
import dev.kuml.plugin.loader.loader.PluginContributions
import dev.kuml.plugin.loader.loader.PluginUseResult
import dev.kuml.plugin.loader.renderer.PluginRenderer
import dev.kuml.plugin.loader.text.PluginDisplayText
import dev.kuml.renderer.theme.core.ThemeRegistry
import java.time.Duration

private const val MAX_LISTED_FAILURES = 10

/**
 * Where a command gets themes, layout engines and generators beyond the built-ins. The built-ins have to be
 * registered before any of these calls.
 */
internal interface PluginSource {
    fun ensureTheme(name: String)

    fun ensureLayoutEngine(rawId: String)

    fun ensureGenerator(id: String)

    /** No plugins: unknown names are reported by the caller as before. */
    object None : PluginSource {
        override fun ensureTheme(name: String) = Unit

        override fun ensureLayoutEngine(rawId: String) = Unit

        override fun ensureGenerator(id: String) = Unit
    }
}

/**
 * The installed plugins, loaded only for a name that is not registered.
 *
 * @throws ScriptEvaluationException from every function, if the name is unknown or provided by several plugins
 */
internal class InstalledPlugins(
    contributions: () -> PluginContributions = { PluginContributions(runtimeVersion = parseRuntimeVersion()) },
) : PluginSource {
    private val contributions by lazy(contributions)

    override fun ensureTheme(name: String) {
        ensure(kind = PluginContributionKind.THEME, name = name, shownName = name, subject = "Theme", unknown = "theme") {
            "Registered themes: ${ThemeRegistry.names()}"
        }
    }

    override fun ensureLayoutEngine(rawId: String) {
        ensure(
            kind = PluginContributionKind.LAYOUT,
            name = DiagramLayoutSetup.normaliseEngineId(rawId).value,
            shownName = rawId,
            subject = "Layout engine",
            unknown = "layout engine",
        ) { "Registered layout engines: ${LayoutEngineRegistry.ids().map { it.value }}" }
    }

    override fun ensureGenerator(id: String) {
        ensure(
            kind = PluginContributionKind.CODEGEN,
            name = id,
            shownName = id,
            subject = "Codegen plugin",
            unknown = "codegen plugin",
        ) { "Registered plugins: ${CodeGenRegistry.names()}" }
    }

    /**
     * The reverse engine [id] of an installed plugin. Not part of [PluginSource]: only `kuml reverse` needs it.
     *
     * @param builtInIds ids for which no plugin is looked at
     */
    fun reverseEngine(
        id: String,
        builtInIds: Set<String>,
        timeout: Duration,
    ): KumlReverseEngine {
        val shown = PluginDisplayText.sanitize(raw = id)
        return when (val result = contributions.reverseEngine(id = id, builtInIds = builtInIds, timeout = timeout)) {
            is PluginUseResult.ReverseEngine -> result.engine
            PluginUseResult.BuiltIn, is PluginUseResult.Registered -> error("'$shown' is a built-in engine")
            is PluginUseResult.Renderer -> error("reverseEngine() returns no renderer")
            is PluginUseResult.Ambiguous ->
                throw ambiguous(subject = "Reverse engine", shown = shown, pluginIds = result.pluginIds)
            is PluginUseResult.NotFound -> {
                val engines = ReverseEngineRegistry.all().joinToString(", ") { it.id }
                throw notFound(
                    start = "Unknown reverse engine '$shown'",
                    registered = "Available engines: $engines",
                    result = result,
                )
            }
        }
    }

    /**
     * The renderer of an installed plugin for [format]. Not part of [PluginSource]: only `kuml render` needs it.
     *
     * @param builtInFormats formats for which no plugin is looked at
     */
    fun renderer(
        format: String,
        builtInFormats: Set<String>,
    ): PluginRenderer {
        val shown = PluginDisplayText.sanitize(raw = format)
        return when (val result = contributions.renderer(format = format, builtInFormats = builtInFormats)) {
            is PluginUseResult.Renderer -> result.renderer
            PluginUseResult.BuiltIn, is PluginUseResult.Registered, is PluginUseResult.ReverseEngine ->
                error("'$shown' is not a plugin format")
            is PluginUseResult.Ambiguous ->
                throw ambiguous(subject = "Output format", shown = shown, pluginIds = result.pluginIds)
            is PluginUseResult.NotFound ->
                throw notFound(
                    start = "Unknown output format: '$shown'",
                    registered = "Built-in formats: ${builtInFormats.joinToString(", ")}",
                    result = result,
                )
        }
    }

    private fun ensure(
        kind: PluginContributionKind,
        name: String,
        shownName: String,
        subject: String,
        unknown: String,
        registered: () -> String,
    ) {
        val shown = PluginDisplayText.sanitize(raw = shownName)
        when (val result = contributions.use(kind = kind, name = name)) {
            PluginUseResult.BuiltIn, is PluginUseResult.Registered -> Unit
            is PluginUseResult.ReverseEngine -> error("use() returns no reverse engine")
            is PluginUseResult.Renderer -> error("use() returns no renderer")
            is PluginUseResult.Ambiguous -> throw ambiguous(subject = subject, shown = shown, pluginIds = result.pluginIds)
            is PluginUseResult.NotFound ->
                throw notFound(start = "Unknown $unknown: '$shown'", registered = registered(), result = result)
        }
    }

    private fun ambiguous(
        subject: String,
        shown: String,
        pluginIds: List<String>,
    ) = ScriptEvaluationException(
        message = "$subject '$shown' is provided by several plugins: ${pluginIds.joinToString(", ")}. Remove one of them.",
    )

    private fun notFound(
        start: String,
        registered: String,
        result: PluginUseResult.NotFound,
    ): ScriptEvaluationException {
        val failures =
            result.failures
                .take(MAX_LISTED_FAILURES)
                .joinToString("; ") { "${PluginDisplayText.sanitize(raw = it.jar.name)}: ${it.message}" }
        val more = (result.failures.size - MAX_LISTED_FAILURES).takeIf { it > 0 }?.let { "; and $it more" }.orEmpty()
        val problems = if (failures.isEmpty()) "" else "\nPlugins that could not be used: $failures$more"
        return ScriptEvaluationException(message = "$start. $registered. From plugins: ${result.available}.$problems")
    }
}
