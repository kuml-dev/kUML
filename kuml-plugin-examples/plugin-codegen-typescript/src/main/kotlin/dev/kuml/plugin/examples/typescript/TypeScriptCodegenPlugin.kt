package dev.kuml.plugin.examples.typescript

import dev.kuml.plugin.api.codegen.KumlCodegenPlugin
import dev.kuml.plugin.api.codegen.KumlPluginGenerator
import dev.kuml.plugin.api.core.ExperimentalKumlPluginApi
import dev.kuml.plugin.api.core.KumlVersionRange
import dev.kuml.plugin.api.core.PluginCapability
import dev.kuml.plugin.api.core.PluginDescriptor
import dev.kuml.plugin.api.core.PluginVersion

/**
 * TypeScript Codegen Plugin — generates TypeScript interface/class skeletons
 * from UML class diagrams via [KumlCodegenPlugin] SPI.
 *
 * Permissions: none; the generator returns the files and the host writes them.
 */
@OptIn(ExperimentalKumlPluginApi::class)
public class TypeScriptCodegenPlugin : KumlCodegenPlugin {
    override val descriptor: PluginDescriptor =
        PluginDescriptor(
            id = "dev.kuml.plugin.codegen.typescript",
            name = "TypeScript Code Generator",
            version = PluginVersion(major = 1, minor = 0, patch = 0),
            kumlVersionRange = KumlVersionRange(">=0.60.0"),
            capabilities = setOf(PluginCapability.CODEGEN),
            requiredPermissions = emptySet(),
        )

    override fun generators(): List<KumlPluginGenerator> = listOf(TypeScriptCodeGenerator())
}
