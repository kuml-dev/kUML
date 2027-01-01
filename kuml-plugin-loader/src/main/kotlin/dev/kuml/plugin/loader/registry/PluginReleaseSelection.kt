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
        // Sorted by version, so a version listed twice has an equal neighbour. Decided once, not per candidate.
        val duplicated =
            BooleanArray(readable.size) { i ->
                (i > 0 && readable[i - 1].first.compareTo(readable[i].first) == 0) ||
                    (i < readable.lastIndex && readable[i + 1].first.compareTo(readable[i].first) == 0)
            }
        val candidates =
            if (version == null) {
                readable.indices.toList()
            } else {
                readable.indices.filter { wanted != null && readable[it].first.compareTo(wanted) == 0 }
            }
        if (candidates.isEmpty()) {
            val available = readable.map { it.first.toString() }.distinct()
            return PluginReleaseChoice.UnknownVersion(available = available)
        }

        var newestReason: String? = null
        for (index in candidates) {
            val (parsed, release) = readable[index]
            val reason =
                if (duplicated[index]) {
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
