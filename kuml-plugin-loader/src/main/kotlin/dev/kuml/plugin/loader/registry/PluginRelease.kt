package dev.kuml.plugin.loader.registry

import kotlinx.serialization.Serializable

/**
 * One installable release of a [PluginRegistryEntry].
 *
 * Everything here is a claim of the registry. [sha256] and [size] are checked while downloading, the other
 * fields against the manifest of the downloaded JAR.
 *
 * @property url         https URL of the JAR; the detached signature is expected at the same path plus `.sig`.
 * @property sha256      hex SHA-256 of the JAR.
 * @property size        size of the JAR in bytes.
 * @property permissions permissions that the manifest of the JAR declares.
 */
@Serializable
public data class PluginRelease(
    val version: String,
    val pluginApiVersion: String,
    val kumlVersionRange: String? = null,
    val url: String,
    val sha256: String,
    val size: Long,
    val permissions: List<String>,
)
