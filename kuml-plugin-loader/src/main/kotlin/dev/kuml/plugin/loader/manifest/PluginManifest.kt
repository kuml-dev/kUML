package dev.kuml.plugin.loader.manifest

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * Parsed representation of a `kuml-plugin.json` manifest.
 *
 * Schema version 1. [schemaVersion], [permissions], [maintainer], [homepage], [licenseSpdx], [signature] and
 * [kumlVersionRange] are optional.
 *
 * [pluginApiVersion] is required for loading and installing. It is nullable only so that JARs built before it
 * existed can still be listed, removed and upgraded. [kumlVersionRange] restricts further if present.
 */
@Serializable
public data class PluginManifest(
    val schemaVersion: Int = 1,
    val id: String,
    val name: String,
    val version: String,
    val kumlVersionRange: String? = null,
    val extensions: List<ExtensionEntry>,
    val permissions: List<String> = emptyList(),
    val maintainer: String = "",
    val homepage: String = "",
    @SerialName("licenseSpdx") val licenseSpdx: String = "Apache-2.0",
    val signature: String? = null,
    val pluginApiVersion: String? = null,
)
