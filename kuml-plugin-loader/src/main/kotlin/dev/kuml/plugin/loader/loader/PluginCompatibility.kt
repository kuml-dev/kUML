package dev.kuml.plugin.loader.loader

import dev.kuml.plugin.api.core.KumlPluginApi
import dev.kuml.plugin.api.core.KumlVersionRange
import dev.kuml.plugin.api.core.PluginVersion
import dev.kuml.plugin.loader.manifest.PluginApiVersion
import dev.kuml.plugin.loader.manifest.PluginManifest
import dev.kuml.plugin.loader.text.PluginDisplayText

/**
 * The one compatibility rule for plugins (ADR-0018 (c)), used by the loader, the installer and the CLI.
 *
 * A plugin declares its plugin API version in `kuml-plugin.json`. For a host API version `M.m` it is accepted if
 * it has major `M` and a minor of at most `m`, or major `M-1` with any minor (major 0 is never a previous major).
 * A missing or unreadable declaration is rejected. A `kumlVersionRange`, if present, restricts further and never
 * replaces the API version. The declaration is the statement of the plugin author, not a trust or safety check.
 */
public object PluginCompatibility {
    private val host: PluginApiVersion =
        checkNotNull(PluginApiVersion.parseOrNull(KumlPluginApi.VERSION)) { "invalid KumlPluginApi.VERSION" }

    /** For messages, e.g. `1.0`, `1.0 to 1.3` or `1.x and 2.0 to 2.1`. */
    public val supportedApiVersions: String = describeSupported(host)

    /**
     * Null if the plugin is compatible, otherwise a sanitised one-line reason that names the declared and the
     * supported version. Runs no plugin code.
     */
    public fun incompatibility(
        manifest: PluginManifest,
        runtimeVersion: PluginVersion,
    ): String? =
        incompatibility(
            id = manifest.id,
            pluginApiVersion = manifest.pluginApiVersion,
            kumlVersionRange = manifest.kumlVersionRange,
            runtimeVersion = runtimeVersion,
        )

    /**
     * Like [incompatibility] for a manifest, for declarations that come from elsewhere, for example a release
     * entry of the registry.
     */
    public fun incompatibility(
        id: String,
        pluginApiVersion: String?,
        kumlVersionRange: String?,
        runtimeVersion: PluginVersion,
    ): String? {
        apiIncompatibility(id = id, declared = pluginApiVersion, host = host)?.let { return it }
        val range = kumlVersionRange ?: return null
        if (KumlVersionRange(range).contains(runtimeVersion)) return null
        return "Plugin '${PluginDisplayText.sanitize(raw = id)}' requires kUML " +
            "${PluginDisplayText.sanitize(raw = range)} but this is kUML $runtimeVersion."
    }

    internal fun apiIncompatibility(
        id: String,
        declared: String?,
        host: PluginApiVersion,
    ): String? {
        val name = PluginDisplayText.sanitize(raw = id)
        val supported = describeSupported(host)
        val rebuild = "Rebuild it against the current plugin API or install a newer version of the plugin."
        if (declared == null) {
            return "Plugin '$name' declares no plugin API version (\"pluginApiVersion\" in kuml-plugin.json), " +
                "this kUML supports $supported. $rebuild"
        }
        val version =
            PluginApiVersion.parseOrNull(declared)
                ?: return "Plugin '$name' declares an invalid plugin API version " +
                    "'${PluginDisplayText.sanitize(raw = declared, maxLength = 80)}', this kUML supports $supported. $rebuild"
        val sameMajor = version.major == host.major && version.minor <= host.minor
        val previousMajor = version.major == host.major - 1 && version.major >= 1
        if (sameMajor || previousMajor) return null
        val newer = version.major > host.major || (version.major == host.major && version.minor > host.minor)
        val advice = if (newer) "A newer kUML is needed." else "The plugin has to be rebuilt."
        return "Plugin '$name' was built for plugin API $version, this kUML supports $supported. $advice"
    }

    internal fun describeSupported(host: PluginApiVersion): String {
        val current = if (host.minor == 0) "$host" else "${host.major}.0 to $host"
        return if (host.major >= 2) "${host.major - 1}.x and $current" else current
    }
}
