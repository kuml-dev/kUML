package dev.kuml.plugin.loader.registry

import dev.kuml.plugin.api.core.PluginVersion
import dev.kuml.plugin.loader.loader.PluginCompatibility
import dev.kuml.plugin.loader.text.PluginDisplayText

/** Result of [PluginReleaseSelection.choose]. */
public sealed interface PluginReleaseChoice {
    public data class Found(
        val release: PluginRelease,
    ) : PluginReleaseChoice

    /** The entry lists no release at all. */
    public data object NoReleases : PluginReleaseChoice

    /** The requested version is not listed; [available] is sorted newest first. */
    public data class UnknownVersion(
        val available: List<String>,
    ) : PluginReleaseChoice

    /** [reason]: why the newest candidate does not fit. */
    public data class Incompatible(
        val reason: String,
    ) : PluginReleaseChoice
}

/**
 * The one rule which release of a registry entry is installed, used by install, upgrade and check-updates.
 *
 * The newest release that is compatible with this kUML wins, ordered by version, never by text or list position.
 * Releases with an unreadable version are ignored. A version that is listed more than once is not usable:
 * nothing says which of the two is meant.
 */
public object PluginReleaseSelection {
    private const val DUPLICATE_REASON = "the registry lists this version more than once"

    /** @param version exactly this release, without falling back to another one */
    public fun choose(
        entry: PluginRegistryEntry,
        runtimeVersion: PluginVersion,
        version: String? = null,
    ): PluginReleaseChoice {
        if (entry.releases.isEmpty()) return PluginReleaseChoice.NoReleases
        val readable =
            entry.releases
                .mapNotNull { release -> PluginVersion.parseOrNull(release.version)?.let { it to release } }
                .sortedByDescending { it.first }
        if (readable.isEmpty()) return PluginReleaseChoice.Incompatible(reason = "no release has a readable version")

        val wanted = version?.let { PluginVersion.parseOrNull(it) }
        val candidates =
            if (version == null) {
                readable
            } else {
                readable.filter { wanted != null && it.first.compareTo(wanted) == 0 }
            }
        if (candidates.isEmpty()) {
            val available = readable.map { it.first.toString() }.distinct()
            return PluginReleaseChoice.UnknownVersion(available = available)
        }

        var newestReason: String? = null
        for ((parsed, release) in candidates) {
            val duplicate = readable.count { it.first.compareTo(parsed) == 0 } > 1
            val reason =
                if (duplicate) {
                    "Release $parsed of plugin '${PluginDisplayText.sanitize(raw = entry.id)}': $DUPLICATE_REASON."
                } else {
                    PluginCompatibility.incompatibility(
                        id = entry.id,
                        pluginApiVersion = release.pluginApiVersion,
                        kumlVersionRange = release.kumlVersionRange,
                        runtimeVersion = runtimeVersion,
                    )
                } ?: return PluginReleaseChoice.Found(release = release)
            if (newestReason == null) newestReason = reason
        }
        return PluginReleaseChoice.Incompatible(reason = newestReason.orEmpty())
    }
}
