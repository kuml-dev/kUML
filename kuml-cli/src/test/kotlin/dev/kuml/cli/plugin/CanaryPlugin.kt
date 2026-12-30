package dev.kuml.cli.plugin

import dev.kuml.plugin.api.core.KumlPlugin
import dev.kuml.plugin.api.core.PluginDescriptor
import dev.kuml.renderer.theme.core.ThemeRegistry
import java.io.File

private const val CANARY_RUNS = "kuml.test.canaryPluginRuns"

/** A JDK-wide property: the class of the plugin loader is not the one of the test, so statics would not be shared. */
fun canaryRuns(): Int = System.getProperty(CANARY_RUNS, "0").toInt()

/** The class files of the canary plugins as JAR entries: a plugin sees no host classes. */
fun canaryClassEntries(): Map<String, ByteArray> {
    val root =
        File(
            CanaryPlugin::class.java.protectionDomain.codeSource.location
                .toURI(),
        )
    val packagePath = CanaryPlugin::class.java.packageName.replace('.', '/')
    return checkNotNull(File(root, packagePath).listFiles()) { "no class files" }
        .filter { file ->
            listOf("CanaryPlugin", "BrokenCanaryPlugin", "HiddenHostClassPlugin").any { file.name.startsWith(it) }
        }.associate { "$packagePath/${it.name}" to it.readBytes() }
}

/** Test fixture: counts how often plugin code ran. */
class CanaryPlugin : KumlPlugin {
    init {
        System.setProperty(CANARY_RUNS, (canaryRuns() + 1).toString())
    }

    override val descriptor: PluginDescriptor get() = error("not used")
}

/** Test fixture: a plugin whose constructor always fails. */
class BrokenCanaryPlugin : KumlPlugin {
    override val descriptor: PluginDescriptor = error("broken")
}

/** Test fixture: a plugin that needs a host class which plugins cannot see. */
class HiddenHostClassPlugin : KumlPlugin {
    init {
        ThemeRegistry.names()
    }

    override val descriptor: PluginDescriptor get() = error("not used")
}
