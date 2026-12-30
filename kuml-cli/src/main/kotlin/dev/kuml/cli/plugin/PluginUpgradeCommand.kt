package dev.kuml.cli.plugin

import com.github.ajalt.clikt.core.CliktCommand
import com.github.ajalt.clikt.core.Context
import com.github.ajalt.clikt.core.ProgramResult
import com.github.ajalt.clikt.parameters.arguments.argument
import com.github.ajalt.clikt.parameters.arguments.optional
import com.github.ajalt.clikt.parameters.options.flag
import com.github.ajalt.clikt.parameters.options.option
import dev.kuml.cli.ExitCodes
import dev.kuml.plugin.loader.install.PluginInstallSource
import dev.kuml.plugin.loader.install.PluginInstallStore
import dev.kuml.plugin.loader.manifest.PluginManifest
import dev.kuml.plugin.loader.registry.PluginDownloader
import dev.kuml.plugin.loader.registry.PluginReleaseChoice
import dev.kuml.plugin.loader.registry.PluginReleaseSelection
import dev.kuml.plugin.loader.registry.PluginUpdateInfo
import dev.kuml.plugin.loader.registry.PluginUpdateState
import dev.kuml.plugin.loader.registry.UpdateCheckResult
import dev.kuml.plugin.loader.registry.UpdateCheckService
import dev.kuml.plugin.loader.scan.PluginInventory
import java.net.URI
import java.net.URISyntaxException

/**
 * `kuml plugin upgrade [id] [--all]` — upgrade installed plugins to the latest registry version.
 *
 * Downloads the newest compatible release of the registry entry, checks it against the index (size, SHA-256,
 * manifest), verifies the Ed25519 signature (using the registry's `signingKeys` as the only
 * trust anchors), asks about new permissions and then replaces the old JAR through [PluginInstaller], which
 * keeps the working plugin if anything fails.
 *
 * New permissions gate: if the new version declares permissions not present in the old version,
 * the user is prompted to confirm (unless `--yes` is passed).
 */
internal class PluginUpgradeCommand(
    private val serviceFactory: () -> UpdateCheckService = ::installedPluginUpdates,
    private val downloaderFactory: () -> PluginDownloader = { PluginDownloader() },
    private val installer: PluginInstaller = PluginInstaller(),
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
        reportRegistryWarnings(result.warnings)

        if (!result.registryReachable) {
            System.err.println("Error: Could not reach the plugin registry: ${safeMessage(result.error.orEmpty())}")
            System.err.println("Check your internet connection or visit https://plugins.kuml.dev directly.")
            throw ProgramResult(ExitCodes.ONLINE_ERROR)
        }

        val targets = resolveTargets(result)
        if (targets.isEmpty()) {
            val allCurrent = id != null || result.plugins.all { it.status == PluginUpdateState.UP_TO_DATE }
            echo(if (allCurrent) "All specified plugins are already up-to-date." else "No updates available.")
            return
        }

        val source = RegistryPluginSource(downloader = downloaderFactory(), installer = installer)
        var upgraded = 0
        var declined = 0
        var failed = 0

        for (info in targets) {
            try {
                if (upgradeOne(info = info, source = source)) upgraded++ else declined++
            } catch (e: PluginInstallException) {
                System.err.println(
                    "Failed to upgrade ${safe(info.id)}: ${safeMessage(e.message.orEmpty())}",
                )
                failed++
            }
        }

        echo("")
        val declinedText = if (declined > 0) ", $declined declined" else ""
        val failedText = if (failed > 0) ", $failed failed" else ""
        echo("Upgrade complete: $upgraded upgraded$declinedText$failedText.")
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
            System.err.println("Install it first with: kuml plugin install <path-to-plugin.jar> or <id>[@version]")
            throw ProgramResult(ExitCodes.PLUGIN_NOT_FOUND)
        }

        val latest = info.latest ?: throw nothingToInstall(info)

        // Never a downgrade, also not with --force.
        if (latest < info.installed || (!info.updateAvailable && !force)) {
            echo("Plugin '${safe(pluginId)}' is already up-to-date (v${safe(info.installed.toString())}).")
            return emptyList()
        }

        return listOf(info)
    }

    private fun nothingToInstall(info: PluginUpdateInfo): ProgramResult {
        val shown = safe(info.id)
        val entry = info.registryEntry
        if (entry == null) {
            System.err.println("Plugin '$shown' is not found in the registry.")
            return ProgramResult(ExitCodes.PLUGIN_NOT_FOUND)
        }
        if (info.status == PluginUpdateState.NO_RELEASE) {
            System.err.println("Plugin '$shown' has no installable release in the registry.")
            return ProgramResult(ExitCodes.PLUGIN_NOT_FOUND)
        }
        val choice = PluginReleaseSelection.choose(entry = entry, runtimeVersion = parseRuntimeVersion())
        val reason = (choice as? PluginReleaseChoice.Incompatible)?.reason.orEmpty()
        System.err.println("Plugin '$shown' has no release that fits this kUML. ${safeMessage(reason)}")
        return ProgramResult(ExitCodes.PLUGIN_VERSION_INCOMPATIBLE)
    }

    /** `true` if upgraded, `false` if the user declined the new permissions. */
    private fun upgradeOne(
        info: PluginUpdateInfo,
        source: RegistryPluginSource,
    ): Boolean {
        val entry = info.registryEntry ?: throw upgradeFailure(message = "No registry entry for ${info.id}")
        val release = info.release ?: throw upgradeFailure(message = "No installable release for ${info.id}")

        echo("Upgrading ${safe(info.id)}: v${safe(info.installed.toString())} → v${safe(info.latest.toString())} …")

        // 1. Download, size and SHA-256, then the manifest against the index
        return source.withCandidate(entry = entry, release = release) { candidate, signature ->
            val manifest = candidate.manifest

            // 2. Signature. The trust anchor MUST be the registry's signingKeys list: the manifest's
            //    self-declared key would let anyone supply their own key and a matching .sig.
            val verified =
                installer.verify(
                    candidate = candidate,
                    signatureBase64 = signature,
                    options = SignatureOptions(skip = skipSignatureCheck, allowUnsigned = allowUnsigned),
                    trustedKeys = { entry.signingKeys },
                )
            if (verified.skipped) {
                echo(safeMessage(verified.notice), err = true)
            } else {
                echo("  ${safeMessage(verified.notice)}")
            }

            // 3. New-permission consent gate
            if (!consentToNewPermissions(manifest = manifest)) return@withCandidate false

            // 4. Replace
            installer.install(
                plugin = verified,
                targetNames = source.targetNames(downloadedJar = candidate.source.toPath(), id = info.id),
                replaceInstalled = true,
                overwriteUnusable = false,
                source = PluginInstallSource.REGISTRY,
                origin = safeMessage(originOf(release.url)),
            )

            echo("  Upgraded to v${safe(manifest.version)} (${safe(info.id)})")
            if (manifest.permissions.isNotEmpty()) {
                echo("  Permissions: ${manifest.permissions.joinToString(", ") { safe(it) }}")
            }
            true
        }
    }

    private fun consentToNewPermissions(manifest: PluginManifest): Boolean {
        // An unknown old state counts as "no permissions", so the user is rather asked too often. That includes a JAR
        // the loader refuses: a stray JAR that declares everything must not silence the question.
        val old =
            PluginInventory
                .scan()
                .plugins
                .firstOrNull { it.manifest.id == manifest.id }
                ?.takeIf {
                    PluginInstallStore(
                        dir =
                            it.jar.absoluteFile.parentFile
                                .toPath(),
                    ).refusal(jar = it.jar, pluginId = manifest.id) == null
                }
        val oldPermissions = old?.manifest?.permissions.orEmpty()
        val newPermissions = manifest.permissions - oldPermissions.toSet()
        if (newPermissions.isEmpty() || assumeYes) return true
        echo("")
        echo("  Plugin '${safe(manifest.id)}' v${safe(manifest.version)} requests NEW permissions:")
        newPermissions.forEach { echo("    + ${safe(it)}") }
        echo("")
        if (promptYesNo("Grant new permissions and continue upgrade? [y/N] ")) return true
        echo("Upgrade of '${safe(manifest.id)}' aborted (new permissions declined).")
        return false
    }

    private fun upgradeFailure(message: String) = PluginInstallException(message = message, exitCode = ExitCodes.PLUGIN_UPGRADE_FAILED)

    private fun promptYesNo(prompt: String): Boolean {
        print(prompt)
        val answer = readlnOrNull()?.trim()?.lowercase() ?: ""
        return answer == "y" || answer == "yes"
    }
}

/** [url] without user info, query and fragment, which may carry tokens. */
internal fun originOf(url: String): String =
    try {
        val uri = URI(url)
        val host = uri.host
        if (host == null) {
            "${uri.scheme.orEmpty()}:${uri.path.orEmpty().substringAfterLast('/')}"
        } else {
            URI(uri.scheme, null, host, uri.port, uri.path, null, null).toString()
        }
    } catch (e: URISyntaxException) {
        "registry"
    }
