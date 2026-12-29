package dev.kuml.plugin.api.codegen

import dev.kuml.plugin.api.core.ExperimentalKumlPluginApi
import dev.kuml.plugin.api.core.KumlPlugin

/**
 * Plugin SPI for model-to-text code generators.
 *
 * A codegen plugin contributes one or more [KumlPluginGenerator] instances. The generators return the files and
 * the host writes them, so a codegen plugin does not need [dev.kuml.plugin.api.core.PluginPermission.FS_WRITE].
 * Declarations are not enforced at runtime.
 *
 * Stability: experimental (ADR-0018).
 */
@SubclassOptInRequired(ExperimentalKumlPluginApi::class)
public interface KumlCodegenPlugin : KumlPlugin {
    /** All code generators contributed by this plugin. Must not be empty. */
    public fun generators(): List<KumlPluginGenerator>
}
