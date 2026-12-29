package dev.kuml.cli.plugin

import dev.kuml.plugin.api.core.KumlPlugin
import dev.kuml.plugin.api.core.PluginDescriptor
import java.util.concurrent.atomic.AtomicInteger

/** Test fixture: counts how often plugin code ran. */
class CanaryPlugin : KumlPlugin {
    init {
        runs.incrementAndGet()
    }

    override val descriptor: PluginDescriptor get() = error("not used")

    companion object {
        val runs = AtomicInteger()
    }
}

/** Test fixture: a plugin whose constructor always fails. */
class BrokenCanaryPlugin : KumlPlugin {
    override val descriptor: PluginDescriptor = error("broken")
}
