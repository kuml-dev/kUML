package dev.kuml.plugin.examples.elk

import dev.kuml.layout.KumlLayoutEngine
import dev.kuml.layout.elk.ElkLayoutEngine
import dev.kuml.plugin.api.core.KumlVersionRange
import dev.kuml.plugin.api.core.PluginCapability
import dev.kuml.plugin.api.core.PluginDescriptor
import dev.kuml.plugin.api.core.PluginVersion
import dev.kuml.plugin.api.layout.KumlLayoutPlugin

/**
 * ELK Layout Plugin — exposes the built-in ELK layout engine via [KumlLayoutPlugin] SPI.
 *
 * Bridges `kuml-layout-elk` to the plugin API. `ElkLayoutEngine` is not part of the plugin API, so the plugin JAR
 * (`*-plugin.jar`) bundles its own copy of the engine and of ELK.
 * This plugin is JVM-only (ELK is Java-only) — not compatible with GraalVM Native Image.
 *
 * Engine ID exposed: `"elk.layered"` (see [ElkLayoutEngine.id]).
 */
public class ElkLayoutPlugin : KumlLayoutPlugin {
    override val descriptor: PluginDescriptor =
        PluginDescriptor(
            id = "dev.kuml.plugin.layout.elk",
            name = "ELK Layout Engine",
            version = PluginVersion(major = 1, minor = 0, patch = 0),
            kumlVersionRange = KumlVersionRange(">=0.12.0"),
            capabilities = setOf(PluginCapability.LAYOUT),
            // No special permissions — layout is pure computation
        )

    override fun engines(): List<KumlLayoutEngine> = listOf(ElkLayoutEngine())
}
