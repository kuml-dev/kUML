package dev.kuml.plugin.api.core

/**
 * The version of the plugin API, independent of the kUML version (ADR-0018 (c)).
 *
 * The host checks the `pluginApiVersion` declared in `kuml-plugin.json` against this value. Reading this
 * constant in plugin code declares nothing: only the manifest entry counts.
 */
public object KumlPluginApi {
    /** Current plugin API version, `major.minor`. The only place where it is defined. */
    public const val VERSION: String = "1.0"
}
