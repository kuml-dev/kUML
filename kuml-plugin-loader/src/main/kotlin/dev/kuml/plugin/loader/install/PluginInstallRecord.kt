package dev.kuml.plugin.loader.install

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import java.io.IOException

/** How a recorded plugin JAR got into its directory. */
@Serializable
public enum class PluginInstallSource {
    @SerialName("file")
    FILE,

    @SerialName("registry")
    REGISTRY,

    @SerialName("adopted")
    ADOPTED,
}

/** What was known about the signature when the JAR was recorded. */
@Serializable
public enum class PluginSignatureState {
    @SerialName("verified")
    VERIFIED,

    /** Accepted with `--allow-unsigned`. */
    @SerialName("unverified-accepted")
    UNVERIFIED_ACCEPTED,

    /** Installed with `--skip-signature-check`. */
    @SerialName("check-skipped")
    CHECK_SKIPPED,

    /** Recorded with `kuml plugin adopt`. */
    @SerialName("not-checked")
    NOT_CHECKED,
}

/**
 * One entry of `installed-plugins.json`.
 *
 * @param sha256              SHA-256 of the JAR, 64 lower-case hex digits
 * @param origin              For [PluginInstallSource.FILE] and [PluginInstallSource.ADOPTED] the file name only,
 *                            for [PluginInstallSource.REGISTRY] the URL without user info, query and fragment
 * @param declaredPermissions Permissions the manifest declares; they are NOT enforced
 * @param installedAt         ISO-8601 time in UTC
 */
@Serializable
public data class PluginInstallRecord(
    val id: String,
    val version: String,
    val fileName: String,
    val sha256: String,
    val source: PluginInstallSource,
    val origin: String,
    val signature: PluginSignatureState,
    val declaredPermissions: List<String> = emptyList(),
    val installedAt: String,
)

/** The record file cannot be read or used. [message] is sanitised and has no absolute path. */
public class PluginInstallRecordException internal constructor(
    message: String,
    cause: Throwable? = null,
) : IOException(message, cause)

@Serializable
internal data class PluginInstallFileHeader(
    val schemaVersion: Int,
)

@Serializable
internal data class PluginInstallFile(
    val schemaVersion: Int,
    val plugins: List<PluginInstallRecord>,
)
