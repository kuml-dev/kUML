package dev.kuml.cli.plugin

import com.github.ajalt.clikt.core.CliktCommand
import com.github.ajalt.clikt.core.Context
import com.github.ajalt.clikt.core.ProgramResult
import com.github.ajalt.clikt.parameters.arguments.argument
import com.github.ajalt.clikt.parameters.arguments.optional
import com.github.ajalt.clikt.parameters.options.flag
import com.github.ajalt.clikt.parameters.options.option
import dev.kuml.cli.ExitCodes
import dev.kuml.plugin.api.core.KumlVersionRange
import dev.kuml.plugin.api.core.PluginVersion
import dev.kuml.plugin.loader.error.ManifestParseException
import dev.kuml.plugin.loader.error.PluginLoadException
import dev.kuml.plugin.loader.error.VersionMismatchException
import dev.kuml.plugin.loader.loader.PluginLoader
import dev.kuml.plugin.loader.manifest.PluginManifest
import dev.kuml.plugin.loader.manifest.PluginManifestParser
import dev.kuml.plugin.loader.registry.DownloadedPlugin
import dev.kuml.plugin.loader.registry.PluginDownloader
import dev.kuml.plugin.loader.registry.PluginRegistry
import dev.kuml.plugin.loader.registry.PluginRegistryException
import dev.kuml.plugin.loader.registry.PluginSigningKey
import dev.kuml.plugin.loader.registry.PluginUpdateInfo
import dev.kuml.plugin.loader.registry.UpdateCheckResult
import dev.kuml.plugin.loader.registry.UpdateCheckService
import dev.kuml.plugin.loader.scan.PluginInventory
import dev.kuml.plugin.loader.scan.PluginScanPath
import dev.kuml.plugin.loader.signature.SignaturePolicy
import dev.kuml.plugin.loader.signature.SignaturePolicyOutcome
import java.io.File
import java.io.IOException

/**
 * `kuml plugin upgrade [id] [--all]` — upgrade installed plugins to the latest registry version.
 *
 * Downloads the new JAR from the registry `downloads` URL, verifies the Ed25519 signature
 * (using the registry's `signaturePublicKey` as the trust anchor), checks for new permissions,
 * unloads the old plugin, replaces the JAR, and loads the new version.
 *
 * New permissions gate: if the new version declares permissions not present in the old version,
 * the user is prompted to confirm (unless `--yes` is passed).
 */
internal class PluginUpgradeCommand(
    private val serviceFactory: () -> UpdateCheckService = { UpdateCheckService(installedProvider = ::installedFromManifests) },
    private val downloaderFactory: () -> PluginDownloader = { PluginDownloader() },
) : CliktCommand(name = "upgrade") {
    private val id by argument(help = "Plugin ID to upgrade. Omit together with --all to upgrade all.").optional()

    private val all by option("--all", help = "Upgrade every installed plugin that has an update.").flag()

    private val skipSignatureCheck by option(
        "--skip-signature-check",
        help = "Skip Ed25519 signature verification (unsafe; use only for local development).",
    ).flag(default = false)

    private val allowUnsigned by option(
        "--allow-unsigned",
        help = "Upgrade even if the new version is unsigned or no signing key is listed (an INVALID signature is still refused).",
    ).flag(default = false)

    private val assumeYes by option(
        "--yes",
        "-y",
        help = "Auto-confirm new permissions without prompting.",
    ).flag(default = false)

    private val force by option(
        "--force",
        help = "Replace the JAR even if the registry reports the same version.",
    ).flag(default = false)

    override fun help(context: Context): String =
        "Upgrade installed plugins to the latest version from the registry. " +
            "Exits with code 45 (PLUGIN_UPGRADE_FAILED) when --all is used and at least one plugin fails to upgrade."

    override fun run() {
        if (id == null && !all) {
            System.err.println("Error: Provide a plugin ID or pass --all to upgrade all plugins.")
            throw ProgramResult(ExitCodes.USAGE)
        }
        if (id != null && all) {
            System.err.println("Error: Cannot use both a plugin ID and --all at the same time.")
            throw ProgramResult(ExitCodes.USAGE)
        }

        reportUnusableJars(PluginInventory.scan().failures)
        val result = serviceFactory().check()

        if (!result.registryReachable) {
            System.err.println("Error: Could not reach the plugin registry: ${safeMessage(result.error.orEmpty())}")
            System.err.println("Check your internet connection or visit https://plugins.kuml.dev directly.")
            throw ProgramResult(ExitCodes.ONLINE_ERROR)
        }

        val targets = resolveTargets(result)
        if (targets.isEmpty()) {
            echo("All specified plugins are already up-to-date.")
            return
        }

        val runtimeVersion = parseRuntimeVersion()
        val downloader = downloaderFactory()
        var upgraded = 0
        var failed = 0

        for (info in targets) {
            try {
                upgradeOne(info = info, downloader = downloader, runtimeVersion = runtimeVersion)
                upgraded++
            } catch (e: PluginUpgradeException) {
                System.err.println(
                    "Failed to upgrade ${safe(info.id)}: ${safeMessage(e.message.orEmpty())}",
                )
                failed++
            }
        }

        echo("")
        echo("Upgrade complete: $upgraded upgraded${if (failed > 0) ", $failed failed" else ""}.")
        if (failed > 0) throw ProgramResult(ExitCodes.PLUGIN_UPGRADE_FAILED)
    }

    private fun resolveTargets(result: UpdateCheckResult): List<PluginUpdateInfo> {
        if (all) {
            return result.plugins.filter { it.updateAvailable }
        }

        val pluginId = id!!
        val info = result.plugins.firstOrNull { it.id == pluginId }

        if (info == null) {
            // Not installed at all
            System.err.println("Plugin not installed: '${safe(pluginId)}'")
            System.err.println("Install it first with: kuml plugin install <path-to-plugin.jar>")
            throw ProgramResult(ExitCodes.PLUGIN_NOT_FOUND)
        }

        if (info.latest == null) {
            System.err.println("Plugin '${safe(pluginId)}' is not found in the registry.")
            throw ProgramResult(ExitCodes.PLUGIN_NOT_FOUND)
        }

        if (!info.updateAvailable && !force) {
            echo("Plugin '${safe(pluginId)}' is already up-to-date (v${safe(info.installed.toString())}).")
            return emptyList()
        }

        return listOf(info)
    }

    private fun upgradeOne(
        info: PluginUpdateInfo,
        downloader: PluginDownloader,
        runtimeVersion: PluginVersion,
    ) {
        val entry = info.registryEntry ?: throw PluginUpgradeException(message = "No registry entry for ${info.id}")

        echo("Upgrading ${safe(info.id)}: v${safe(info.installed.toString())} → v${safe(info.latest.toString())} …")

        // 1. Download JAR (and optional .sig)
        val downloaded: DownloadedPlugin =
            try {
                downloader.download(downloadsUrl = entry.downloads, expectedSha256 = entry.sha256)
            } catch (e: PluginRegistryException) {
                throw PluginUpgradeException(message = "Download failed: ${e.message}", cause = e)
            }

        try {
            // 2. Parse new manifest
            val newManifestJson =
                readManifestFromJar(downloaded.jar.toFile())
                    ?: throw PluginUpgradeException(message = "Downloaded JAR has no kuml-plugin.json manifest")

            val newManifest: PluginManifest =
                try {
                    PluginManifestParser.parse(newManifestJson)
                } catch (e: ManifestParseException) {
                    throw PluginUpgradeException(message = "Invalid manifest in downloaded JAR: ${e.message}", cause = e)
                }

            // 2b. The downloaded JAR must declare the plugin id being upgraded
            if (newManifest.id != info.id) {
                throw PluginUpgradeException(
                    message = "Downloaded JAR declares plugin id '${newManifest.id}' but '${info.id}' is being upgraded",
                )
            }

            // 3. Version compatibility check
            if (!KumlVersionRange(newManifest.kumlVersionRange).contains(runtimeVersion)) {
                throw PluginUpgradeException(
                    message =
                        "New version ${newManifest.version} of '${info.id}' requires " +
                            "kUML ${newManifest.kumlVersionRange} but this is kUML $runtimeVersion",
                )
            }

            // 4. Signature check
            if (skipSignatureCheck) {
                echo(
                    "WARNING: Signature verification skipped for '${safe(info.id)}'. " +
                        "Only do this for trusted local/development builds.",
                    err = true,
                )
            } else {
                verifySignature(downloaded = downloaded, manifest = newManifest, signingKeys = entry.signingKeys)
            }

            // 5. New-permission consent gate
            // An unknown old state counts as "no permissions", so the user is rather asked too often.
            val oldPermissions =
                PluginInventory
                    .scan()
                    .plugins
                    .firstOrNull { it.manifest.id == info.id }
                    ?.manifest
                    ?.permissions
                    ?: PluginRegistry.get(info.id)?.manifest?.permissions
                    ?: emptyList()
            val newPermissions = newManifest.permissions - oldPermissions.toSet()
            if (newPermissions.isNotEmpty() && !assumeYes) {
                echo("")
                echo("  Plugin '${safe(info.id)}' v${safe(newManifest.version)} requests NEW permissions:")
                newPermissions.forEach { echo("    + ${safe(it)}") }
                echo("")
                if (!promptYesNo("Grant new permissions and continue upgrade? [y/N] ")) {
                    echo("Upgrade of '${safe(info.id)}' aborted (new permissions declined).")
                    return
                }
            }

            // 6. Unload old plugin (releases file handle on Windows)
            PluginRegistry.unload(info.id)

            // 7. Remove old JAR(s) from user plugin dir
            val pluginDir = PluginScanPath.userPluginDir.toFile()
            val userInventory = PluginInventory.scan(dirs = listOf(PluginScanPath.userPluginDir))
            val oldJars =
                (userInventory.plugins + userInventory.duplicates)
                    .filter { it.manifest.id == info.id }
                    .map { it.jar }
            for (jar in oldJars) jar.delete()

            // 8. Copy new JAR into user plugin dir
            pluginDir.mkdirs()
            val destName = downloaded.jar.fileName.toString()
            val dest = File(pluginDir, destName)
            try {
                downloaded.jar.toFile().copyTo(dest, overwrite = true)
            } catch (e: IOException) {
                throw PluginUpgradeException(message = "Failed to copy new JAR: ${e.message}", cause = e)
            }

            // 9. Load new version
            try {
                PluginLoader.loadJar(jar = dest, runtimeVersion = runtimeVersion)
            } catch (e: VersionMismatchException) {
                dest.delete()
                throw PluginUpgradeException(message = "Version mismatch after copy: ${e.message}", cause = e)
            } catch (e: ManifestParseException) {
                dest.delete()
                throw PluginUpgradeException(message = "Failed to load new plugin: ${e.message}", cause = e)
            } catch (e: PluginLoadException) {
                dest.delete()
                throw PluginUpgradeException(message = "Failed to load new plugin: ${e.message}", cause = e)
            }

            echo("  Upgraded to v${safe(newManifest.version)} (${safe(info.id)})")
            if (newManifest.permissions.isNotEmpty()) {
                echo("  Permissions: ${newManifest.permissions.joinToString(", ") { safe(it) }}")
            }
        } finally {
            // Temp-file hygiene — delete downloaded JAR on failure paths
            runCatching { downloaded.jar.toFile().delete() }
            runCatching {
                downloaded.jar.parent
                    ?.toFile()
                    ?.delete()
            }
        }
    }

    private fun verifySignature(
        downloaded: DownloadedPlugin,
        manifest: PluginManifest,
        signingKeys: List<PluginSigningKey>,
    ) {
        // For registry-download upgrades the trust anchor MUST be the registry's signingKeys list.
        // The manifest's self-declared key would let anyone supply their own key and a matching .sig.
        if (!downloaded.sha256Verified) {
            echo("  Note: the registry lists no SHA-256 for '${safe(manifest.id)}'; integrity is covered by the signature only.")
        }
        when (
            val outcome =
                SignaturePolicy.evaluate(
                    jarBytes = downloaded.jar.toFile().readBytes(),
                    signatureBase64 = downloaded.sig,
                    trustedKeys = signingKeys,
                    allowUnsigned = allowUnsigned,
                )
        ) {
            is SignaturePolicyOutcome.Rejected ->
                throw PluginUpgradeException(message = "'${manifest.id}': ${outcome.message}")
            is SignaturePolicyOutcome.Accepted -> echo("  ${safeMessage(outcome.message)}")
        }
    }

    private fun promptYesNo(prompt: String): Boolean {
        print(prompt)
        val answer = readlnOrNull()?.trim()?.lowercase() ?: ""
        return answer == "y" || answer == "yes"
    }
}

/** Internal exception for upgrade failure paths — caught and reported per-plugin. */
private class PluginUpgradeException(
    message: String,
    cause: Throwable? = null,
) : RuntimeException(message, cause)
