package dev.kuml.plugin.loader.support

import dev.kuml.plugin.loader.install.PluginInstallStore
import java.io.File

/** A second JVM that holds the lock of the plugin directory in `args[0]` until its stdin ends. */
object LockHolder {
    @JvmStatic
    fun main(args: Array<String>) {
        PluginInstallStore(dir = File(args[0]).toPath()).update {
            println("locked")
            System.out.flush()
            System.`in`.read()
        }
    }
}
