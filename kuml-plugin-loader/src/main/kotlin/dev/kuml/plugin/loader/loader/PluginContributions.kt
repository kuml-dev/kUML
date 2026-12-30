package dev.kuml.plugin.loader.loader

import dev.kuml.codegen.api.CodeGenRegistry
import dev.kuml.layout.LayoutEngineRegistry
import dev.kuml.plugin.api.core.PluginVersion
import dev.kuml.plugin.loader.scan.PluginInventory
import dev.kuml.plugin.loader.scan.PluginScanPath
import dev.kuml.plugin.loader.text.PluginDisplayText
import dev.kuml.renderer.theme.core.ThemeRegistry
import java.nio.file.Path

/** What a plugin can contribute by name; [category] is the value in the manifest. */
public enum class PluginContributionKind(
    internal val category: String,
) {
    THEME("theme"),
    LAYOUT("layout"),
    CODEGEN("codegen"),
}

/** Result of [PluginContributions.use]. All names and ids are sanitised. */
public sealed interface PluginUseResult {
    /** The name was already registered, no plugin was looked at. */
    public object BuiltIn : PluginUseResult

    /** The one contribution of this name was registered. */
    public class Registered internal constructor(
        public val pluginId: String,
    ) : PluginUseResult

    /** Several plugins provide the name; nothing was registered. */
    public class Ambiguous internal constructor(
        public val pluginIds: List<String>,
    ) : PluginUseResult

    /**
     * @param available Names of this kind that loadable plugins provide
     * @param failures  JARs of this kind, or without a readable manifest, that could not be used
     */
    public class NotFound internal constructor(
        public val available: List<String>,
        public val failures: List<PluginLoadFailure>,
    ) : PluginUseResult
}

/**
 * Loads installed plugins on demand: only for a name that is not registered, only the plugins whose manifest has the
 * matching category, and only the requested contribution is registered. Built-ins therefore always win.
 *
 * Loading a plugin runs its code, also if it turns out not to provide the name. An instance loads each plugin at most
 * once. Not thread safe.
 */
public class PluginContributions(
    private val runtimeVersion: PluginVersion,
    private val dirs: List<Path> = PluginScanPath.defaults(),
) {
    private val inventory by lazy { PluginInventory.readCandidates(dirs) }
    private val records = RecordCache()
    private val groups = mutableMapOf<String, GroupResult>()

    /**
     * Makes [name] usable, if it is not already. The built-ins of [kind] must be registered first. For
     * [PluginContributionKind.LAYOUT] the name is the full engine id, not a short form.
     *
     * @throws IllegalStateException if nothing of this kind is registered
     */
    public fun use(
        kind: PluginContributionKind,
        name: String,
    ): PluginUseResult {
        val registered = registeredNames(kind)
        // Otherwise a later "is the registry empty" check would skip the built-ins.
        check(registered.isNotEmpty()) { "register the built-ins before loading plugins" }
        if (name in registered) return PluginUseResult.BuiltIn

        val relevant =
            inventory.groups.filter { group -> group.any { c -> c.manifest.extensions.any { it.category == kind.category } } }
        val results =
            relevant.map { group ->
                groups.getOrPut(group.first().manifest.id) {
                    PluginLoader.loadGroup(group = group, records = records, runtimeVersion = runtimeVersion)
                }
            }
        val offered =
            results.flatMap { result ->
                result.loaded
                    ?.contributions
                    .orEmpty()
                    .filter { it.kind == kind }
            }
        // The first of one plugin counts.
        val matches = offered.filter { it.name == name }.distinctBy { it.pluginId }
        return when {
            matches.size > 1 ->
                PluginUseResult.Ambiguous(pluginIds = matches.map { PluginDisplayText.sanitize(raw = it.pluginId) }.sorted())
            matches.size == 1 -> {
                val match = matches.single()
                match.register()
                PluginUseResult.Registered(pluginId = PluginDisplayText.sanitize(raw = match.pluginId))
            }
            else ->
                PluginUseResult.NotFound(
                    available =
                        offered
                            .map { it.name }
                            .filterNot { it in registered }
                            .map { PluginDisplayText.sanitize(raw = it) }
                            .distinct()
                            .sorted(),
                    failures =
                        PluginInventory.sortByScanOrder(
                            inventory.failures +
                                results
                                    .flatMap { it.failures }
                                    .filterNot { it.failure.reason == PluginLoadFailureReason.DUPLICATE_ID },
                        ),
                )
        }
    }

    private fun registeredNames(kind: PluginContributionKind): List<String> =
        when (kind) {
            PluginContributionKind.THEME -> ThemeRegistry.names()
            PluginContributionKind.LAYOUT -> LayoutEngineRegistry.ids().map { it.value }
            PluginContributionKind.CODEGEN -> CodeGenRegistry.names()
        }
}
