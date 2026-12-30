package dev.kuml.plugin.api.core

import kotlinx.serialization.Serializable

/**
 * Immutable metadata record for a kUML plugin.
 *
 * Mirrors the `kuml-plugin.json` manifest — constructed from the manifest
 * by [kuml-plugin-loader] at runtime, or supplied directly by Built-In plugins
 * that don't ship a JSON file.
 *
 * [kumlVersionRange] is informational only and not checked: the host reads compatibility from the manifest
 * (`pluginApiVersion` and, if present, `kumlVersionRange`).
 */
@Serializable
public data class PluginDescriptor(
    val id: String,
    val name: String,
    val version: PluginVersion,
    val kumlVersionRange: KumlVersionRange = KumlVersionRange.ANY,
    val capabilities: Set<PluginCapability>,
    val requiredPermissions: Set<PluginPermission> = emptySet(),
    val maintainer: String = "",
    val homepage: String = "",
    val licenseSpdx: String = "Apache-2.0",
)
