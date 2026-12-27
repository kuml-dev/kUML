package dev.kuml.ui

import dev.kuml.core.model.KumlMetaValue
import kotlinx.serialization.Serializable

/**
 * UI design model: a set of screens. A standalone data class (not a core model interface);
 * integration into the diagram pipeline follows in a later wave.
 *
 * Only the [schemaVersion] is checked on construction; every other rule is a validator rule.
 */
@Serializable
public data class UiModel(
    val name: String,
    val lang: String,
    val schemaVersion: Int = DEFAULT_SCHEMA_VERSION,
    val screens: List<UiScreen>,
    val metadata: Map<String, KumlMetaValue> = emptyMap(),
) {
    init {
        require(schemaVersion in UiDefaults.supportedVersions) {
            "Unsupported UI schemaVersion $schemaVersion; supported: ${UiDefaults.supportedVersions}"
        }
    }

    public companion object {
        /** Entry default of the schema version; permanently 1. */
        public const val DEFAULT_SCHEMA_VERSION: Int = 1
    }
}
