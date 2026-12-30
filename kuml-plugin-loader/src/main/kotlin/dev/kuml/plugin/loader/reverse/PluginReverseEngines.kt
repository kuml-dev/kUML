package dev.kuml.plugin.loader.reverse

import dev.kuml.codegen.reverse.KumlReverseEngine
import dev.kuml.plugin.api.reverse.KumlPluginReverseEngine
import dev.kuml.plugin.api.reverse.KumlReversePlugin
import dev.kuml.plugin.loader.error.PluginLoadException
import dev.kuml.plugin.loader.loader.IncompatibleContributionException
import dev.kuml.plugin.loader.loader.LoadedPlugin
import dev.kuml.plugin.loader.loader.PluginFaults
import dev.kuml.plugin.loader.loader.withPluginContext
import dev.kuml.plugin.loader.text.PluginDisplayText

/** Host side of reverse plugin contributions. */
public object PluginReverseEngines {
    /**
     * Host engines for the reverse contributions of [loaded]. Not registered anywhere. An engine reads the source
     * files itself and hands their text to the plugin.
     *
     * @throws PluginLoadException if the plugin cannot deliver its engines
     */
    public fun of(loaded: LoadedPlugin): List<KumlReverseEngine> =
        try {
            withPluginContext(loader = loaded.classLoader) {
                loaded.plugins.filterIsInstance<KumlReversePlugin>().flatMap { adapt(it) }
            }
        } catch (t: Throwable) {
            val root = PluginFaults.nonFatal(t)
            val detail =
                when (root) {
                    is IncompatibleContributionException -> root.message
                    else -> PluginFaults.describe(t = root, loader = loaded.classLoader)
                }
            throw PluginLoadException(
                message = "No reverse engines from plugin '${PluginDisplayText.sanitize(raw = loaded.manifest.id)}': $detail",
                cause = root,
            )
        }

    internal fun adapt(plugin: KumlReversePlugin): List<PluginReverseEngineAdapter> {
        // Type erasure: a JAR built against the previous API still loads and returns KumlReverseEngine objects.
        val contributed: List<*> = plugin.engines()
        return contributed.map { engine ->
            if (engine !is KumlPluginReverseEngine) {
                throw IncompatibleContributionException(
                    "it was built for an older reverse plugin API; rebuild it against this kUML version",
                )
            }
            PluginReverseEngineAdapter(delegate = engine)
        }
    }
}
