package dev.kuml.plugin.loader.loader

import dev.kuml.codegen.api.CodeGenRegistry
import dev.kuml.codegen.reverse.KumlReverseEngine
import dev.kuml.layout.LayoutEngineRegistry
import dev.kuml.plugin.api.core.PluginVersion
import dev.kuml.plugin.loader.renderer.PluginRenderer
import dev.kuml.plugin.loader.renderer.isValidFormatName
import dev.kuml.plugin.loader.scan.PluginInventory
import dev.kuml.plugin.loader.scan.PluginScanPath
import dev.kuml.plugin.loader.text.PluginDisplayText
import dev.kuml.renderer.theme.core.ThemeRegistry
import java.nio.file.Path
import java.time.Duration

/** What a plugin can contribute by name; [category] is the value in the manifest. */
public enum class PluginContributionKind(
    internal val category: String,
) {
    THEME("theme"),
    LAYOUT("layout"),
    CODEGEN("codegen"),
    REVERSE("reverse"),
    RENDERER("renderer"),
}

/**
 * Result of [PluginContributions.use], [PluginContributions.reverseEngine] and [PluginContributions.renderer].
 * All names and ids are sanitised.
 */
public sealed interface PluginUseResult {
    /** The name was already registered, no plugin was looked at. */
    public object BuiltIn : PluginUseResult

    /** The one contribution of this name was registered. */
    public class Registered internal constructor(
        public val pluginId: String,
    ) : PluginUseResult

    /** The one reverse engine of this id; it is registered nowhere. */
    public class ReverseEngine internal constructor(
        public val engine: KumlReverseEngine,
        public val pluginId: String,
    ) : PluginUseResult

    /** The one renderer of this output format; it is registered nowhere. */
    public class Renderer internal constructor(
        public val renderer: PluginRenderer,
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
     * [PluginContributionKind.LAYOUT] the name is the full engine id, not a short form. Reverse engines and
     * renderers are not registered anywhere, see [reverseEngine] and [renderer].
     *
     * @throws IllegalArgumentException for [PluginContributionKind.REVERSE] and [PluginContributionKind.RENDERER]
     * @throws IllegalStateException if nothing of this kind is registered
     */
    public fun use(
        kind: PluginContributionKind,
        name: String,
    ): PluginUseResult {
        require(kind != PluginContributionKind.REVERSE) { "reverse engines are not registered, use reverseEngine()" }
        require(kind != PluginContributionKind.RENDERER) { "renderers are not registered, use renderer()" }
        val registered = registeredNames(kind)
        // Otherwise a later "is the registry empty" check would skip the built-ins.
        check(registered.isNotEmpty()) { "register the built-ins before loading plugins" }
        if (name in registered) return PluginUseResult.BuiltIn
        return lookUp(kind = kind, name = name, taken = registered) { match ->
            match.register()
            PluginUseResult.Registered(pluginId = PluginDisplayText.sanitize(raw = match.pluginId))
        }
    }

    /**
     * Finds the engine [id] of an installed plugin; it is registered nowhere. No plugin is looked at for one of the
     * [builtInIds]. Its `analyze` waits at most [timeout] for the plugin, see the diagnostic `REV-PLUG-011`.
     *
     * @return [PluginUseResult.BuiltIn], [PluginUseResult.ReverseEngine], [PluginUseResult.Ambiguous] or
     *   [PluginUseResult.NotFound]
     * @throws IllegalArgumentException if [timeout] is not positive
     */
    public fun reverseEngine(
        id: String,
        builtInIds: Set<String>,
        timeout: Duration,
    ): PluginUseResult {
        require(!timeout.isZero && !timeout.isNegative) { "timeout must be positive" }
        if (id in builtInIds) return PluginUseResult.BuiltIn
        return lookUp(kind = PluginContributionKind.REVERSE, name = id, taken = builtInIds) { match ->
            PluginUseResult.ReverseEngine(
                engine = checkNotNull(match.reverseEngine).limitedTo(timeout),
                pluginId = PluginDisplayText.sanitize(raw = match.pluginId),
            )
        }
    }

    /**
     * Finds the renderer plugin for [format]; it is registered nowhere. No plugin is looked at for one of the
     * [builtInFormats], nor for a string that cannot be a format name.
     *
     * @return [PluginUseResult.BuiltIn], [PluginUseResult.Renderer], [PluginUseResult.Ambiguous] or
     *   [PluginUseResult.NotFound]
     */
    public fun renderer(
        format: String,
        builtInFormats: Set<String>,
    ): PluginUseResult {
        if (format in builtInFormats) return PluginUseResult.BuiltIn
        if (!isValidFormatName(format)) return PluginUseResult.NotFound(available = emptyList(), failures = emptyList())
        return lookUp(kind = PluginContributionKind.RENDERER, name = format, taken = builtInFormats) { match ->
            PluginUseResult.Renderer(
                renderer = checkNotNull(match.renderer),
                pluginId = PluginDisplayText.sanitize(raw = match.pluginId),
            )
        }
    }

    /** Loads the plugins of the category of [kind] and hands the one contribution called [name] to [onMatch]. */
    private fun lookUp(
        kind: PluginContributionKind,
        name: String,
        taken: Collection<String>,
        onMatch: (Contribution) -> PluginUseResult,
    ): PluginUseResult {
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
            matches.size == 1 -> onMatch(matches.single())
            else ->
                PluginUseResult.NotFound(
                    available =
                        offered
                            .map { it.name }
                            .filterNot { it in taken }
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
            PluginContributionKind.REVERSE -> error("reverse engines have no registry for plugins")
            PluginContributionKind.RENDERER -> error("renderers have no registry for plugins")
        }
}
