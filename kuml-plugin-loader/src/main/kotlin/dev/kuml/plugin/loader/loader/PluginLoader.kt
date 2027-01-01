package dev.kuml.plugin.loader.loader

import dev.kuml.codegen.api.CodeGenRegistry
import dev.kuml.codegen.api.KumlCodeGeneratorProvider
import dev.kuml.codegen.reverse.registry.ReverseEngineRegistry
import dev.kuml.layout.KumlLayoutEngineProvider
import dev.kuml.layout.LayoutEngineId
import dev.kuml.layout.LayoutEngineRegistry
import dev.kuml.plugin.api.codegen.KumlCodegenPlugin
import dev.kuml.plugin.api.codegen.KumlPluginGenerator
import dev.kuml.plugin.api.core.KumlPlugin
import dev.kuml.plugin.api.core.PluginVersion
import dev.kuml.plugin.api.layout.KumlLayoutPlugin
import dev.kuml.plugin.api.renderer.KumlRendererPlugin
import dev.kuml.plugin.api.reverse.KumlReversePlugin
import dev.kuml.plugin.api.theme.KumlThemePlugin
import dev.kuml.plugin.loader.codegen.PluginGeneratorAdapter
import dev.kuml.plugin.loader.error.ManifestParseException
import dev.kuml.plugin.loader.error.PluginLoadException
import dev.kuml.plugin.loader.error.VersionMismatchException
import dev.kuml.plugin.loader.install.PluginInstallStore
import dev.kuml.plugin.loader.manifest.PluginManifest
import dev.kuml.plugin.loader.registry.PluginRegistry
import dev.kuml.plugin.loader.renderer.PluginRenderer
import dev.kuml.plugin.loader.renderer.PluginRenderers
import dev.kuml.plugin.loader.reverse.PluginReverseEngineAdapter
import dev.kuml.plugin.loader.reverse.PluginReverseEngines
import dev.kuml.plugin.loader.scan.PluginInventory
import dev.kuml.plugin.loader.scan.PluginScanPath
import dev.kuml.plugin.loader.text.PluginDisplayText
import dev.kuml.renderer.theme.core.KumlTheme
import dev.kuml.renderer.theme.core.KumlThemeProvider
import dev.kuml.renderer.theme.core.ThemeRegistry
import java.io.File
import java.io.IOException
import java.nio.file.Path

/**
 * Orchestrates plugin discovery, loading, and registration.
 *
 * ## Loading order
 * 1. Built-in classpath plugins (via ServiceLoader — backward-compatible)
 * 2. System-wide plugins (`$KUML_HOME/plugins/`)
 * 3. User-local plugins (`~/.kuml/plugins/`)
 * 4. Extra paths passed to [load]
 *
 * ## Install record
 * [load] loads a JAR from a scanned directory only if `installed-plugins.json` of that directory records its file
 * name with the SHA-256 of exactly the bytes that are loaded, see [PluginInstallStore]. This applies to every
 * directory, also the system-wide one and extra paths. The JAR is read into memory once; hash, manifest, classes
 * and resources come from these bytes. No lock is taken, so during a concurrent `kuml plugin install` a JAR may be
 * refused once.
 *
 * ## Class-loader isolation
 * Each external JAR gets its own [PluginClassLoader]. A plugin sees the JDK, the Kotlin standard library, the
 * plugin API with the types it uses, and its own JAR; other host classes are hidden. Plugins do not see each
 * other's classes. While plugin code is loaded and its contributions are obtained, the plugin class loader is
 * the context class loader. This is an API boundary, not a security sandbox.
 * Built-in classpath plugins share the application class loader.
 *
 * ## Fault isolation
 * [load] never fails because of one JAR: each JAR that cannot be loaded is reported in the returned
 * [PluginLoadReport] and its class loader is closed. A plugin is registered only after all its classes,
 * instances and contributions could be obtained. A refused JAR does not shadow another candidate of its id. Only [VirtualMachineError] is fatal and propagates.
 *
 * The inventory reads the manifest of every JAR in the scanned directories (size-limited, no plugin code runs). Beyond
 * that, a JAR whose name is not recorded is not read completely, hashed or unpacked; nothing is unpacked before the
 * hash of its bytes is accepted.
 *
 * ## Precedence for a duplicate id
 * The directory scanned later wins (extra paths over user over system); within one directory the
 * alphabetically first file name wins. If the winner cannot be loaded, the next candidate is tried. Once one
 * is loaded, the others are reported as [PluginLoadFailureReason.DUPLICATE_ID] and never instantiated.
 *
 * ## Names
 * [load] registers a contribution only if its name is not already used by a built-in or by an earlier plugin of the
 * same call; the others are reported in [PluginLoadReport.conflicts]. [loadJar] does not check names.
 * The CLI does not use [load] but [PluginContributions], which loads plugins only for a name it does not know.
 *
 * ## Renderers
 * Renderer plugins are registered nowhere either: `kuml render` gets one by output format from
 * [PluginContributions.renderer]. [load] reports a format that is taken, like the names of the other kinds.
 *
 * ## Note on ReverseEngineRegistry
 * The engines of a reverse plugin are registered nowhere: [ReverseEngineRegistry] is ServiceLoader based and holds
 * the built-ins only. `kuml reverse` gets an engine by its id from [PluginContributions.reverseEngine];
 * [dev.kuml.plugin.loader.reverse.PluginReverseEngines] gives host engines for a loaded plugin. [load] reports an
 * engine id that is taken, like the names of the other kinds.
 */
public object PluginLoader {
    /**
     * Load all plugins from default scan paths plus any [extraPaths].
     *
     * @param runtimeVersion The current kUML version (checked against a `kumlVersionRange`, see [PluginCompatibility])
     * @param extraPaths     Additional directories to scan for plugin JARs
     * @return what was loaded and which JARs were skipped
     */
    public fun load(
        runtimeVersion: PluginVersion,
        extraPaths: List<Path> = emptyList(),
    ): PluginLoadReport {
        val taken = loadBuiltInsViaServiceLoader()
        val candidates = PluginInventory.readCandidates(PluginScanPath.defaults() + extraPaths)
        val records = RecordCache()
        val loaded = mutableListOf<PluginManifest>()
        val conflicts = mutableListOf<PluginNameConflict>()
        val failures = candidates.failures.toMutableList()
        for (group in candidates.groups) {
            val result = loadGroup(group = group, records = records, runtimeVersion = runtimeVersion)
            failures += result.failures
            val plugin = result.loaded ?: continue
            loaded += plugin.manifest
            for (contribution in plugin.contributions) {
                // Built-ins and earlier plugins keep their names; the names of this call only, not the registries,
                // so that a reload does not report its own previous entries.
                if (taken.getValue(contribution.kind).add(contribution.name)) {
                    contribution.register()
                } else {
                    conflicts +=
                        PluginNameConflict(pluginId = contribution.pluginId, kind = contribution.kind, name = contribution.name)
                }
            }
        }
        return PluginLoadReport(
            loaded = loaded,
            failures = PluginInventory.sortByScanOrder(failures),
            conflicts = conflicts,
        )
    }

    /** Loads the first loadable candidate of one plugin id; registers no contribution. */
    internal fun loadGroup(
        group: List<PluginInventory.Candidate>,
        records: RecordCache,
        runtimeVersion: PluginVersion,
    ): GroupResult {
        var winner: PluginInventory.Candidate? = null
        var loaded: LoadedContributions? = null
        val failures = mutableListOf<PluginInventory.ScanFailure>()
        for (candidate in group) {
            val current = winner
            val failure =
                if (current != null) {
                    PluginInventory.duplicateFailure(loser = candidate, winner = current)
                } else {
                    val (store, snapshot) = records.of(candidate.jar)
                    val approval =
                        object : JarApproval {
                            override fun beforeRead(): PluginLoadFailure? =
                                store.checkName(snapshot = snapshot, jar = candidate.jar, pluginId = candidate.manifest.id)

                            override fun ofHash(sha256: String): PluginLoadFailure? =
                                store.check(
                                    snapshot = snapshot,
                                    jar = candidate.jar,
                                    pluginId = candidate.manifest.id,
                                    sha256 = sha256,
                                )
                        }
                    when (
                        val attempt =
                            attemptLoad(
                                jar = candidate.jar,
                                manifest = candidate.manifest,
                                runtimeVersion = runtimeVersion,
                                approval = approval,
                            )
                    ) {
                        is Attempt.Loaded -> {
                            winner = candidate
                            loaded = LoadedContributions(manifest = candidate.manifest, contributions = attempt.contributions)
                            null
                        }
                        is Attempt.Failed -> attempt.failure
                    }
                }
            if (failure != null) failures += PluginInventory.ScanFailure(dirIndex = candidate.dirIndex, failure = failure)
        }
        return GroupResult(loaded = loaded, failures = failures)
    }

    /**
     * Loads one JAR the caller names explicitly; does not consult an install record.
     *
     * @param expectedSha256 the loaded bytes must have this hash (hex); `null` means that the caller vouches for
     *                       the file (tests)
     * @throws ManifestParseException   if the manifest is invalid or too large
     * @throws VersionMismatchException if the plugin is incompatible (see [PluginCompatibility])
     * @throws PluginLoadException      if the JAR or manifest cannot be read, or loading the plugin fails
     */
    public fun loadJar(
        jar: File,
        runtimeVersion: PluginVersion,
        expectedSha256: String?,
    ) {
        val manifest =
            when (val read = PluginInventory.readManifest(jar = jar)) {
                is PluginInventory.ManifestRead.Ok -> read.manifest
                is PluginInventory.ManifestRead.Failed -> throw toException(failure = read.failure)
            }
        val approval =
            object : JarApproval {
                override fun beforeRead(): PluginLoadFailure? = null

                override fun ofHash(sha256: String): PluginLoadFailure? =
                    if (expectedSha256 == null || sha256.equals(expectedSha256, ignoreCase = true)) {
                        null
                    } else {
                        PluginLoadFailure(
                            jar = jar,
                            pluginId = manifest.id,
                            reason = PluginLoadFailureReason.MODIFIED,
                            message = "The loaded bytes of the JAR do not have the expected SHA-256",
                        )
                    }
            }
        when (val attempt = attemptLoad(jar = jar, manifest = manifest, runtimeVersion = runtimeVersion, approval = approval)) {
            is Attempt.Loaded -> attempt.contributions.forEach { it.register() }
            is Attempt.Failed -> throw toException(failure = attempt.failure)
        }
    }

    /** Reload all plugins (creates fresh class loaders). */
    public fun reload(
        runtimeVersion: PluginVersion,
        extraPaths: List<Path> = emptyList(),
    ): PluginLoadReport {
        PluginRegistry.all().forEach { PluginRegistry.unload(it.manifest.id) }
        return load(runtimeVersion = runtimeVersion, extraPaths = extraPaths)
    }

    // ── Internal helpers ──────────────────────────────────────────────────────

    private fun toException(failure: PluginLoadFailure): RuntimeException =
        when (failure.reason) {
            PluginLoadFailureReason.INVALID_MANIFEST ->
                ManifestParseException(message = failure.message, cause = failure.cause)
            PluginLoadFailureReason.INCOMPATIBLE_VERSION ->
                VersionMismatchException(pluginId = failure.pluginId.orEmpty(), message = failure.message)
            else -> PluginLoadException(message = failure.message, cause = failure.cause)
        }

    /**
     * Loads one plugin and records it in [PluginRegistry]; the contributions are returned, not registered. The
     * class loader is closed unless the plugin was loaded.
     */
    private fun attemptLoad(
        jar: File,
        manifest: PluginManifest,
        runtimeVersion: PluginVersion,
        approval: JarApproval,
    ): Attempt {
        val id = PluginDisplayText.sanitize(raw = manifest.id)

        fun failure(
            reason: PluginLoadFailureReason,
            message: String,
            cause: Throwable? = null,
        ) = Attempt.Failed(
            PluginLoadFailure(jar = jar, pluginId = manifest.id, reason = reason, message = message, cause = cause),
        )

        // Before the class loader is created: no plugin code runs for an incompatible plugin.
        PluginCompatibility.incompatibility(manifest = manifest, runtimeVersion = runtimeVersion)?.let { reason ->
            return failure(reason = PluginLoadFailureReason.INCOMPATIBLE_VERSION, message = reason)
        }

        fun loaderFailure(t: Throwable): Attempt.Failed {
            val root = PluginFaults.nonFatal(t)
            return if (root is PluginJarException) {
                failure(reason = PluginLoadFailureReason.UNREADABLE_JAR, message = "cannot use the JAR: ${root.message}", cause = root)
            } else if (root is IOException) {
                // The exception text may contain absolute paths, only the class name is reported.
                failure(
                    reason = PluginLoadFailureReason.UNREADABLE_JAR,
                    message = "cannot read the JAR (${root.javaClass.simpleName})",
                    cause = root,
                )
            } else {
                failure(
                    reason = PluginLoadFailureReason.CLASS_NOT_LOADABLE,
                    message = "Cannot create a class loader for plugin '$id' (${PluginFaults.describe(t = root)})",
                    cause = root,
                )
            }
        }

        // Refused by name: the JAR is not read at all.
        approval.beforeRead()?.let { return Attempt.Failed(it) }

        // Read once: what is hashed here is what the class loader serves. Nothing is unpacked before the hash is accepted.
        val source =
            try {
                PluginJarSnapshot.readHashed(jar = jar)
            } catch (t: Throwable) {
                return loaderFailure(t)
            }
        approval.ofHash(source.sha256)?.let { return Attempt.Failed(it) }
        val snapshot =
            try {
                PluginJarSnapshot.unpack(source = source)
            } catch (t: Throwable) {
                return loaderFailure(t)
            }
        val read = PluginInventory.parseManifest(jar = jar, bytes = snapshot.entries[PluginInventory.MANIFEST_ENTRY])
        if ((read as? PluginInventory.ManifestRead.Ok)?.manifest != manifest) {
            return failure(
                reason = PluginLoadFailureReason.UNREADABLE_JAR,
                message = "the JAR changed while it was read, or its ZIP structure is inconsistent",
            )
        }

        val classLoader =
            try {
                PluginClassLoader(snapshot = snapshot)
            } catch (t: Throwable) {
                return loaderFailure(t)
            }
        var registered = false
        try {
            val classes = mutableListOf<Pair<String, Class<*>>>()
            for (ext in manifest.extensions) {
                val name = PluginDisplayText.sanitize(raw = ext.implementation)
                val clazz =
                    try {
                        withPluginContext(loader = classLoader) { classLoader.loadClass(ext.implementation) }
                    } catch (t: Throwable) {
                        val root = PluginFaults.nonFatal(t)
                        val detail = PluginFaults.describe(t = root, loader = classLoader)
                        return failure(
                            reason = PluginLoadFailureReason.CLASS_NOT_LOADABLE,
                            message = "Class '$name' in plugin '$id' cannot be loaded ($detail)",
                            cause = root,
                        )
                    }
                if (!KumlPlugin::class.java.isAssignableFrom(clazz)) {
                    return failure(
                        reason = PluginLoadFailureReason.INSTANTIATION_FAILED,
                        message = "Class '$name' in plugin '$id' does not implement KumlPlugin",
                    )
                }
                classes += name to clazz
            }

            val instances = mutableListOf<KumlPlugin>()
            for ((name, clazz) in classes) {
                try {
                    instances +=
                        withPluginContext(loader = classLoader) { clazz.getDeclaredConstructor().newInstance() as KumlPlugin }
                } catch (t: Throwable) {
                    val root = PluginFaults.nonFatal(t)
                    val notLoadable =
                        root is ClassNotFoundException || (root is LinkageError && root !is ExceptionInInitializerError)
                    val detail = PluginFaults.describe(t = root, loader = classLoader)
                    return failure(
                        reason =
                            if (notLoadable) {
                                PluginLoadFailureReason.CLASS_NOT_LOADABLE
                            } else {
                                PluginLoadFailureReason.INSTANTIATION_FAILED
                            },
                        message = "Failed to instantiate '$name' in plugin '$id' ($detail)",
                        cause = root,
                    )
                }
            }

            try {
                // Everything a plugin contributes is obtained before the first registration: the registries
                // have no removal, so this is what keeps a failing plugin out of them.
                // The context loader covers only the plugin calls; the registrations are host code.
                val contributions =
                    withPluginContext(loader = classLoader) { prepareContributions(pluginId = manifest.id, plugins = instances) }
                PluginRegistry.register(LoadedPlugin(manifest = manifest, plugins = instances, classLoader = classLoader))
                registered = true
                return Attempt.Loaded(contributions)
            } catch (t: Throwable) {
                val root = PluginFaults.nonFatal(t)
                return failure(
                    reason = PluginLoadFailureReason.REGISTRATION_FAILED,
                    message =
                        if (root is IncompatibleContributionException) {
                            "Failed to register the contributions of plugin '$id': ${root.message}"
                        } else {
                            val detail = PluginFaults.describe(t = root, loader = classLoader)
                            "Failed to register the contributions of plugin '$id' ($detail)"
                        },
                    cause = root,
                )
            }
        } finally {
            if (!registered) {
                classLoader.close()
            }
        }
    }

    private fun prepareContributions(
        pluginId: String,
        plugins: List<KumlPlugin>,
    ): List<Contribution> =
        plugins.flatMap { plugin ->
            when (plugin) {
                is KumlThemePlugin -> prepareThemes(pluginId = pluginId, plugin = plugin)
                is KumlLayoutPlugin -> prepareEngines(pluginId = pluginId, plugin = plugin)
                is KumlCodegenPlugin -> prepareGenerators(pluginId = pluginId, plugin = plugin)
                is KumlReversePlugin -> prepareReverse(pluginId = pluginId, plugin = plugin)
                is KumlRendererPlugin -> prepareRenderers(pluginId = pluginId, plugin = plugin)
                else -> emptyList()
            }
        }

    private fun prepareThemes(
        pluginId: String,
        plugin: KumlThemePlugin,
    ): List<Contribution> =
        plugin.themes().map { theme ->
            val capturedTheme: KumlTheme = theme
            val capturedName: String = theme.name
            val provider =
                object : KumlThemeProvider {
                    override val name: String = capturedName

                    override fun theme(): KumlTheme = capturedTheme
                }
            return@map Contribution(kind = PluginContributionKind.THEME, name = capturedName, pluginId = pluginId) {
                ThemeRegistry.register(provider)
            }
        }

    private fun prepareEngines(
        pluginId: String,
        plugin: KumlLayoutPlugin,
    ): List<Contribution> =
        plugin.engines().map { engine ->
            // The adapter reads id and capabilities once, so registration calls no plugin code.
            val adapter = PluginLayoutEngineAdapter(delegate = engine)
            val provider =
                object : KumlLayoutEngineProvider {
                    override val id: LayoutEngineId = adapter.id

                    override fun engine() = adapter
                }
            return@map Contribution(kind = PluginContributionKind.LAYOUT, name = adapter.id.value, pluginId = pluginId) {
                LayoutEngineRegistry.register(provider)
            }
        }

    /** There is no registry for renderers: the contribution carries the renderer of one output format itself. */
    private fun prepareRenderers(
        pluginId: String,
        plugin: KumlRendererPlugin,
    ): List<Contribution> =
        PluginRenderers.adapt(plugin).map { renderer ->
            Contribution(
                kind = PluginContributionKind.RENDERER,
                name = renderer.format,
                pluginId = pluginId,
                renderer = renderer,
            ) {}
        }

    /** There is no registry for reverse engines (see KDoc): the contribution carries the engine itself. */
    private fun prepareReverse(
        pluginId: String,
        plugin: KumlReversePlugin,
    ): List<Contribution> =
        PluginReverseEngines.adapt(plugin).map { adapter ->
            Contribution(
                kind = PluginContributionKind.REVERSE,
                name = adapter.id,
                pluginId = pluginId,
                reverseEngine = adapter,
            ) {}
        }

    private fun prepareGenerators(
        pluginId: String,
        plugin: KumlCodegenPlugin,
    ): List<Contribution> {
        // Type erasure: a JAR built against the previous API still loads and returns KumlCodeGenerator objects.
        val contributed: List<*> = plugin.generators()
        return contributed.map { generator ->
            if (generator !is KumlPluginGenerator) {
                throw IncompatibleContributionException(
                    "it was built for an older codegen plugin API; rebuild it against this kUML version",
                )
            }
            // The adapter reads id and displayName once, so registration calls no plugin code.
            val adapter = PluginGeneratorAdapter(delegate = generator)
            val provider =
                object : KumlCodeGeneratorProvider {
                    override fun generator() = adapter
                }
            return@map Contribution(kind = PluginContributionKind.CODEGEN, name = adapter.id, pluginId = pluginId) {
                CodeGenRegistry.register(provider)
            }
        }
    }

    /** Registers the built-ins and returns the names they occupy, per kind. */
    private fun loadBuiltInsViaServiceLoader(): Map<PluginContributionKind, MutableSet<String>> {
        val taken = PluginContributionKind.entries.associateWith { mutableSetOf<String>() }
        java.util.ServiceLoader
            .load(KumlThemeProvider::class.java)
            .forEach {
                ThemeRegistry.register(it)
                taken.getValue(PluginContributionKind.THEME) += it.name
            }
        java.util.ServiceLoader
            .load(KumlLayoutEngineProvider::class.java)
            .forEach {
                LayoutEngineRegistry.register(it)
                taken.getValue(PluginContributionKind.LAYOUT) += it.id.value
            }
        // Short forms of the CLI, see DiagramLayoutSetup.normaliseEngineId.
        taken.getValue(PluginContributionKind.LAYOUT) += listOf("elk", "grid", "auto")
        java.util.ServiceLoader
            .load(KumlCodeGeneratorProvider::class.java)
            .forEach {
                CodeGenRegistry.register(it)
                taken.getValue(PluginContributionKind.CODEGEN) += it.generator().id
            }
        ReverseEngineRegistry.all().forEach { taken.getValue(PluginContributionKind.REVERSE) += it.id }
        // `--lang auto` of the CLI.
        taken.getValue(PluginContributionKind.REVERSE) += "auto"
        // The formats of `kuml render -f`.
        taken.getValue(PluginContributionKind.RENDERER) += listOf("svg", "png", "latex", "tex", "apng", "webp", "mp4")
        return taken
    }

    private sealed interface Attempt {
        class Loaded(
            val contributions: List<Contribution>,
        ) : Attempt

        class Failed(
            val failure: PluginLoadFailure,
        ) : Attempt
    }
}

/**
 * A contribution of a plugin that was built against an incompatible plugin API, or that is not valid. The message is
 * host text; plugin text in it is sanitised.
 */
internal class IncompatibleContributionException(
    message: String,
) : RuntimeException(message)

/** One theme, layout engine, generator, reverse engine or renderer format of a loaded plugin, not yet registered. */
internal class Contribution(
    val kind: PluginContributionKind,
    val name: String,
    val pluginId: String,
    /** Set for [PluginContributionKind.REVERSE] only. */
    val reverseEngine: PluginReverseEngineAdapter? = null,
    /** Set for [PluginContributionKind.RENDERER] only. */
    val renderer: PluginRenderer? = null,
    val register: () -> Unit,
)

internal class LoadedContributions(
    val manifest: PluginManifest,
    val contributions: List<Contribution>,
)

internal class GroupResult(
    val loaded: LoadedContributions?,
    val failures: List<PluginInventory.ScanFailure>,
)

/** Decides whether a JAR may be read, and whether its bytes may be loaded. */
internal interface JarApproval {
    fun beforeRead(): PluginLoadFailure?

    fun ofHash(sha256: String): PluginLoadFailure?
}

/** The install record of each plugin directory, read once; no lock is taken, the record is replaced atomically. */
internal class RecordCache {
    private val records = mutableMapOf<File, Pair<PluginInstallStore, PluginInstallStore.Snapshot>>()

    fun of(jar: File): Pair<PluginInstallStore, PluginInstallStore.Snapshot> {
        val parent = jar.absoluteFile.parentFile
        return records.getOrPut(parent) {
            val store = PluginInstallStore(dir = parent.toPath())
            store to store.snapshot()
        }
    }
}
