package dev.kuml.mcp

import dev.kuml.plugin.api.core.PluginVersion
import java.util.Properties

/** The kUML version of this build, from a generated resource; `null` if it cannot be read. */
internal object McpVersion {
    val current: PluginVersion? by lazy {
        val properties = Properties()
        McpVersion::class.java.getResourceAsStream("version.properties")?.use { properties.load(it) }
        properties.getProperty("version")?.let { PluginVersion.parseOrNull(it) }
    }
}
