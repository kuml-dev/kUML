package dev.kuml.plugin.loader.apicheck

import dev.kuml.plugin.api.core.KumlPluginApi
import dev.kuml.plugin.loader.manifest.PluginApiVersion
import java.nio.file.Path

/** Entry point of the Gradle task `writePluginApiBaseline`. A refusal is an exception, so the exit code is not 0. */
fun main(args: Array<String>) {
    val version =
        checkNotNull(PluginApiVersion.parseOrNull(KumlPluginApi.VERSION)) { "Invalid KumlPluginApi.VERSION" }
    writeBaseline(
        directory = Path.of(args.single()),
        version = version,
        current = snapshotOf(pluginApiClasses()),
    )
}
