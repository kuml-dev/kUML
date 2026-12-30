package dev.kuml.cli.plugin

import dev.kuml.plugin.loader.install.PluginInstallStore
import dev.kuml.plugin.loader.scan.PluginInventory
import java.io.File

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
