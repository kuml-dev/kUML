package dev.kuml.plugin.loader.registry

import dev.kuml.plugin.api.core.PluginVersion

/** Update status for a single installed plugin. */
public data class PluginUpdateInfo(
    val id: String,
    val installed: PluginVersion,
    val latest: PluginVersion?,
    val registryEntry: PluginRegistryEntry?,
    /** Whether the registry was reachable when this info was produced. */
    val registryReachable: Boolean = true,
    /** The newest compatible release; [latest] is its version. */
    val release: PluginRelease? = null,
) {
    val updateAvailable: Boolean
        get() = latest != null && latest > installed

    val status: PluginUpdateState
        get() =
            when {
                latest == null && !registryReachable -> PluginUpdateState.REGISTRY_UNREACHABLE
                latest == null && registryEntry == null -> PluginUpdateState.NOT_IN_REGISTRY
                latest == null && registryEntry?.releases.isNullOrEmpty() -> PluginUpdateState.NO_RELEASE
                latest == null -> PluginUpdateState.NO_COMPATIBLE_RELEASE
                latest > installed -> PluginUpdateState.UPDATE_AVAILABLE
                else -> PluginUpdateState.UP_TO_DATE
            }
}

public enum class PluginUpdateState {
    UP_TO_DATE,
    UPDATE_AVAILABLE,
    NOT_IN_REGISTRY,

    /** The registry could not be reached; the plugin's update status is unknown. */
    REGISTRY_UNREACHABLE,

    /** The registry entry lists no release, there is nothing to install. */
    NO_RELEASE,

    /** The registry entry lists releases, but none fits this kUML. */
    NO_COMPATIBLE_RELEASE,
}

/**
 * Outcome of a full update check.
 *
 * [registryReachable] = false means graceful degradation: [plugins] still lists
 * every installed plugin, but each [PluginUpdateInfo.latest] is null.
 */
public data class UpdateCheckResult(
    val plugins: List<PluginUpdateInfo>,
    val registryReachable: Boolean,
    val error: String? = null,
    /** See [PluginRegistryIndex.warnings]. */
    val warnings: List<String> = emptyList(),
) {
    val updateCount: Int get() = plugins.count { it.updateAvailable }
    val hasUpdates: Boolean get() = updateCount > 0
}
