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
import dev.kuml.plugin.api.core.PluginVersion
import dev.kuml.plugin.loader.error.ManifestParseException
import dev.kuml.plugin.loader.error.PluginLoadException
import dev.kuml.plugin.loader.error.VersionMismatchException
import dev.kuml.plugin.loader.loader.PluginLoader
import dev.kuml.plugin.loader.manifest.PluginManifestParser
import dev.kuml.plugin.loader.registry.PluginRegistry
import dev.kuml.plugin.loader.registry.PluginRegistryClient
import dev.kuml.plugin.loader.registry.PluginRegistryEntry
import dev.kuml.plugin.loader.registry.PluginRegistryException
import dev.kuml.plugin.loader.registry.PluginSigningKey
import dev.kuml.plugin.loader.registry.PluginStatsFormat
import dev.kuml.plugin.loader.scan.PluginScanPath
import dev.kuml.plugin.loader.signature.PluginSignatureVerifier
import dev.kuml.plugin.loader.signature.SignaturePolicy
import dev.kuml.plugin.loader.signature.SignaturePolicyOutcome
import dev.kuml.plugin.loader.signature.TrustedKey
import dev.kuml.plugin.loader.signature.TrustedKeyring
import java.io.File
import java.io.IOException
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
        ensureLoaded()
        val plugins = PluginRegistry.all()
        if (plugins.isEmpty()) {
            echo("No plugins installed.")
            echo("Install plugins with: kuml plugin install <path-to-plugin.jar>")
            return
        }
        echo("Installed plugins (${plugins.size}):\n")
        for (p in plugins) {
            val m = p.manifest
            echo("  ${m.id}  v${m.version}")
            echo("    Name:        ${m.name}")
            echo("    Categories:  ${m.extensions.map { it.category }.distinct().joinToString(", ")}")
            if (m.maintainer.isNotBlank()) echo("    Maintainer:  ${m.maintainer}")
            echo("")
        }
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
                    System.err.println("Error: '${jarFile.name}' does not contain a kuml-plugin.json manifest.")
                    throw ProgramResult(ExitCodes.PLUGIN_NOT_FOUND)
                }

        val manifest =
            try {
                PluginManifestParser.parse(manifestJson)
            } catch (e: ManifestParseException) {
                System.err.println("Error: Invalid manifest in '${jarFile.name}': ${e.message}")
                throw ProgramResult(ExitCodes.PLUGIN_NOT_FOUND)
            }

        // 2. Version compatibility check
        if (!dev.kuml.plugin.api.core
                .KumlVersionRange(manifest.kumlVersionRange)
                .contains(runtimeVersion)
        ) {
            System.err.println(
                "Error: Plugin '${manifest.id}' requires kUML ${manifest.kumlVersionRange} " +
                    "but this is kUML $runtimeVersion.",
            )
            throw ProgramResult(ExitCodes.PLUGIN_VERSION_INCOMPATIBLE)
        }

        // 3. Signature check. Trust anchors: --trusted-key and the local keyring. The key declared inside the
        //    plugin's own manifest is NOT a trust anchor (anyone can self-sign their own JAR).
        if (skipSignatureCheck) {
            System.err.println("WARNING: signature verification skipped for '${manifest.id}'. Only do this for trusted local builds.")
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

        // 4. Check for existing plugin
        if (!force && PluginRegistry.get(manifest.id) != null) {
            System.err.println(
                "Plugin '${manifest.id}' is already installed. Use --force to replace it.",
            )
            throw ProgramResult(1)
        }

        // 5. Copy to user plugin dir
        val pluginDir = PluginScanPath.userPluginDir.toFile()
        pluginDir.mkdirs()
        val dest = File(pluginDir, jarFile.name)
        try {
            jarFile.copyTo(dest, overwrite = force)
        } catch (e: IOException) {
            System.err.println("Error copying plugin: ${e.message}")
            throw ProgramResult(ExitCodes.IO_ERROR)
        }

        // 6. Load immediately
        try {
            PluginLoader.loadJar(jar = dest, runtimeVersion = runtimeVersion)
        } catch (e: VersionMismatchException) {
            dest.delete()
            System.err.println("Version mismatch: ${e.message}")
            throw ProgramResult(ExitCodes.PLUGIN_VERSION_INCOMPATIBLE)
        } catch (e: PluginLoadException) {
            dest.delete()
            System.err.println("Failed to load plugin: ${e.message}")
            throw ProgramResult(ExitCodes.PLUGIN_NOT_FOUND)
        }

        echo("Installed: ${manifest.name} v${manifest.version} (${manifest.id})")
        if (manifest.permissions.isNotEmpty()) {
            echo("  Declared permissions (not enforced at runtime): ${manifest.permissions.joinToString(", ")}")
        }
    }
}

// ── `kuml plugin remove` ──────────────────────────────────────────────────────

internal class PluginRemoveCommand : CliktCommand(name = "remove") {
    private val id by argument(help = "Plugin ID to remove (e.g. dev.kuml.plugin.pdv-theme)")

    override fun help(context: Context): String = "Remove an installed kUML plugin."

    override fun run() {
        ensureLoaded()
        PluginRegistry.get(id)
            ?: run {
                System.err.println("Plugin not found: '$id'")
                System.err.println("Installed plugins: ${PluginRegistry.all().map { it.manifest.id }}")
                throw ProgramResult(ExitCodes.PLUGIN_NOT_FOUND)
            }

        // Remove JAR from disk
        val pluginDir = PluginScanPath.userPluginDir.toFile()
        val candidates =
            pluginDir
                .listFiles { f -> f.extension == "jar" }
                ?.filter { jar -> manifestIdMatches(jar = jar, targetId = id) }
                ?: emptyList()

        for (jar in candidates) {
            jar.delete()
        }

        PluginRegistry.unload(id)
        echo("Removed: $id")
    }

    private fun manifestIdMatches(
        jar: File,
        targetId: String,
    ): Boolean =
        runCatching {
            val json = readManifestFromJar(jar) ?: return false
            PluginManifestParser.parse(json).id == targetId
        }.getOrDefault(false)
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
        ensureLoaded()
        val loaded =
            PluginRegistry.get(id)
                ?: run {
                    System.err.println("Plugin not found: '$id'")
                    throw ProgramResult(ExitCodes.PLUGIN_NOT_FOUND)
                }

        val m = loaded.manifest
        echo("Plugin: ${m.name}")
        echo("  ID:           ${m.id}")
        echo("  Version:      ${m.version}")
        echo("  kUML range:   ${m.kumlVersionRange}")
        echo("  License:      ${m.licenseSpdx}")
        if (m.maintainer.isNotBlank()) echo("  Maintainer:   ${m.maintainer}")
        if (m.homepage.isNotBlank()) echo("  Homepage:     ${m.homepage}")
        echo("  Extensions:")
        for (ext in m.extensions) {
            echo("    [${ext.category}] ${ext.id} -> ${ext.implementation}")
        }
        if (m.permissions.isNotEmpty()) {
            echo("  Permissions:  ${m.permissions.joinToString(", ")}")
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
                    "signed (fingerprint: ${fp ?: "unknown"})"
                }
                else -> "unsigned"
            }
        echo("  Signature:    $sigStatus")

        // ── Best-effort registry stats (V3.1.12 / V3.1.14) ──────────────────
        val entry = runCatching { client.fetchIndex().find(id) }.getOrNull()
        if (entry != null) {
            echo("")
            echo("  Signing keys: ${entry.keyStatusSummary()}")
            echo("  Rating:       ${PluginStatsFormat.ratingLine(rating = entry.rating, count = entry.ratingCount)}")
            echo("  Downloads:    ${PluginStatsFormat.fullDownloads(entry.downloadCount)}")
            val recent = entry.recentReviews(3)
            if (recent.isNotEmpty()) {
                echo("  Reviews:")
                for (review in recent) {
                    val starStr = PluginStatsFormat.stars(review.rating.toDouble())
                    val comment = PluginStatsFormat.truncate(comment = review.comment)
                    echo("    $starStr ${review.author} (${review.date}): $comment")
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
        ensureLoaded()
        val loaded =
            PluginRegistry.get(id)
                ?: run {
                    System.err.println("Plugin not found: '$id'")
                    throw ProgramResult(ExitCodes.PLUGIN_NOT_FOUND)
                }

        val m = loaded.manifest
        echo("Permissions for ${m.id} v${m.version}:\n")

        if (m.permissions.isEmpty()) {
            echo("  No permissions declared.")
            echo("  (Theme, Renderer, and Layout plugins typically need no permissions.)")
            return
        }

        for (perm in m.permissions) {
            val description = PERMISSION_DESCRIPTIONS[perm] ?: perm
            val risk =
                when {
                    perm.startsWith("process.exec") -> " [HIGH RISK]"
                    perm.startsWith("network.") -> " [NETWORK]"
                    else -> ""
                }
            echo("  $perm$risk")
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
        PluginLoader.reload(runtimeVersion = runtimeVersion)
        val count = PluginRegistry.all().size
        echo("Plugins reloaded. $count plugin(s) loaded.")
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

internal fun ensureLoaded() {
    if (PluginRegistry.all().isEmpty()) {
        PluginLoader.load(runtimeVersion = parseRuntimeVersion())
    }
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
