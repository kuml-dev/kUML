package dev.kuml.plugin.loader.support

import dev.kuml.plugin.api.core.PluginVersion
import dev.kuml.plugin.loader.loader.PluginLoader
import dev.kuml.plugin.loader.scan.PluginScanPath
import java.io.File

/** A second JVM (with a small heap) that loads the plugin directory in `args[0]` and prints the outcome. */
object LoadRunner {
    @JvmStatic
    fun main(args: Array<String>) {
        PluginScanPath.overrideUserPluginDirForTest(File(args[0]).toPath())
        PluginScanPath.overrideSystemPluginDirForTest(File(args[0], "no-system").toPath())
        val report = PluginLoader.load(runtimeVersion = PluginVersion(major = 3, minor = 0, patch = 28))
        report.loaded.forEach { println("loaded ${it.id}") }
        report.failures.forEach { println("failed ${it.jar.name} ${it.reason} ${it.message}") }
    }
}
