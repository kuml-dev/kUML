package dev.kuml.plugin.loader.manifest

import dev.kuml.plugin.api.core.KumlVersionRange
import dev.kuml.plugin.loader.error.ManifestParseException
import dev.kuml.plugin.loader.text.PluginDisplayText
import kotlinx.serialization.json.Json

/**
 * Parses and validates `kuml-plugin.json` manifest files.
 *
 * Uses kotlinx.serialization. Unknown JSON keys are ignored for forward compatibility.
 */
public object PluginManifestParser {
    private val json =
        Json {
            ignoreUnknownKeys = true
            isLenient = false
            coerceInputValues = true
        }

    /**
     * Parse and validate a manifest from a JSON string.
     *
     * @throws ManifestParseException if the JSON is invalid or required fields are missing/invalid
     */
    public fun parse(jsonContent: String): PluginManifest {
        val manifest =
            try {
                json.decodeFromString<PluginManifest>(jsonContent)
            } catch (e: Exception) {
                throw ManifestParseException(message = "Failed to parse kuml-plugin.json: ${e.message}", cause = e)
            }
        validate(manifest)
        return manifest
    }

    private fun validate(m: PluginManifest) {
        if (m.schemaVersion != 1) {
            throw ManifestParseException(message = "Unsupported schema version: ${m.schemaVersion}. Expected: 1")
        }
        if (m.id.isBlank()) throw ManifestParseException(message = "Manifest 'id' must not be blank")
        if (m.name.isBlank()) throw ManifestParseException(message = "Manifest 'name' must not be blank")
        if (m.version.isBlank()) throw ManifestParseException(message = "Manifest 'version' must not be blank")
        m.kumlVersionRange?.let { range ->
            if (range.isBlank()) throw ManifestParseException(message = "Manifest 'kumlVersionRange' must not be blank")
            KumlVersionRange(range).validationError()?.let { reason ->
                throw ManifestParseException(
                    message =
                        "Manifest 'kumlVersionRange' is invalid: $reason " +
                            "(got '${PluginDisplayText.sanitize(raw = range, maxLength = 80)}')",
                )
            }
        }
        m.pluginApiVersion?.let { declared ->
            if (PluginApiVersion.parseOrNull(declared) == null) {
                throw ManifestParseException(
                    message =
                        "Manifest 'pluginApiVersion' is invalid: expected <major>.<minor> " +
                            "(got '${PluginDisplayText.sanitize(raw = declared, maxLength = 80)}')",
                )
            }
        }
        if (m.extensions.isEmpty()) throw ManifestParseException(message = "Manifest 'extensions' must not be empty")
        val id = PluginDisplayText.sanitize(raw = m.id)
        m.extensions.forEach { ext ->
            if (ext.category.isBlank()) {
                throw ManifestParseException(message = "Extension entry 'category' must not be blank in plugin '$id'")
            }
            if (ext.implementation.isBlank()) {
                throw ManifestParseException(message = "Extension entry 'implementation' must not be blank in plugin '$id'")
            }
            if (ext.id.isBlank()) {
                throw ManifestParseException(message = "Extension entry 'id' must not be blank in plugin '$id'")
            }
            if (ext.category !in VALID_CATEGORIES) {
                throw ManifestParseException(
                    message =
                        "Unknown extension category '${PluginDisplayText.sanitize(raw = ext.category)}' in plugin '$id'. " +
                            "Valid: $VALID_CATEGORIES",
                )
            }
        }
    }

    private val VALID_CATEGORIES = setOf("theme", "renderer", "layout", "codegen", "reverse")
}
