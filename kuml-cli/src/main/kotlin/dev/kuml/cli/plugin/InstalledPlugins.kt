package dev.kuml.cli.plugin

import dev.kuml.cli.ScriptEvaluationException
import dev.kuml.codegen.api.CodeGenRegistry
import dev.kuml.layout.LayoutEngineRegistry
import dev.kuml.layout.bridge.DiagramLayoutSetup
import dev.kuml.plugin.loader.loader.PluginContributionKind
import dev.kuml.plugin.loader.loader.PluginContributions
import dev.kuml.plugin.loader.loader.PluginUseResult
import dev.kuml.plugin.loader.text.PluginDisplayText
import dev.kuml.renderer.theme.core.ThemeRegistry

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
            is PluginUseResult.Ambiguous ->
                throw ScriptEvaluationException(
                    message =
                        "$subject '$shown' is provided by several plugins: ${result.pluginIds.joinToString(", ")}. " +
                            "Remove one of them.",
                )
            is PluginUseResult.NotFound -> {
                val failures =
                    result.failures
                        .take(MAX_LISTED_FAILURES)
                        .joinToString("; ") { "${PluginDisplayText.sanitize(raw = it.jar.name)}: ${it.message}" }
                val more = (result.failures.size - MAX_LISTED_FAILURES).takeIf { it > 0 }?.let { "; and $it more" }.orEmpty()
                val problems = if (failures.isEmpty()) "" else "\nPlugins that could not be used: $failures$more"
                throw ScriptEvaluationException(
                    message = "Unknown $unknown: '$shown'. ${registered()}. From plugins: ${result.available}.$problems",
                )
            }
        }
    }
}
