package dev.kuml.plugin.api.reverse

import dev.kuml.plugin.api.core.ExperimentalKumlPluginApi
import dev.kuml.plugin.api.core.KumlPlugin

/**
 * Plugin SPI for source-to-model reverse engineering engines.
 *
 * A reverse plugin contributes one or more [KumlPluginReverseEngine] instances.
 *
 * It needs no file permissions: the host reads the source files and passes their text to the engine.
 * The plugin loader registers reverse engines nowhere; `kuml reverse --lang <id>` finds them by their id.
 *
 * Stability: experimental (ADR-0018).
 */
@SubclassOptInRequired(ExperimentalKumlPluginApi::class)
public interface KumlReversePlugin : KumlPlugin {
    /** All reverse engines contributed by this plugin. Must not be empty. */
    public fun engines(): List<KumlPluginReverseEngine>
}
