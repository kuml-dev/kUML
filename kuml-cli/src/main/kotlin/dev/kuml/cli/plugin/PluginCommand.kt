package dev.kuml.cli.plugin

import com.github.ajalt.clikt.core.BadParameterValue
import com.github.ajalt.clikt.core.CliktCommand
import com.github.ajalt.clikt.core.Context
import com.github.ajalt.clikt.core.ProgramResult
import com.github.ajalt.clikt.core.subcommands
import com.github.ajalt.clikt.parameters.arguments.argument
import com.github.ajalt.clikt.parameters.arguments.optional
import com.github.ajalt.clikt.parameters.options.default
import com.github.ajalt.clikt.parameters.options.flag
import com.github.ajalt.clikt.parameters.options.option
import com.github.ajalt.clikt.parameters.types.choice
import dev.kuml.cli.ExitCodes
import dev.kuml.cli.KumlVersion
import dev.kuml.plugin.api.core.PluginVersion
import dev.kuml.plugin.loader.install.PluginInstallSource
import dev.kuml.plugin.loader.install.PluginInstallStore
import dev.kuml.plugin.loader.install.PluginInstallUpdate
import dev.kuml.plugin.loader.loader.PluginCompatibility
import dev.kuml.plugin.loader.loader.PluginLoadFailure
import dev.kuml.plugin.loader.loader.PluginLoadFailureReason
import dev.kuml.plugin.loader.loader.PluginLoader
import dev.kuml.plugin.loader.manifest.PluginManifest
import dev.kuml.plugin.loader.registry.PluginAssessment
import dev.kuml.plugin.loader.registry.PluginAssessor
import dev.kuml.plugin.loader.registry.PluginDownloader
import dev.kuml.plugin.loader.registry.PluginRegistry
import dev.kuml.plugin.loader.registry.PluginRegistryClient
import dev.kuml.plugin.loader.registry.PluginRegistryEntry
import dev.kuml.plugin.loader.registry.PluginRegistryException
import dev.kuml.plugin.loader.registry.PluginRegistryIndex
import dev.kuml.plugin.loader.registry.PluginRelease
import dev.kuml.plugin.loader.registry.PluginReleaseChoice
import dev.kuml.plugin.loader.registry.PluginReleaseSelection
import dev.kuml.plugin.loader.registry.PluginSigningKey
import dev.kuml.plugin.loader.registry.PluginStatsFormat
import dev.kuml.plugin.loader.registry.PluginWarningCode
import dev.kuml.plugin.loader.registry.PluginWarningSeverity
import dev.kuml.plugin.loader.registry.RegistryCheck
import dev.kuml.plugin.loader.scan.InstalledPlugin
import dev.kuml.plugin.loader.scan.PluginInventory
import dev.kuml.plugin.loader.scan.PluginScanPath
import dev.kuml.plugin.loader.signature.PluginSignatureVerifier
import dev.kuml.plugin.loader.signature.TrustedKey
import dev.kuml.plugin.loader.signature.TrustedKeyring
import dev.kuml.plugin.loader.text.PluginDisplayText
import java.io.File
import java.io.IOException
import java.nio.file.Files
import java.nio.file.Path

/**
 * The `kuml plugin` subcommand group.
 *
 * Sub-subcommands:
 * - `list`          — list installed plugins
 * - `search`        — search the remote registry (plugins.kuml.dev)
 * - `install`       — install a plugin from a JAR file or from the registry
 * - `remove`        — remove an installed plugin
 * - `adopt`         — record a JAR that was put into a plugin directory by hand
 * - `info`          — show plugin details
 * - `permissions`   — show plugin permissions
 * - `reload`        — load all plugins once and report failures
 * - `init`          — scaffold a new plugin project
 * - `check-updates` — compare installed versions against registry (V3.1.11)
 * - `upgrade`       — upgrade one or all plugins to the latest registry version (V3.1.11)
 * - `trust`         — manage locally trusted plugin signing keys (S1)
 * - `release-entry` — print the registry release entry of a plugin JAR
 */
internal class PluginCommand : CliktCommand(name = "plugin") {
    init {
        subcommands(
            PluginListCommand(),
            PluginSearchCommand(),
            PluginInstallCommand(),
            PluginRemoveCommand(),
            PluginAdoptCommand(),
            PluginInfoCommand(),
            PluginPermissionsCommand(),
            PluginReloadCommand(),
            PluginInitCommand(),
            PluginCheckUpdatesCommand(),
            PluginUpgradeCommand(),
            PluginTrustCommand(),
            PluginReleaseEntryCommand(),
        )
    }

    override fun help(context: Context): String =
        "Manage kUML plugins (install, adopt, remove, list, info, release-entry). " +
            "render and generate use installed themes, layout engines and code generators by name, " +
            "reverse their reverse engines. Plugin code runs with your full user rights. " +
            "This kUML supports plugin API ${PluginCompatibility.supportedApiVersions}."

    override fun run() = Unit
}

// ── `kuml plugin list` ────────────────────────────────────────────────────────

internal class PluginListCommand : CliktCommand(name = "list") {
    @Suppress("UnusedPrivateProperty")
    private val installed by option("--installed", help = "Show only installed plugins (default)").flag(default = true)

    override fun help(context: Context): String = "List installed kUML plugins."

    override fun run() {
        val inventory = PluginInventory.scan()
        val plugins = inventory.plugins
        if (plugins.isEmpty()) {
            echo("No plugins installed.")
            if (inventory.failures.isEmpty()) {
                echo("Install plugins with: kuml plugin install <path-to-plugin.jar> or <id>[@version]")
            }
            reportUnusableJars(inventory.failures)
            return
        }
        val runtimeVersion = parseRuntimeVersion()
        echo("Installed plugins (${plugins.size}):\n")
        for (p in plugins) {
            val m = p.manifest
            echo("  ${safe(m.id)}  v${safe(m.version)}")
            echo("    Name:        ${safe(m.name)}")
            echo(
                "    Categories:  ${m.extensions
                    .map { it.category }
                    .distinct()
                    .joinToString(", ") { safe(it) }}",
            )
            if (m.maintainer.isNotBlank()) echo("    Maintainer:  ${safe(m.maintainer)}")
            echo("    Plugin API:  ${m.pluginApiVersion?.let { safe(it) } ?: "none declared"}")
            PluginCompatibility.incompatibility(manifest = m, runtimeVersion = runtimeVersion)?.let {
                echo("    Incompatible: ${safeMessage(it)}")
            }
            storeOf(p.jar).refusal(jar = p.jar, pluginId = m.id)?.let {
                echo("    Not loaded:   ${safeMessage(it.message)}")
            }
            echo("")
        }
        reportUnusableJars(inventory.failures)
    }
}

// ── `kuml plugin search` ─────────────────────────────────────────────────────

/**
 * Searches the remote kUML plugin registry at [plugins.kuml.dev](https://plugins.kuml.dev).
 *
 * Without a [query] argument all available plugins are listed.
 * An optional [category] filter narrows results to one of the five plugin categories.
 * The [sort] option controls result ordering (default: `name`).
 *
 * @param client Injected for testing; defaults to [PluginRegistryClient] with the production URL.
 */
internal class PluginSearchCommand(
    private val client: PluginRegistryClient = PluginRegistryClient(),
) : CliktCommand(name = "search") {
    private val query by argument(
        help = "Search term matched against plugin id, name or category (case-insensitive). Omit to list all.",
    ).optional()

    private val category by option(
        "--category",
        help = "Filter by category: theme, renderer, layout, codegen, reverse",
    )

    private val sort by option(
        "--sort",
        help = "Sort order: rating (highest first), downloads (most first), name (alphabetical, default)",
    ).choice("rating", "downloads", "name").default("name")

    override fun help(context: Context): String =
        "Search the kUML plugin registry (plugins.kuml.dev). Omit the query to list all available plugins."

    override fun run() {
        val index =
            try {
                client.fetchIndex()
            } catch (e: PluginRegistryException) {
                System.err.println("Error: Could not reach the plugin registry: ${safeMessage(e.message.orEmpty())}")
                System.err.println("Check your internet connection or visit https://plugins.kuml.dev directly.")
                throw ProgramResult(ExitCodes.ONLINE_ERROR)
            }
        reportRegistryWarnings(index.warnings)

        var results = index.search(query ?: "")

        category?.let { cat ->
            results = results.filter { it.category.equals(cat, ignoreCase = true) }
        }

        results = sortResults(entries = results, sortBy = sort)

        if (results.isEmpty()) {
            echo("No plugins found.")
            if (!query.isNullOrBlank() || category != null) {
                echo("Try 'kuml plugin search' without filters to list all available plugins.")
            }
            return
        }

        val label = if (query.isNullOrBlank() && category == null) "Available" else "Matching"
        echo("$label plugins (${results.size}):\n")
        for (e in results) {
            val starStr = PluginStatsFormat.stars(e.rating)
            val dlStr = PluginStatsFormat.compactDownloads(e.downloadCount)
            echo("  ${safe(e.id)}  v${safe(e.version)}   $starStr  ▼ $dlStr")
            echo("    Name:      ${safe(e.name)}")
            echo("    Category:  ${safe(e.category)}")
            if (e.kumlVersionRange.isNotBlank()) echo("    kUML:      ${safe(e.kumlVersionRange)}")
            if (e.maintainer.isNotBlank()) echo("    Maintainer: ${safe(e.maintainer)}")
            if (e.homepage.isNotBlank()) echo("    Homepage:  ${safe(e.homepage)}")
            echo("    Install:   ${installability(e)}")
            echo("")
        }
        echo("Install a release: kuml plugin install <id>[@version]")
        echo("Install a JAR file: kuml plugin install <path-to-plugin.jar>")
    }

    private fun installability(entry: PluginRegistryEntry): String =
        when (val choice = PluginReleaseSelection.choose(entry = entry, runtimeVersion = parseRuntimeVersion())) {
            is PluginReleaseChoice.Found -> "v${safe(choice.release.version)}"
            PluginReleaseChoice.NoReleases -> "not installable (no release)"
            is PluginReleaseChoice.UnknownVersion, is PluginReleaseChoice.Incompatible ->
                "not installable (no compatible release)"
        }

    private fun sortResults(
        entries: List<PluginRegistryEntry>,
        sortBy: String,
    ): List<PluginRegistryEntry> =
        when (sortBy) {
            "rating" ->
                entries.sortedWith(
                    compareByDescending<PluginRegistryEntry> { it.rating ?: -1.0 }
                        .thenBy { it.name.lowercase() }
                        .thenBy { it.id },
                )
            "downloads" ->
                entries.sortedWith(
                    compareByDescending<PluginRegistryEntry> { it.downloadCount }
                        .thenBy { it.name.lowercase() }
                        .thenBy { it.id },
                )
            else ->
                // default: name, tiebreak by id for stability
                entries.sortedWith(
                    compareBy<PluginRegistryEntry> { it.name.lowercase() }
                        .thenBy { it.id },
                )
        }
}

// ── `kuml plugin install` ─────────────────────────────────────────────────────

// The `id` pattern of the manifest schema of the registry, optionally followed by `@X.Y.Z`.
private val REGISTRY_ID =
    Regex("""[a-z][a-z0-9]*(-[a-z0-9]+)*(\.[a-z][a-z0-9]*(-[a-z0-9]+)*)*""")
private val RELEASE_VERSION = Regex("""(0|[1-9][0-9]{0,8})\.(0|[1-9][0-9]{0,8})\.(0|[1-9][0-9]{0,8})""")
private const val MAX_ID_LENGTH = 128

/** What the argument of `install` names. */
internal sealed interface InstallSource {
    data class JarFile(
        val path: String,
    ) : InstallSource

    data class Registry(
        val id: String,
        val version: String?,
    ) : InstallSource
}

/**
 * Decided by the text alone, never by what exists on disk: a name ending in `.jar` or with a path separator is a
 * file, `<id>[@X.Y.Z]` is a plugin of the registry, everything else is a file.
 */
internal fun installSourceOf(argument: String): InstallSource {
    if (argument.endsWith(".jar") || '/' in argument || '\\' in argument) return InstallSource.JarFile(argument)
    val id = argument.substringBefore('@')
    val version = if ('@' in argument) argument.substringAfter('@') else null
    val registry =
        id.length <= MAX_ID_LENGTH &&
            REGISTRY_ID.matches(id) &&
            (version == null || RELEASE_VERSION.matches(version))
    return if (registry) InstallSource.Registry(id = id, version = version) else InstallSource.JarFile(argument)
}

private const val REGISTRY_HINT = "To install from the registry pass <id>[@version]."

internal class PluginInstallCommand(
    private val keyring: TrustedKeyring = TrustedKeyring(),
    private val installer: PluginInstaller = PluginInstaller(),
    private val indexProvider: () -> PluginRegistryIndex = { PluginRegistryClient().fetchIndex() },
    private val downloaderFactory: () -> PluginDownloader = { PluginDownloader() },
) : CliktCommand(name = "install") {
    private val source by argument(help = "Path to a plugin JAR file, or <id>[@version] of a plugin in the registry")

    private val force by option("--force", help = "Replace existing plugin with the same ID").flag()

    private val skipSignatureCheck by option(
        "--skip-signature-check",
        help = "Skip Ed25519 signature verification entirely (unsafe, use only for local development JARs)",
    ).flag(default = false)

    private val allowUnsigned by option(
        "--allow-unsigned",
        help = "Install even if the plugin has no signature or no trusted key is known (an INVALID signature is still refused)",
    ).flag(default = false)

    private val trustedKey by option(
        "--trusted-key",
        help = "Base64 Ed25519 public key (X.509 DER) to trust for this install only",
    )

    override fun help(context: Context): String =
        "Install a kUML plugin from a JAR file or, by <id>[@version], from the registry (plugins.kuml.dev). " +
            "The JAR must contain a kuml-plugin.json manifest. The plugin is stored and load-checked. render and " +
            "generate use its themes, layout engines and code generators by name, render its renderers (by " +
            "output format), reverse its reverse engines."

    override fun run() {
        try {
            when (val target = installSourceOf(source)) {
                is InstallSource.JarFile -> installJar(jarFile = readableJar(target.path))
                is InstallSource.Registry -> installRelease(target)
            }
        } catch (e: PluginInstallException) {
            echo("Error: ${safeMessage(e.message.orEmpty())}", err = true)
            throw ProgramResult(e.exitCode)
        }
    }

    // The texts are those of Clikt's `file()`: exitCodeFor turns them into exit code 4.
    private fun readableJar(path: String): File {
        val file = File(path)
        val problem =
            when {
                !file.exists() -> "does not exist"
                file.isDirectory -> "is a directory"
                !file.canRead() -> "is not readable"
                else -> return file
            }
        throw BadParameterValue("file \"${safe(path)}\" $problem. $REGISTRY_HINT")
    }

    private fun installJar(jarFile: File) {
        val candidate = installer.inspect(jar = jarFile, label = "'${safe(jarFile.name)}'")
        val manifest = candidate.manifest
        val verified =
            verify(
                candidate = candidate,
                signature = if (skipSignatureCheck) null else PluginSignatureVerifier.readSigFile(jarFile),
                registryKeys = emptyList(),
            )

        val result =
            installer.install(
                plugin = verified,
                targetNames = listOf(fileNameOrNull(jarFile.name) ?: fileNameForId(manifest.id)),
                replaceInstalled = force,
                overwriteUnusable = force,
                source = PluginInstallSource.FILE,
                origin = safe(jarFile.name),
            )

        report(result = result, manifest = manifest)
        echoPermissions(manifest)
    }

    private fun installRelease(target: InstallSource.Registry) {
        // A name that could be both is never resolved silently.
        val sameName = File(source)
        if (sameName.exists() && !sameName.isDirectory) {
            echo(
                "Error: '${safe(source)}' is a plugin id and also a file in the current directory. " +
                    "Use './${safe(source)}' for the file, or run the command in another directory.",
                err = true,
            )
            throw ProgramResult(ExitCodes.USAGE)
        }
        // Before anything is fetched.
        if (!force) installer.refuseIfInstalled(id = target.id, source = PluginInstallSource.REGISTRY)
        val index =
            try {
                indexProvider()
            } catch (e: PluginRegistryException) {
                echo("Error: Could not reach the plugin registry: ${safeMessage(e.message.orEmpty())}", err = true)
                throw ProgramResult(ExitCodes.ONLINE_ERROR)
            }
        reportRegistryWarnings(index.warnings)
        val entry =
            index.find(target.id) ?: throw PluginInstallException(
                message = "Plugin '${safe(target.id)}' is not in the registry. Search with: kuml plugin search",
                exitCode = ExitCodes.PLUGIN_NOT_FOUND,
            )
        val release = releaseOf(entry = entry, version = target.version)
        val registrySource = RegistryPluginSource(downloader = downloaderFactory(), installer = installer)

        echo("Downloading ${safe(entry.id)} v${safe(release.version)} ...")
        registrySource.withCandidate(entry = entry, release = release) { candidate, signature ->
            val manifest = candidate.manifest
            val verified =
                verify(
                    candidate = candidate,
                    signature = if (skipSignatureCheck) null else signature,
                    registryKeys = entry.signingKeys,
                )
            echoPermissions(manifest)
            val result =
                installer.install(
                    plugin = verified,
                    targetNames = registrySource.targetNames(downloadedJar = candidate.source.toPath(), id = entry.id),
                    replaceInstalled = force,
                    overwriteUnusable = force,
                    source = PluginInstallSource.REGISTRY,
                    origin = safeMessage(originOf(release.url)),
                )
            report(result = result, manifest = manifest)
        }
    }

    private fun releaseOf(
        entry: PluginRegistryEntry,
        version: String?,
    ): PluginRelease {
        val id = safe(entry.id)
        return when (
            val choice =
                PluginReleaseSelection.choose(entry = entry, runtimeVersion = parseRuntimeVersion(), version = version)
        ) {
            is PluginReleaseChoice.Found -> choice.release
            PluginReleaseChoice.NoReleases -> throw PluginInstallException(
                message =
                    "Plugin '$id' has no installable release in the registry. " +
                        "Download its JAR and run: kuml plugin install <path-to-plugin.jar>",
                exitCode = ExitCodes.PLUGIN_NOT_FOUND,
            )
            is PluginReleaseChoice.UnknownVersion -> throw PluginInstallException(
                message =
                    "Plugin '$id' has no release '${safe(version.orEmpty())}'. " +
                        "Available: ${choice.available.joinToString(", ") { safe(it) }}",
                exitCode = ExitCodes.PLUGIN_NOT_FOUND,
            )
            is PluginReleaseChoice.Incompatible -> throw PluginInstallException(
                message = choice.reason,
                exitCode = ExitCodes.PLUGIN_VERSION_INCOMPATIBLE,
            )
        }
    }

    private fun verify(
        candidate: PluginCandidate,
        signature: String?,
        registryKeys: List<PluginSigningKey>,
    ): VerifiedPlugin {
        val verified =
            installer.verify(
                candidate = candidate,
                signatureBase64 = signature,
                options = SignatureOptions(skip = skipSignatureCheck, allowUnsigned = allowUnsigned),
                trustedKeys = { trustAnchors(candidate.manifest.id) + registryKeys },
            )
        echo(safeMessage(verified.notice), err = verified.skipped)
        return verified
    }

    private fun report(
        result: PluginInstallResult,
        manifest: PluginManifest,
    ) {
        result.removed.forEach { echo("Removed previous JAR: ${safe(it)}") }
        echo("Installed: ${safe(manifest.name)} v${safe(manifest.version)} (${safe(manifest.id)})")
    }

    private fun echoPermissions(manifest: PluginManifest) {
        if (manifest.permissions.isEmpty()) return
        echo("  Declared permissions (not enforced at runtime): ${manifest.permissions.joinToString(", ") { safe(it) }}")
    }

    /**
     * --trusted-key and the local keyring. The key declared inside the plugin's own manifest is NOT a trust anchor
     * (anyone can self-sign their own JAR).
     */
    private fun trustAnchors(pluginId: String): List<PluginSigningKey> =
        buildList {
            trustedKey?.let { add(PluginSigningKey(publicKey = it, keyId = "cli", validFrom = "1970-01-01")) }
            addAll(
                try {
                    keyring.keysFor(pluginId)
                } catch (e: IllegalStateException) {
                    throw PluginInstallException(
                        message = e.message.orEmpty(),
                        exitCode = ExitCodes.PLUGIN_SIGNATURE_INVALID,
                        cause = e,
                    )
                },
            )
        }
}

// ── `kuml plugin remove` ──────────────────────────────────────────────────────

internal class PluginRemoveCommand : CliktCommand(name = "remove") {
    private val id by argument(help = "Plugin ID (e.g. dev.kuml.plugin.pdv-theme) or the JAR file name shown by `kuml plugin list`")

    override fun help(context: Context): String = "Remove an installed kUML plugin by ID or JAR file name."

    override fun run() {
        val userDir = PluginScanPath.userPluginDir
        if (!userDir.toFile().isDirectory) {
            remove(update = null)
            return
        }
        try {
            // Scan, delete and record under one lock.
            PluginInstallStore(dir = userDir).update { remove(update = this) }
        } catch (e: IOException) {
            echo("Error: ${safeMessage(e.message ?: e.javaClass.simpleName)}", err = true)
            throw ProgramResult(ExitCodes.IO_ERROR)
        }
    }

    /** @param update `null` if there is no user plugin directory, so nothing to delete or record */
    private fun remove(update: PluginInstallUpdate?) {
        val inventory = PluginInventory.scan()
        val installed = inventory.plugins + inventory.duplicates

        // The input is only compared with ids and with names of the directory listing, never used to build a path.
        val byId = installed.filter { it.manifest.id == id }
        val matches: List<File> =
            if (byId.isNotEmpty()) {
                byId.map { it.jar }
            } else {
                (installed.map { it.jar } + inventory.failures.map { it.jar }).distinct().filter { it.name == id }
            }
        if (matches.isEmpty()) {
            echo("Plugin not found: '${safe(id)}'", err = true)
            echo("Installed plugins: ${inventory.plugins.map { safe(it.manifest.id) }}", err = true)
            reportUnusableJars(inventory.failures)
            throw ProgramResult(ExitCodes.PLUGIN_NOT_FOUND)
        }

        val userDir = realPath(PluginScanPath.userPluginDir)
        val (deletable, systemWide) =
            matches.partition {
                realPath(
                    it
                        .toPath()
                        .toAbsolutePath()
                        .parent,
                ) == userDir
            }
        if (deletable.isEmpty()) {
            echo("'${safe(id)}' is installed system-wide only (\$KUML_HOME/plugins) and was not removed.", err = true)
            throw ProgramResult(ExitCodes.PLUGIN_NOT_FOUND)
        }

        // Release class loaders first (file handles on Windows)
        installed.filter { it.jar in deletable }.forEach { PluginRegistry.unload(it.manifest.id) }

        val deletedNames = mutableListOf<String>()
        var failed = false
        for (jar in deletable) {
            try {
                Files.delete(jar.toPath())
                deletedNames += jar.name
            } catch (e: IOException) {
                echo("Error: could not delete '${safe(jar.name)}' (${e.javaClass.simpleName}).", err = true)
                failed = true
            }
        }
        update?.let { forget(update = it, fileNames = deletedNames) }
        val deleted = deletedNames.joinToString(", ") { safe(it) }
        if (failed) {
            if (deletedNames.isNotEmpty()) echo("Deleted: $deleted")
            throw ProgramResult(ExitCodes.IO_ERROR)
        }
        echo("Removed: ${safe(id)} (deleted $deleted)")
        if (systemWide.isNotEmpty()) {
            echo("Note: the system-wide copy in \$KUML_HOME/plugins remains installed.")
        }
    }

    /** Removes the records of the deleted files. The JARs are gone either way, so a failure is only reported. */
    private fun forget(
        update: PluginInstallUpdate,
        fileNames: List<String>,
    ) {
        try {
            val records = update.records()
            val rest = update.without(records = records, fileNames = fileNames)
            if (rest.size != records.size) update.write(rest)
        } catch (e: IOException) {
            echo("Note: the install record was not updated: ${safeMessage(e.message.orEmpty())}", err = true)
        }
    }

    private fun realPath(path: Path): Path =
        try {
            path.toRealPath()
        } catch (e: IOException) {
            path.toAbsolutePath().normalize()
        }
}

// ── `kuml plugin adopt` ───────────────────────────────────────────────────────

internal class PluginAdoptCommand : CliktCommand(name = "adopt") {
    private val jarName by argument(name = "jar-file-name", help = "File name of a JAR in the plugin directory")

    private val system by option("--system", help = "Adopt a JAR of the system-wide directory (\$KUML_HOME/plugins)").flag()

    override fun help(context: Context): String =
        "Record a JAR that is already in a plugin directory, so that it is loaded. No plugin code is run and " +
            "the signature is NOT checked."

    override fun run() {
        val dir =
            if (system) {
                PluginScanPath.systemPluginDir ?: run {
                    echo("Error: there is no system-wide plugin directory, KUML_HOME is not set.", err = true)
                    throw ProgramResult(ExitCodes.USAGE)
                }
            } else {
                PluginScanPath.userPluginDir
            }
        // The input is only compared with names of the directory listing, never used to build a path.
        val jar =
            PluginScanPath.jarsIn(dir).firstOrNull { it.name == jarName } ?: run {
                echo("Error: there is no JAR '${safe(jarName)}' in the plugin directory.", err = true)
                throw ProgramResult(ExitCodes.PLUGIN_NOT_FOUND)
            }
        val inventory = PluginInventory.scan(dirs = listOf(dir))
        val plugin =
            (inventory.plugins + inventory.duplicates).firstOrNull { it.jar == jar } ?: run {
                val reason =
                    inventory.failures
                        .firstOrNull { it.jar == jar }
                        ?.message
                        .orEmpty()
                echo("Error: '${safe(jar.name)}' cannot be adopted: ${safeMessage(reason)}", err = true)
                throw ProgramResult(ExitCodes.PLUGIN_NOT_FOUND)
            }
        try {
            val store = PluginInstallStore(dir = dir)
            store.update { adoptLocked(store = store, jar = jar, pluginId = plugin.manifest.id) }
        } catch (e: IOException) {
            echo("Error: ${safeMessage(e.message ?: e.javaClass.simpleName)}", err = true)
            throw ProgramResult(ExitCodes.IO_ERROR)
        }
    }

    private fun PluginInstallUpdate.adoptLocked(
        store: PluginInstallStore,
        jar: File,
        pluginId: String,
    ) {
        val records = records()
        if (store.refusal(jar = jar, pluginId = pluginId) == null) {
            echo("'${safe(jar.name)}' is already recorded; nothing was changed.")
            return
        }
        if (without(records = records, fileNames = listOf(jar.name)).size != records.size) {
            echo("Note: '${safe(jar.name)}' differs from the recorded file; the record is replaced.")
        }
        val record = adopt(jar)
        echo("Adopted: ${safe(record.id)} v${safe(record.version)} (${safe(jar.name)})")
        echo("  SHA-256: ${record.sha256}")
        if (record.declaredPermissions.isNotEmpty()) {
            echo("  Declared permissions (not enforced at runtime): ${record.declaredPermissions.joinToString(", ") { safe(it) }}")
        }
        echo("WARNING: the signature was not checked; plugin code runs with your full user rights.", err = true)
    }
}

// ── `kuml plugin info` ────────────────────────────────────────────────────────

/**
 * Shows an installed plugin, with the warnings of [PluginAssessor] from its install record and the registry.
 *
 * The registry is fetched before anything is printed. Every registry state ends with exit code 0. The warnings are
 * not a safety review.
 *
 * @param client         Injected for testing; defaults to [PluginRegistryClient] with the production URL.
 * @param runtimeVersion Version of this kUML, `null` if it is not readable.
 */
internal class PluginInfoCommand(
    private val client: PluginRegistryClient = PluginRegistryClient(),
    private val runtimeVersion: PluginVersion? = PluginVersion.parseOrNull(KumlVersion.version),
) : CliktCommand(name = "info") {
    private val id by argument(help = "Plugin ID")

    override fun help(context: Context): String =
        "Show details of an installed plugin and warnings from its install record and the registry."

    override fun run() {
        val plugin = findInstalled(id = id)
        val m = plugin.manifest
        val index = fetchIndexOrNull()
        val assessment = PluginAssessor.ofInstalled(plugin = plugin, index = index, runtimeVersion = runtimeVersion)

        echo("Plugin: ${safe(m.name)}")
        echoAssessment(assessment)
        echo("  ID:           ${safe(m.id)}")
        echo("  Version:      ${safe(m.version)}")
        echo("  Plugin API:   ${apiVersionStatus(m)}")
        m.kumlVersionRange?.let { echo("  kUML range:   ${safe(it)}") }
        echo("  License:      ${safe(m.licenseSpdx)}")
        if (m.maintainer.isNotBlank()) echo("  Maintainer:   ${safe(m.maintainer)}")
        if (m.homepage.isNotBlank()) echo("  Homepage:     ${safe(m.homepage)}")
        echo("  Extensions:")
        for (ext in m.extensions) {
            echo("    [${safe(ext.category)}] ${safe(ext.id)} -> ${safe(ext.implementation)}")
        }
        if (m.permissions.isNotEmpty()) {
            echo("  Permissions:  ${m.permissions.joinToString(", ") { safe(it) }} (declared, not enforced)")
        } else {
            echo("  Permissions:  none")
        }
        val rawSig = m.signature
        val sigStatus =
            when {
                rawSig != null -> {
                    val fp =
                        PluginSignatureVerifier
                            .publicKeyFingerprint(rawSig)
                    "manifest names a key (fingerprint: ${safe(fp ?: "unknown")}), not verified here"
                }
                else -> "manifest names no key"
            }
        echo("  Signature:    $sigStatus")
        echoInstallState(plugin)

        // ── Registry stats (V3.1.12 / V3.1.14) ──────────────────────────────
        val entry = index?.find(id)
        if (entry != null) {
            echo("")
            echo("  Signing keys: ${safe(entry.keyStatusSummary())}")
            echo("  Rating:       ${PluginStatsFormat.ratingLine(rating = entry.rating, count = entry.ratingCount)}")
            echo("  Downloads:    ${PluginStatsFormat.fullDownloads(entry.downloadCount)}")
            val recent = entry.recentReviews(3)
            if (recent.isNotEmpty()) {
                echo("  Reviews:")
                for (review in recent) {
                    val starStr = PluginStatsFormat.stars(review.rating.toDouble())
                    val comment = PluginStatsFormat.truncate(comment = review.comment)
                    echo("    $starStr ${safe(review.author)} (${safe(review.date)}): ${safe(comment)}")
                }
                val extra = entry.reviews.size - recent.size
                if (extra > 0) echo("    ... $extra more")
            }
        }
    }

    private fun fetchIndexOrNull(): PluginRegistryIndex? =
        try {
            client.fetchIndex()
        } catch (e: PluginRegistryException) {
            echo("Note: registry: ${safeMessage(e.message.orEmpty())}", err = true)
            null
        }
}

private fun CliktCommand.echoAssessment(assessment: PluginAssessment) {
    echo("  Warnings:     ${warningsHeadline(assessment)}")
    for (warning in assessment.warnings) {
        // The reason of a refusal follows in the "Not loaded:" line.
        val detail =
            warning.detail
                ?.takeUnless { warning.code == PluginWarningCode.LOCAL_NOT_LOADABLE }
                ?.let { " (${safeMessage(it)})" }
                .orEmpty()
        when (warning.code.severity) {
            PluginWarningSeverity.WARNING -> echo("    ! ${warning.englishText}$detail")
            PluginWarningSeverity.NOTE -> echo("    - Note: ${warning.englishText}$detail")
        }
    }
    if (!assessment.versionRangeChecked) {
        echo("    - Not checked: kUML version range (this kUML has no readable version)")
    }
}

/** The text after `Warnings:`: how many warnings there are and how complete the check behind them is. */
internal fun warningsHeadline(assessment: PluginAssessment): String {
    val count = assessment.warnings.count { it.code.severity == PluginWarningSeverity.WARNING }
    val none = "(no local problem found)"
    return when (assessment.registry) {
        RegistryCheck.CHECKED ->
            when {
                !assessment.versionRangeChecked ->
                    if (count == 0) "none found, but not everything was checked" else "$count (incomplete: not everything was checked)"
                count == 0 -> "none found (local file and registry data; not a safety review)"
                else -> "$count"
            }
        RegistryCheck.UNAVAILABLE ->
            if (count == 0) {
                "unknown: the registry could not be loaded $none"
            } else {
                "$count (incomplete: the registry could not be loaded)"
            }
        RegistryCheck.NOT_LISTED ->
            if (count == 0) "unknown: not in the registry $none" else "$count (the plugin is not in the registry)"
        RegistryCheck.UNREADABLE ->
            if (count == 0) {
                "unknown: the registry entry could not be read $none"
            } else {
                "$count (incomplete: the registry entry could not be read)"
            }
        RegistryCheck.NOT_CHECKED ->
            if (count == 0) "unknown: the registry was not asked $none" else "$count (incomplete: the registry was not asked)"
    }
}

private fun CliktCommand.echoInstallState(plugin: InstalledPlugin) {
    val store = storeOf(plugin.jar)
    val refusal = store.refusal(jar = plugin.jar, pluginId = plugin.manifest.id)
    if (refusal != null) {
        echo("  Not loaded:   ${safeMessage(refusal.message)}")
        return
    }
    val record = store.recordOf(plugin.jar) ?: return
    val signature =
        record.signature.name
            .lowercase()
            .replace('_', '-')
    echo("  Installed:    ${record.source.name.lowercase()}, signature $signature, ${safe(record.installedAt)}")
}

private fun storeOf(jar: File): PluginInstallStore = PluginInstallStore(dir = jar.absoluteFile.parentFile.toPath())

/** The declared plugin API version and whether this kUML accepts it; a `kumlVersionRange` is shown separately. */
private fun apiVersionStatus(m: PluginManifest): String {
    val declared = m.pluginApiVersion?.let { safe(it) } ?: "none declared"
    // Without the range: this line is about the plugin API only.
    val apiOnly = m.copy(kumlVersionRange = null)
    return if (PluginCompatibility.incompatibility(manifest = apiOnly, runtimeVersion = parseRuntimeVersion()) == null) {
        "$declared (supported)"
    } else {
        "$declared (not supported, this kUML supports ${PluginCompatibility.supportedApiVersions})"
    }
}

// ── `kuml plugin permissions` ─────────────────────────────────────────────────

internal class PluginPermissionsCommand : CliktCommand(name = "permissions") {
    private val id by argument(help = "Plugin ID")

    override fun help(context: Context): String = "Show the permissions a plugin declares. They are not enforced at runtime."

    override fun run() {
        val m = findInstalled(id = id).manifest
        echo("Permissions for ${safe(m.id)} v${safe(m.version)}:\n")

        if (m.permissions.isEmpty()) {
            echo("  No permissions declared.")
            echo("  (Theme, Renderer, and Layout plugins typically need no permissions.)")
            return
        }

        echo("Declared by the plugin, not enforced: plugin code runs with your full user rights.\n")

        for (perm in m.permissions) {
            val description = PERMISSION_DESCRIPTIONS[perm] ?: safe(perm)
            val risk =
                when {
                    perm.startsWith("process.exec") -> " [HIGH RISK]"
                    perm.startsWith("network.") -> " [NETWORK]"
                    else -> ""
                }
            echo("  ${safe(perm)}$risk")
            echo("    $description")
            echo("")
        }
    }

    private companion object {
        val PERMISSION_DESCRIPTIONS =
            mapOf(
                "render.read-resources" to "Declares that it reads bundled classpath resources (themes, icons).",
                "fs.read" to "Declares that it reads source files from the input path.",
                "fs.write" to "Declares that it writes generated files to the output directory.",
                "network.http" to "Declares that it makes outbound HTTP requests.",
                "process.exec" to "Declares that it invokes external processes.",
            )
    }
}

// ── `kuml plugin reload` ──────────────────────────────────────────────────────

internal class PluginReloadCommand : CliktCommand(name = "reload") {
    override fun help(context: Context): String =
        "Load all installed plugins once and report those that cannot be loaded (runs plugin code)."

    override fun run() {
        val runtimeVersion = parseRuntimeVersion()
        val report = PluginLoader.reload(runtimeVersion = runtimeVersion)
        echo("Plugins reloaded. ${report.loaded.size} plugin(s) loaded.")
        reportUnusableJars(report.failures)
        report.conflicts.forEach { conflict ->
            val kind = conflict.kind.name.lowercase()
            echo(
                "Not registered: $kind '${safe(conflict.name)}' of plugin '${safe(conflict.pluginId)}', the name is taken.",
                err = true,
            )
        }
        // A shadowed duplicate is reported but is not a defective JAR.
        if (report.failures.any { it.reason != PluginLoadFailureReason.DUPLICATE_ID }) {
            throw ProgramResult(ExitCodes.PLUGIN_NOT_FOUND)
        }
    }
}

// ── Shared helpers ────────────────────────────────────────────────────────────

/** Makes plugin- or registry-controlled text safe for a terminal. */
internal fun safe(raw: String): String = PluginDisplayText.sanitize(raw = raw)

/** Like [safe], for messages that carry plugin- or registry-controlled parts and need more room. */
internal fun safeMessage(raw: String): String = PluginDisplayText.sanitize(raw = raw, maxLength = MAX_MESSAGE_LENGTH)

private const val MAX_MESSAGE_LENGTH = 600

/** Lists what was left out of the registry index, on stderr. */
internal fun CliktCommand.reportRegistryWarnings(warnings: List<String>) {
    warnings.forEach { echo("Warning: ${safeMessage(it)}", err = true) }
}

/** Lists the JARs that cannot be used, on stderr, by file name only. */
internal fun CliktCommand.reportUnusableJars(failures: List<PluginLoadFailure>) {
    if (failures.isEmpty()) return
    echo("Unusable plugin JARs (${failures.size}):", err = true)
    for (failure in failures) {
        echo("  ${safe(failure.jar.name)}: ${failure.message}", err = true)
    }
    echo("Remove a JAR with: kuml plugin remove <id or JAR file name>", err = true)
}

/** The installed plugin [id], read without running plugin code; exits with 40 if unknown. */
private fun CliktCommand.findInstalled(id: String): InstalledPlugin {
    val inventory = PluginInventory.scan()
    inventory.plugins.firstOrNull { it.manifest.id == id }?.let { return it }
    echo("Plugin not found: '${safe(id)}'", err = true)
    if (inventory.failures.isNotEmpty()) echo("Some JARs could not be used, see: kuml plugin list", err = true)
    throw ProgramResult(ExitCodes.PLUGIN_NOT_FOUND)
}

// parse never throws; a build without version information ("unknown") becomes 0.0.0.
internal fun parseRuntimeVersion(): PluginVersion = PluginVersion.parse(KumlVersion.version)

// ── `kuml plugin trust` ───────────────────────────────────────────────────────

internal class PluginTrustCommand : CliktCommand(name = "trust") {
    init {
        subcommands(PluginTrustAddCommand(), PluginTrustListCommand())
    }

    override fun help(context: Context): String = "Manage locally trusted plugin signing keys."

    override fun run() = Unit
}

internal class PluginTrustAddCommand(
    private val keyring: TrustedKeyring = TrustedKeyring(),
) : CliktCommand(name = "add") {
    private val keyId by argument(help = "A name for the key")
    private val publicKey by argument(help = "Base64 Ed25519 public key (X.509 DER)")
    private val plugin by option(
        "--plugin",
        help = "Plugin id or prefix pattern (e.g. dev.kuml.*) this key may sign; default: any",
    ).default("*")

    override fun help(context: Context): String = "Trust a signing key for plugin installs."

    override fun run() {
        val fingerprint =
            PluginSignatureVerifier.publicKeyFingerprint(publicKey)
                ?: run {
                    System.err.println("Error: not a valid Base64 public key.")
                    throw ProgramResult(ExitCodes.USAGE)
                }
        keyring.add(TrustedKey(keyId = keyId, publicKey = publicKey, pluginIdPattern = plugin))
        echo("Trusted key '$keyId' ($fingerprint) for plugins matching '$plugin'.")
    }
}

internal class PluginTrustListCommand(
    private val keyring: TrustedKeyring = TrustedKeyring(),
) : CliktCommand(name = "list") {
    override fun help(context: Context): String = "List locally trusted plugin signing keys."

    override fun run() {
        val keys = keyring.load()
        if (keys.isEmpty()) {
            echo("No trusted keys.")
            return
        }
        keys.forEach {
            val fp =
                PluginSignatureVerifier.publicKeyFingerprint(it.publicKey)
            echo("${it.keyId}  $fp  plugins=${it.pluginIdPattern}  added=${it.addedAt}")
        }
    }
}
