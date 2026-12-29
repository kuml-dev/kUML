package dev.kuml.plugin.examples.csharpreverse

import dev.kuml.plugin.api.core.ExperimentalKumlPluginApi
import dev.kuml.plugin.api.core.KumlVersionRange
import dev.kuml.plugin.api.core.PluginCapability
import dev.kuml.plugin.api.core.PluginDescriptor
import dev.kuml.plugin.api.core.PluginVersion
import dev.kuml.plugin.api.reverse.KumlPluginReverseEngine
import dev.kuml.plugin.api.reverse.KumlReversePlugin

/**
 * C# Reverse Plugin — parses C# source files into UML models (V3.1.40).
 *
 * Uses a handwritten recursive-descent structural parser.
 * ANTLR4 was evaluated but rejected — no reliable ANTLR4 C# grammar artifact
 * is available on Maven Central. Option B (structural handwritten parsing)
 * mirrors the approach proven in V3.1.39 for C++.
 *
 * Needs no permissions: the host reads the source files and passes their text to the engine.
 *
 * Not reachable from `kuml reverse`: the CLI does not use installed plugins and this module
 * registers no ServiceLoader entry.
 *
 * The [PluginDescriptor.id] is byte-identical to the `kuml-plugin.json` manifest id
 * `dev.kuml.plugins.reverse-csharp` so the plugin loader can match them.
 */
@OptIn(ExperimentalKumlPluginApi::class)
public class CsharpReversePlugin : KumlReversePlugin {
    override val descriptor: PluginDescriptor =
        PluginDescriptor(
            id = "dev.kuml.plugins.reverse-csharp",
            name = "C# Reverse Engine",
            version = PluginVersion(major = 1, minor = 0, patch = 0),
            kumlVersionRange = KumlVersionRange(">=0.60.0"),
            capabilities = setOf(PluginCapability.REVERSE),
            requiredPermissions = emptySet(),
        )

    override fun engines(): List<KumlPluginReverseEngine> = listOf(CsharpReverseEngine())
}
