package dev.kuml.plugin.api.reverse

import dev.kuml.codegen.reverse.KumlReverseEngine
import dev.kuml.plugin.api.core.ExperimentalKumlPluginApi
import dev.kuml.plugin.api.core.KumlPlugin

/**
 * Plugin SPI for source-to-model reverse engineering engines.
 *
 * A reverse plugin contributes one or more [KumlReverseEngine] instances.
 *
 * Should declare [dev.kuml.plugin.api.core.PluginPermission.FS_READ] for source tree access.
 * The plugin loader does not register reverse engines.
 *
 * Stability: experimental (ADR-0018).
 */
@SubclassOptInRequired(ExperimentalKumlPluginApi::class)
public interface KumlReversePlugin : KumlPlugin {
    /** All reverse engines contributed by this plugin. Must not be empty. */
    public fun engines(): List<KumlReverseEngine>
}
