package dev.kuml.plugin.loader.loader

import dev.kuml.plugin.loader.manifest.PluginManifest
import java.io.File

/** Why a plugin JAR was not loaded. */
public enum class PluginLoadFailureReason {
    UNREADABLE_JAR,
    MISSING_MANIFEST,
    INVALID_MANIFEST,

    /** The plugin API version is missing or not supported, or kUML is outside the `kumlVersionRange`. */
    INCOMPATIBLE_VERSION,
    DUPLICATE_ID,
    CLASS_NOT_LOADABLE,
    INSTANTIATION_FAILED,
    REGISTRATION_FAILED,

    /** The directory has no install record for the file name of the JAR. */
    NOT_RECORDED,

    /** The JAR is recorded with another SHA-256. */
    MODIFIED,

    /** `installed-plugins.json` of the directory cannot be read or was written by a newer kUML. */
    RECORD_UNUSABLE,
}

/**
 * One plugin JAR that was not loaded.
 *
 * @param jar      The JAR file
 * @param pluginId Raw manifest id (for matching only, not sanitised), or `null` if no manifest could be read
 * @param reason   Failure category
 * @param message  Human-readable explanation, already sanitised, without absolute paths
 * @param cause    Underlying throwable, if any; its message is plugin-controlled and must not be printed as is
 */
public class PluginLoadFailure internal constructor(
    public val jar: File,
    public val pluginId: String?,
    public val reason: PluginLoadFailureReason,
    public val message: String,
    public val cause: Throwable? = null,
)

/**
 * Result of [PluginLoader.load] / [PluginLoader.reload].
 *
 * @param loaded   Manifests of the plugins that were loaded
 * @param failures JARs that were not loaded, in scan order
 * @param conflicts Contributions of loaded plugins that were not registered because their name was taken
 */
public class PluginLoadReport internal constructor(
    public val loaded: List<PluginManifest>,
    public val failures: List<PluginLoadFailure>,
    public val conflicts: List<PluginNameConflict> = emptyList(),
)

/**
 * A theme, layout engine or generator of a loaded plugin whose name a built-in or an earlier plugin already has.
 *
 * @param pluginId Raw manifest id (not sanitised)
 * @param name     Raw contribution name (not sanitised)
 */
public class PluginNameConflict internal constructor(
    public val pluginId: String,
    public val kind: PluginContributionKind,
    public val name: String,
)
