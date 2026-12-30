package dev.kuml.cli.plugin

import dev.kuml.cli.ExitCodes
import dev.kuml.plugin.loader.registry.DownloadedPlugin
import dev.kuml.plugin.loader.registry.PluginDownloader
import dev.kuml.plugin.loader.registry.PluginRegistryEntry
import dev.kuml.plugin.loader.registry.PluginRegistryException
import dev.kuml.plugin.loader.registry.PluginRelease
import java.io.IOException
import java.nio.file.Path

/** How `install` and `upgrade` get a release of the registry. */
internal class RegistryPluginSource(
    private val downloader: PluginDownloader,
    private val installer: PluginInstaller,
) {
    /** Downloads [release], checks it against the index and deletes the temp files after [block]. */
    fun <T> withCandidate(
        entry: PluginRegistryEntry,
        release: PluginRelease,
        block: (candidate: PluginCandidate, signature: String?) -> T,
    ): T {
        val downloaded = download(release)
        try {
            val candidate =
                installer.inspect(
                    jar = downloaded.jar.toFile(),
                    label = "downloaded JAR",
                    expected =
                        ExpectedPlugin(
                            id = entry.id,
                            version = release.version,
                            sha256 = release.sha256,
                            pluginApiVersion = release.pluginApiVersion,
                            permissions = release.permissions,
                        ),
                )
            return block(candidate, downloaded.sig)
        } finally {
            runCatching { downloaded.jar.toFile().delete() }
            runCatching {
                downloaded.jar.parent
                    ?.toFile()
                    ?.delete()
            }
        }
    }

    /** The name of the downloaded file if it is usable, then the name derived from the id. */
    fun targetNames(
        downloadedJar: Path,
        id: String,
    ): List<String> = listOfNotNull(fileNameOrNull(downloadedJar.fileName.toString()), fileNameForId(id)).distinct()

    private fun download(release: PluginRelease): DownloadedPlugin =
        try {
            downloader.download(url = release.url, expectedSha256 = release.sha256, expectedSize = release.size)
        } catch (e: PluginRegistryException) {
            // Its messages carry no query of a URL.
            throw failure(reason = e.message.orEmpty(), cause = e)
        } catch (e: RuntimeException) {
            // Foreign messages may repeat the URL: the type only.
            throw failure(reason = e.javaClass.simpleName, cause = e)
        } catch (e: IOException) {
            throw failure(reason = "cannot write the temporary file (${e.javaClass.simpleName})", cause = e)
        }

    private fun failure(
        reason: String,
        cause: Throwable,
    ) = PluginInstallException(message = "Download failed: $reason", exitCode = ExitCodes.PLUGIN_DOWNLOAD_FAILED, cause = cause)
}
