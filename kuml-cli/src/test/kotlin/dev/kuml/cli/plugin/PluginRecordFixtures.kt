package dev.kuml.cli.plugin

import dev.kuml.plugin.loader.install.PluginInstallStore
import dev.kuml.plugin.loader.manifest.PluginManifestParser
import dev.kuml.plugin.loader.registry.PluginRelease
import dev.kuml.plugin.loader.scan.PluginInventory
import java.io.File
import java.security.MessageDigest
import java.util.zip.ZipFile

private val RECORD_FILES = setOf(PluginInstallStore.FILE_NAME, ".installed-plugins.lock")

/** The file names of a plugin directory without the install record and its lock file, sorted. */
internal fun File.pluginFiles(): List<String> =
    list()
        .orEmpty()
        .filterNot { it in RECORD_FILES }
        .sorted()

/** Records every JAR of [dir] that has a readable manifest, as `kuml plugin adopt` would. */
internal fun adoptAll(dir: File) {
    val report = PluginInventory.scan(dirs = listOf(dir.toPath()))
    val jars = (report.plugins + report.duplicates).map { it.jar }
    PluginInstallStore(dir = dir.toPath()).update { jars.forEach { adopt(it) } }
}

/**
 * A registry release that describes [jar]: hash, size and what its manifest declares. Without a JAR (nothing is
 * downloaded in that case) the values are placeholders.
 */
internal fun releaseOf(
    jar: File?,
    version: String,
    url: String = "https://plugins.kuml.dev/p.jar",
): PluginRelease {
    val bytes = jar?.readBytes()
    val manifest =
        jar?.let { file ->
            runCatching {
                ZipFile(file).use { zip ->
                    val text = zip.getInputStream(zip.getEntry("kuml-plugin.json")).readBytes().toString(Charsets.UTF_8)
                    PluginManifestParser.parse(text)
                }
            }.getOrNull()
        }
    return PluginRelease(
        version = version,
        pluginApiVersion = manifest?.pluginApiVersion ?: "1.0",
        url = url,
        sha256 = bytes?.let { MessageDigest.getInstance("SHA-256").digest(it).toHexString() } ?: "0".repeat(64),
        size = bytes?.size?.toLong() ?: 1L,
        permissions = manifest?.permissions.orEmpty(),
    )
}
