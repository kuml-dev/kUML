package dev.kuml.plugin.loader.loader

import dev.kuml.codegen.api.CodeGenRegistry
import dev.kuml.codegen.api.KumlCodeGeneratorProvider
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
 * ## Precedence for a duplicate id
 * The directory scanned later wins (extra paths over user over system); within one directory the
 * alphabetically first file name wins. If the winner cannot be loaded, the next candidate is tried. Once one
 * is loaded, the others are reported as [PluginLoadFailureReason.DUPLICATE_ID] and never instantiated.
 *
 * ## Note on ReverseEngineRegistry
 * The engines of a reverse plugin are checked while loading but registered nowhere:
 * [dev.kuml.codegen.reverse.registry.ReverseEngineRegistry] is ServiceLoader based and `kuml reverse` does not
 * use installed plugins. [dev.kuml.plugin.loader.reverse.PluginReverseEngines] gives host engines for a loaded plugin.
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
        loadBuiltInsViaServiceLoader()
        val candidates = PluginInventory.readCandidates(PluginScanPath.defaults() + extraPaths)
        // Each record is read once per call; no lock is taken, the record is replaced atomically.
        val records = mutableMapOf<File, Pair<PluginInstallStore, PluginInstallStore.Snapshot>>()
        val loaded = mutableListOf<PluginManifest>()
        val failures = candidates.failures.toMutableList()
        for (group in candidates.groups) {
            var winner: PluginInventory.Candidate? = null
            for (candidate in group) {
                val current = winner
                val failure =
                    if (current != null) {
                        PluginInventory.duplicateFailure(loser = candidate, winner = current)
                    } else {
                        val (store, snapshot) =
                            records.getOrPut(candidate.jar.absoluteFile.parentFile) {
                                val store =
                                    PluginInstallStore(
                                        dir =
                                            candidate.jar.absoluteFile.parentFile
                                                .toPath(),
                                    )
                                store to store.snapshot()
                            }
                        attemptLoad(jar = candidate.jar, manifest = candidate.manifest, runtimeVersion = runtimeVersion) { sha256 ->
                            store.check(snapshot = snapshot, jar = candidate.jar, pluginId = candidate.manifest.id, sha256 = sha256)
                        }
                    }
                if (failure == null) {
                    winner = candidate
                    loaded += candidate.manifest
                } else {
                    failures += PluginInventory.ScanFailure(dirIndex = candidate.dirIndex, failure = failure)
                }
            }
        }
        return PluginLoadReport(loaded = loaded, failures = PluginInventory.sortByScanOrder(failures))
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
            when (val read = PluginInventory.readManifest(jar)) {
                is PluginInventory.ManifestRead.Ok -> read.manifest
                is PluginInventory.ManifestRead.Failed -> throw toException(failure = read.failure)
            }
        attemptLoad(jar = jar, manifest = manifest, runtimeVersion = runtimeVersion) { sha256 ->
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
        }?.let { throw toException(failure = it) }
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

    /** Loads one plugin; `null` means loaded. The class loader is closed unless the plugin was registered. */
    private fun attemptLoad(
        jar: File,
        manifest: PluginManifest,
        runtimeVersion: PluginVersion,
        check: (sha256: String) -> PluginLoadFailure?,
    ): PluginLoadFailure? {
        val id = PluginDisplayText.sanitize(raw = manifest.id)

        fun failure(
            reason: PluginLoadFailureReason,
            message: String,
            cause: Throwable? = null,
        ) = PluginLoadFailure(jar = jar, pluginId = manifest.id, reason = reason, message = message, cause = cause)

        // Before the class loader is created: no plugin code runs for an incompatible plugin.
        PluginCompatibility.incompatibility(manifest = manifest, runtimeVersion = runtimeVersion)?.let { reason ->
            return failure(reason = PluginLoadFailureReason.INCOMPATIBLE_VERSION, message = reason)
        }

        fun loaderFailure(t: Throwable): PluginLoadFailure {
            val root = PluginFaults.nonFatal(t)
            return if (root is IOException) {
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

        // Read once: what is hashed here is what the class loader serves.
        val snapshot =
            try {
                PluginJarSnapshot.read(jar = jar)
            } catch (t: Throwable) {
                return loaderFailure(t)
            }
        check(snapshot.sha256)?.let { return it }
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
                val registrations = withPluginContext(loader = classLoader) { prepareContributions(instances) }
                registrations.forEach { it() }
                PluginRegistry.register(LoadedPlugin(manifest = manifest, plugins = instances, classLoader = classLoader))
                registered = true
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
            return null
        } finally {
            if (!registered) {
                classLoader.close()
            }
        }
    }

    private fun prepareContributions(plugins: List<KumlPlugin>): List<() -> Unit> =
        plugins.flatMap { plugin ->
            when (plugin) {
                is KumlThemePlugin -> prepareThemes(plugin)
                is KumlLayoutPlugin -> prepareEngines(plugin)
                is KumlCodegenPlugin -> prepareGenerators(plugin)
                is KumlReversePlugin -> prepareReverse(plugin)
                is KumlRendererPlugin -> emptyList() // RendererRegistry — deferred to V3.0.29
                else -> emptyList()
            }
        }

    private fun prepareThemes(plugin: KumlThemePlugin): List<() -> Unit> =
        plugin.themes().map { theme ->
            val capturedTheme: KumlTheme = theme
            val capturedName: String = theme.name
            val provider =
                object : KumlThemeProvider {
                    override val name: String = capturedName

                    override fun theme(): KumlTheme = capturedTheme
                }
            return@map { ThemeRegistry.register(provider) }
        }

    private fun prepareEngines(plugin: KumlLayoutPlugin): List<() -> Unit> =
        plugin.engines().map { engine ->
            val capturedId: LayoutEngineId = engine.id
            val provider =
                object : KumlLayoutEngineProvider {
                    override val id: LayoutEngineId = capturedId

                    override fun engine() = engine
                }
            return@map { LayoutEngineRegistry.register(provider) }
        }

    /** Only checks the contributions: there is no registry for them (see KDoc). */
    private fun prepareReverse(plugin: KumlReversePlugin): List<() -> Unit> {
        PluginReverseEngines.adapt(plugin)
        return emptyList()
    }

    private fun prepareGenerators(plugin: KumlCodegenPlugin): List<() -> Unit> {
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
            return@map { CodeGenRegistry.register(provider) }
        }
    }

    private fun loadBuiltInsViaServiceLoader() {
        java.util.ServiceLoader
            .load(KumlThemeProvider::class.java)
            .forEach { ThemeRegistry.register(it) }
        java.util.ServiceLoader
            .load(KumlLayoutEngineProvider::class.java)
            .forEach { LayoutEngineRegistry.register(it) }
        java.util.ServiceLoader
            .load(KumlCodeGeneratorProvider::class.java)
            .forEach { CodeGenRegistry.register(it) }
    }
}

/** A contribution of a plugin that was built against an incompatible plugin API. The message is host text. */
internal class IncompatibleContributionException(
    message: String,
) : RuntimeException(message)
