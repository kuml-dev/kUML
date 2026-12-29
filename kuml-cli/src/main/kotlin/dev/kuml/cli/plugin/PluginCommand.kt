package dev.kuml.cli.plugin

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
import com.github.ajalt.clikt.parameters.types.file
import dev.kuml.cli.ExitCodes
import dev.kuml.cli.KumlVersion
import dev.kuml.plugin.api.core.KumlVersionRange
import dev.kuml.plugin.api.core.PluginVersion
import dev.kuml.plugin.loader.error.ManifestParseException
import dev.kuml.plugin.loader.error.PluginLoadException
import dev.kuml.plugin.loader.error.VersionMismatchException
import dev.kuml.plugin.loader.loader.PluginLoadFailure
import dev.kuml.plugin.loader.loader.PluginLoadFailureReason
import dev.kuml.plugin.loader.loader.PluginLoader
import dev.kuml.plugin.loader.manifest.PluginManifest
import dev.kuml.plugin.loader.manifest.PluginManifestParser
import dev.kuml.plugin.loader.registry.PluginRegistry
import dev.kuml.plugin.loader.registry.PluginRegistryClient
import dev.kuml.plugin.loader.registry.PluginRegistryEntry
import dev.kuml.plugin.loader.registry.PluginRegistryException
import dev.kuml.plugin.loader.registry.PluginSigningKey
import dev.kuml.plugin.loader.registry.PluginStatsFormat
import dev.kuml.plugin.loader.scan.PluginInventory
import dev.kuml.plugin.loader.scan.PluginScanPath
import dev.kuml.plugin.loader.signature.PluginSignatureVerifier
import dev.kuml.plugin.loader.signature.SignaturePolicy
import dev.kuml.plugin.loader.signature.SignaturePolicyOutcome
import dev.kuml.plugin.loader.signature.TrustedKey
import dev.kuml.plugin.loader.signature.TrustedKeyring
import dev.kuml.plugin.loader.text.PluginDisplayText
import java.io.File
import java.io.IOException
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.StandardCopyOption
import java.util.zip.ZipFile

/**
 * The `kuml plugin` subcommand group.
 *
 * Sub-subcommands:
 * - `list`          — list installed plugins
 * - `search`        — search the remote registry (plugins.kuml.dev)
 * - `install`       — install a plugin from a JAR path
 * - `remove`        — remove an installed plugin
 * - `info`          — show plugin details
 * - `permissions`   — show plugin permissions
 * - `reload`        — reload all plugins from disk
 * - `init`          — scaffold a new plugin project
 * - `check-updates` — compare installed versions against registry (V3.1.11)
 * - `upgrade`       — upgrade one or all plugins to the latest registry version (V3.1.11)
 * - `trust`         — manage locally trusted plugin signing keys (S1)
 */
internal class PluginCommand : CliktCommand(name = "plugin") {
    init {
        subcommands(
            PluginListCommand(),
            PluginSearchCommand(),
            PluginInstallCommand(),
            PluginRemoveCommand(),
            PluginInfoCommand(),
            PluginPermissionsCommand(),
            PluginReloadCommand(),
            PluginInitCommand(),
            PluginCheckUpdatesCommand(),
            PluginUpgradeCommand(),
            PluginTrustCommand(),
        )
    }

    override fun help(context: Context): String = "Manage kUML plugins (install, remove, list, info)."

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
            if (inventory.failures.isEmpty()) echo("Install plugins with: kuml plugin install <path-to-plugin.jar>")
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
            if (!KumlVersionRange(m.kumlVersionRange).contains(runtimeVersion)) {
                echo("    Incompatible: requires kUML ${safe(m.kumlVersionRange)}")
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
                System.err.println("Error: Could not reach the plugin registry: ${e.message}")
                System.err.println("Check your internet connection or visit https://plugins.kuml.dev directly.")
                throw ProgramResult(ExitCodes.ONLINE_ERROR)
            }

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
            echo("  ${e.id}  v${e.version}   $starStr  ▼ $dlStr")
            echo("    Name:      ${e.name}")
            echo("    Category:  ${e.category}")
            if (e.kumlVersionRange.isNotBlank()) echo("    kUML:      ${e.kumlVersionRange}")
            if (e.maintainer.isNotBlank()) echo("    Maintainer: ${e.maintainer}")
            if (e.homepage.isNotBlank()) echo("    Homepage:  ${e.homepage}")
            echo("")
        }
        echo("Install a plugin: kuml plugin install <path-to-plugin.jar>")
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
//
// TODO (Folge-Welle): install by registry ID — `kuml plugin install dev.kuml.plugin.theme.pdv`
//   Voraussetzung: PluginRegistryEntry braucht je Release vollständige jarUrl + sigUrl + sha256.
//   Dann: fetchIndex().find(id) → HTTP-Download in Temp-Dir → bestehende Validierungs-
//   Pipeline (Manifest-Parse, Version-Check, Signaturprüfung, Copy, Load) anwenden.

internal class PluginInstallCommand(
    private val keyring: TrustedKeyring = TrustedKeyring(),
    private val copyJar: (source: File, target: File) -> Unit = { source, target -> source.copyTo(target, overwrite = true) },
) : CliktCommand(name = "install") {
    private val jarFile by argument(help = "Path to the plugin JAR file")
        .file(mustExist = true, canBeDir = false, mustBeReadable = true)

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

    override fun help(context: Context): String = "Install a kUML plugin from a JAR file. The JAR must contain a kuml-plugin.json manifest."

    override fun run() {
        val runtimeVersion = parseRuntimeVersion()

        // 1. Validate manifest before copying
        val manifestJson =
            readManifestFromJar(jarFile)
                ?: run {
                    echo("Error: '${safe(jarFile.name)}' does not contain a kuml-plugin.json manifest.", err = true)
                    throw ProgramResult(ExitCodes.PLUGIN_NOT_FOUND)
                }

        val manifest =
            try {
                PluginManifestParser.parse(manifestJson)
            } catch (e: ManifestParseException) {
                echo(
                    "Error: Invalid manifest in '${safe(jarFile.name)}': ${safe(
                        e.message
                            .orEmpty()
                            .lineSequence()
                            .first(),
                    )}",
                    err = true,
                )
                throw ProgramResult(ExitCodes.PLUGIN_NOT_FOUND)
            }

        // 2. Version compatibility check
        if (!KumlVersionRange(manifest.kumlVersionRange).contains(runtimeVersion)) {
            echo(
                "Error: Plugin '${safe(manifest.id)}' requires kUML ${safe(manifest.kumlVersionRange)} " +
                    "but this is kUML $runtimeVersion.",
                err = true,
            )
            throw ProgramResult(ExitCodes.PLUGIN_VERSION_INCOMPATIBLE)
        }

        // 3. Signature check. Trust anchors: --trusted-key and the local keyring. The key declared inside the
        //    plugin's own manifest is NOT a trust anchor (anyone can self-sign their own JAR).
        if (skipSignatureCheck) {
            echo("WARNING: signature verification skipped for '${safe(manifest.id)}'. Only do this for trusted local builds.", err = true)
        } else {
            val keys =
                buildList {
                    trustedKey?.let {
                        add(
                            PluginSigningKey(publicKey = it, keyId = "cli", validFrom = "1970-01-01"),
                        )
                    }
                    addAll(
                        try {
                            keyring.keysFor(manifest.id)
                        } catch (e: IllegalStateException) {
                            System.err.println("Error: ${e.message}")
                            throw ProgramResult(ExitCodes.PLUGIN_SIGNATURE_INVALID)
                        },
                    )
                }
            val outcome =
                SignaturePolicy.evaluate(
                    jarBytes = jarFile.readBytes(),
                    signatureBase64 =
                        PluginSignatureVerifier.readSigFile(jarFile),
                    trustedKeys = keys,
                    allowUnsigned = allowUnsigned,
                )
            when (outcome) {
                is SignaturePolicyOutcome.Rejected -> {
                    echo("Error: ${outcome.message}", err = true)
                    throw ProgramResult(ExitCodes.PLUGIN_SIGNATURE_INVALID)
                }
                is SignaturePolicyOutcome.Accepted -> echo(outcome.message)
            }
        }

        // 4. Check for existing plugin (manifests only, no plugin code runs)
        val pluginDir = PluginScanPath.userPluginDir.toFile()
        val userInventory = PluginInventory.scan(dirs = listOf(PluginScanPath.userPluginDir))
        val sameId = (userInventory.plugins + userInventory.duplicates).filter { it.manifest.id == manifest.id }
        if (!force && sameId.isNotEmpty()) {
            echo(
                "Plugin '${safe(manifest.id)}' is already installed. Use --force to replace it.",
                err = true,
            )
            throw ProgramResult(1)
        }

        // 5. Copy to user plugin dir
        pluginDir.mkdirs()
        val dest = File(pluginDir, jarFile.name)
        // Installing the file that already is the installed one: nothing to copy, and nothing to delete on failure.
        val inPlace = dest.exists() && isSameFile(first = dest, second = jarFile)
        var backup: File? = null
        if (!inPlace) {
            // The new JAR is staged next to the target and then renamed, so a failing copy never touches an installed JAR.
            var staged: File? = null
            try {
                if (!force && dest.exists()) throw FileAlreadyExistsException(dest)
                val temp = File.createTempFile(".kuml-plugin-install-", ".tmp", pluginDir)
                staged = temp
                copyJar(jarFile, temp)
                if (force && dest.isFile) {
                    val previous = File.createTempFile("kuml-plugin-backup-", ".bak")
                    backup = previous
                    dest.copyTo(previous, overwrite = true)
                }
                if (force) {
                    Files.move(temp.toPath(), dest.toPath(), StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING)
                } else {
                    Files.move(temp.toPath(), dest.toPath())
                }
            } catch (e: IOException) {
                staged?.delete()
                backup?.delete()
                echo("Error copying plugin: ${safe(e.message.orEmpty())}", err = true)
                throw ProgramResult(ExitCodes.IO_ERROR)
            }
        }

        // 6. Load immediately; on any failure the previous state of the plugin directory is restored
        var loaded = false
        try {
            PluginLoader.loadJar(jar = dest, runtimeVersion = runtimeVersion)
            loaded = true
        } catch (e: VersionMismatchException) {
            echo("Version mismatch: ${safe(e.message.orEmpty())}", err = true)
            throw ProgramResult(ExitCodes.PLUGIN_VERSION_INCOMPATIBLE)
        } catch (e: ManifestParseException) {
            echo("Failed to load plugin: ${safe(e.message.orEmpty())}", err = true)
            throw ProgramResult(ExitCodes.PLUGIN_NOT_FOUND)
        } catch (e: PluginLoadException) {
            echo("Failed to load plugin: ${safe(raw = e.message.orEmpty())}", err = true)
            throw ProgramResult(ExitCodes.PLUGIN_NOT_FOUND)
        } finally {
            if (!loaded && !inPlace) {
                dest.delete()
                backup?.let { previous ->
                    runCatching { previous.copyTo(dest, overwrite = true) }
                        .onFailure { echo("WARNING: could not restore the previous '${safe(dest.name)}'.", err = true) }
                        .onSuccess { previous.delete() }
                }
            } else {
                backup?.delete()
            }
        }

        // 7. --force: remove the other JARs of the same id, only after the new one loaded
        if (force) {
            for (old in sameId) {
                if (!old.jar.exists() || isSameFile(first = old.jar, second = dest)) continue
                try {
                    Files.delete(old.jar.toPath())
                    echo("Removed previous JAR: ${safe(old.jar.name)}")
                } catch (e: IOException) {
                    echo("WARNING: could not delete the previous JAR '${safe(old.jar.name)}'.", err = true)
                }
            }
        }

        echo("Installed: ${safe(manifest.name)} v${safe(manifest.version)} (${safe(manifest.id)})")
        if (manifest.permissions.isNotEmpty()) {
            echo("  Declared permissions (not enforced at runtime): ${manifest.permissions.joinToString(", ") { safe(it) }}")
        }
    }

    private fun isSameFile(
        first: File,
        second: File,
    ): Boolean = runCatching { Files.isSameFile(first.toPath(), second.toPath()) }.getOrDefault(false)
}

// ── `kuml plugin remove` ──────────────────────────────────────────────────────

internal class PluginRemoveCommand : CliktCommand(name = "remove") {
    private val id by argument(help = "Plugin ID (e.g. dev.kuml.plugin.pdv-theme) or the JAR file name shown by `kuml plugin list`")

    override fun help(context: Context): String = "Remove an installed kUML plugin by ID or JAR file name."

    override fun run() {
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

        val deleted = mutableListOf<String>()
        var failed = false
        for (jar in deletable) {
            try {
                Files.delete(jar.toPath())
                deleted += safe(jar.name)
            } catch (e: IOException) {
                echo("Error: could not delete '${safe(jar.name)}' (${e.javaClass.simpleName}).", err = true)
                failed = true
            }
        }
        if (failed) {
            if (deleted.isNotEmpty()) echo("Deleted: ${deleted.joinToString(", ")}")
            throw ProgramResult(ExitCodes.IO_ERROR)
        }
        echo("Removed: ${safe(id)} (deleted ${deleted.joinToString(", ")})")
        if (systemWide.isNotEmpty()) {
            echo("Note: the system-wide copy in \$KUML_HOME/plugins remains installed.")
        }
    }

    private fun realPath(path: Path): Path =
        try {
            path.toRealPath()
        } catch (e: IOException) {
            path.toAbsolutePath().normalize()
        }
}

// ── `kuml plugin info` ────────────────────────────────────────────────────────

/**
 * Shows local manifest details for an installed plugin, and — on a best-effort
 * basis — overlays rating/download/review data fetched from the remote registry.
 *
 * Registry lookup failures are silently swallowed so that `info` continues to
 * work without network access.
 *
 * @param client Injected for testing; defaults to [PluginRegistryClient] with the production URL.
 */
internal class PluginInfoCommand(
    private val client: PluginRegistryClient = PluginRegistryClient(),
) : CliktCommand(name = "info") {
    private val id by argument(help = "Plugin ID")

    override fun help(context: Context): String = "Show details of an installed plugin."

    override fun run() {
        val m = findInstalledManifest(id = id)

        echo("Plugin: ${safe(m.name)}")
        echo("  ID:           ${safe(m.id)}")
        echo("  Version:      ${safe(m.version)}")
        echo("  kUML range:   ${safe(m.kumlVersionRange)}")
        echo("  License:      ${safe(m.licenseSpdx)}")
        if (m.maintainer.isNotBlank()) echo("  Maintainer:   ${safe(m.maintainer)}")
        if (m.homepage.isNotBlank()) echo("  Homepage:     ${safe(m.homepage)}")
        echo("  Extensions:")
        for (ext in m.extensions) {
            echo("    [${safe(ext.category)}] ${safe(ext.id)} -> ${safe(ext.implementation)}")
        }
        if (m.permissions.isNotEmpty()) {
            echo("  Permissions:  ${m.permissions.joinToString(", ") { safe(it) }}")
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
                    "signed (fingerprint: ${safe(fp ?: "unknown")})"
                }
                else -> "unsigned"
            }
        echo("  Signature:    $sigStatus")

        // ── Best-effort registry stats (V3.1.12 / V3.1.14) ──────────────────
        val entry = runCatching { client.fetchIndex().find(id) }.getOrNull()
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
}

// ── `kuml plugin permissions` ─────────────────────────────────────────────────

internal class PluginPermissionsCommand : CliktCommand(name = "permissions") {
    private val id by argument(help = "Plugin ID")

    override fun help(context: Context): String =
        "Show permissions declared by a plugin. Codegen/Reverse plugins require explicit permissions for file system access."

    override fun run() {
        val m = findInstalledManifest(id = id)
        echo("Permissions for ${safe(m.id)} v${safe(m.version)}:\n")

        if (m.permissions.isEmpty()) {
            echo("  No permissions declared.")
            echo("  (Theme, Renderer, and Layout plugins typically need no permissions.)")
            return
        }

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
                "render.read-resources" to "May read bundled classpath resources (themes, icons).",
                "fs.read" to "May read source files from the declared input path.",
                "fs.write" to "May write generated files to the declared output directory.",
                "network.http" to "May make outbound HTTP requests to declared host patterns.",
                "process.exec" to "May invoke external processes. Requires explicit user confirmation.",
            )
    }
}

// ── `kuml plugin reload` ──────────────────────────────────────────────────────

internal class PluginReloadCommand : CliktCommand(name = "reload") {
    override fun help(context: Context): String = "Reload all plugins from disk (development workflow)."

    override fun run() {
        val runtimeVersion = parseRuntimeVersion()
        val report = PluginLoader.reload(runtimeVersion = runtimeVersion)
        echo("Plugins reloaded. ${report.loaded.size} plugin(s) loaded.")
        reportUnusableJars(report.failures)
        // A shadowed duplicate is reported but is not a defective JAR.
        if (report.failures.any { it.reason != PluginLoadFailureReason.DUPLICATE_ID }) {
            throw ProgramResult(ExitCodes.PLUGIN_NOT_FOUND)
        }
    }
}

// ── Shared helpers ────────────────────────────────────────────────────────────

internal const val MANIFEST_ENTRY = "kuml-plugin.json"

internal fun readManifestFromJar(jar: File): String? =
    runCatching {
        ZipFile(jar).use { zip ->
            zip.getEntry(MANIFEST_ENTRY)?.let { entry ->
                zip.getInputStream(entry).bufferedReader().readText()
            }
        }
    }.getOrNull()

/** Makes plugin- or registry-controlled text safe for a terminal. */
internal fun safe(raw: String): String = PluginDisplayText.sanitize(raw = raw)

/** Like [safe], for messages that carry plugin- or registry-controlled parts and need more room. */
internal fun safeMessage(raw: String): String = PluginDisplayText.sanitize(raw = raw, maxLength = MAX_MESSAGE_LENGTH)

private const val MAX_MESSAGE_LENGTH = 600

/** Lists the JARs that cannot be used, on stderr, by file name only. */
internal fun CliktCommand.reportUnusableJars(failures: List<PluginLoadFailure>) {
    if (failures.isEmpty()) return
    echo("Unusable plugin JARs (${failures.size}):", err = true)
    for (failure in failures) {
        echo("  ${safe(failure.jar.name)}: ${failure.message}", err = true)
    }
    echo("Remove a JAR with: kuml plugin remove <id or JAR file name>", err = true)
}

/** Manifest of the installed plugin [id], read without running plugin code; exits with 40 if unknown. */
private fun CliktCommand.findInstalledManifest(id: String): PluginManifest {
    val inventory = PluginInventory.scan()
    inventory.plugins.firstOrNull { it.manifest.id == id }?.let { return it.manifest }
    echo("Plugin not found: '${safe(id)}'", err = true)
    if (inventory.failures.isNotEmpty()) echo("Some JARs could not be used, see: kuml plugin list", err = true)
    throw ProgramResult(ExitCodes.PLUGIN_NOT_FOUND)
}

internal fun parseRuntimeVersion(): PluginVersion =
    runCatching { PluginVersion.parse(KumlVersion.version) }
        .getOrDefault(PluginVersion(major = 0, minor = 12, patch = 0))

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
