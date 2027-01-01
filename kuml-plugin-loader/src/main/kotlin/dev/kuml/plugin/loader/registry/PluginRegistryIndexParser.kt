package dev.kuml.plugin.loader.registry

import dev.kuml.plugin.loader.text.PluginDisplayText
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/**
 * Parses `plugins/index.json`. An entry or a release that cannot be decoded (wrong type, missing required field,
 * `null`) is left out and reported in [PluginRegistryIndex.warnings], so that one defect does not break the
 * whole registry. An entry whose signing keys are defective is left out completely: single keys are never dropped,
 * because a revocation could get lost. Values that decode but make no sense are refused where they are used.
 */
internal object PluginRegistryIndexParser {
    private const val MAX_WARNINGS = 20
    private const val MAX_REASON_LENGTH = 160
    private const val MAX_NAME_LENGTH = 80

    private val json = Json { ignoreUnknownKeys = true }

    @Serializable
    private class RawIndex(
        val schemaVersion: Int = 1,
        val baseUrl: String = PluginRegistryClient.DEFAULT_BASE_URL,
        val plugins: List<JsonElement> = emptyList(),
    )

    private class Warnings {
        private val kept = mutableListOf<String>()
        private var dropped = 0

        fun add(warning: () -> String) {
            if (kept.size < MAX_WARNINGS) kept += warning() else dropped++
        }

        fun toList(): List<String> = if (dropped == 0) kept.toList() else kept + "… and $dropped more"
    }

    /** What was skipped, complete and by raw id, unlike the capped and sanitised [Warnings]. */
    private class Skips {
        private val entriesById = mutableMapOf<String, Int>()
        private var entriesWithoutId = 0
        private val releaseIds = mutableSetOf<String>()
        private var total = 0

        fun entry(id: String?) {
            if (id == null) entriesWithoutId++ else entriesById.merge(id, 1, Int::plus)
            total++
        }

        fun releases(
            id: String?,
            count: Int,
        ) {
            if (count == 0) return
            if (id != null) releaseIds += id
            total += count
        }

        fun build() =
            RegistrySkips(
                entriesById = entriesById.toMap(),
                entriesWithoutId = entriesWithoutId,
                releaseIds = releaseIds.toSet(),
                total = total,
            )
    }

    /** @throws PluginRegistryException if the document itself is not a registry index */
    fun parse(text: String): PluginRegistryIndex =
        try {
            val raw = json.decodeFromString(RawIndex.serializer(), text)
            val warnings = Warnings()
            val skips = Skips()
            val entries =
                raw.plugins.mapIndexedNotNull {
                    index,
                    element,
                    ->
                    entry(element = element, position = index + 1, warnings = warnings, skips = skips)
                }
            PluginRegistryIndex(
                schemaVersion = raw.schemaVersion,
                baseUrl = raw.baseUrl,
                plugins = entries,
                warnings = warnings.toList(),
            ).also { it.skips = skips.build() }
        } catch (e: IllegalArgumentException) {
            // Covers SerializationException. Its message can carry the document.
            throw PluginRegistryException(message = "Failed to parse registry index: the document is not a registry index")
        } catch (e: StackOverflowError) {
            throw PluginRegistryException(message = "Failed to parse registry index: nested too deeply")
        }

    private fun entry(
        element: JsonElement,
        position: Int,
        warnings: Warnings,
        skips: Skips,
    ): PluginRegistryEntry? {
        val source = element as? JsonObject
        val id = text(source?.get("id"))
        val rawId = (source?.get("id") as? JsonPrimitive)?.takeIf { it.isString }?.content?.takeIf { it.isNotEmpty() }

        fun skipped(reason: String): PluginRegistryEntry? {
            warnings.add { "Registry entry $position ('$id') was skipped: $reason" }
            skips.entry(rawId)
            return null
        }

        if (source == null) return skipped("it is not a JSON object")
        return try {
            val releases = source["releases"]
            var skippedReleases = 0
            val cleaned =
                when (releases) {
                    null -> source
                    is JsonArray -> {
                        val readable = readableReleases(releases = releases, id = id, warnings = warnings)
                        skippedReleases = releases.size - readable.size
                        JsonObject(source + ("releases" to readable))
                    }
                    else -> return skipped("'releases' is not an array")
                }
            val decoded = json.decodeFromJsonElement(PluginRegistryEntry.serializer(), cleaned)
            // Counted only for an entry that stays, otherwise the entry would count twice.
            skips.releases(id = rawId, count = skippedReleases)
            decoded
        } catch (e: IllegalArgumentException) {
            skipped(reasonOf(e))
        }
    }

    private fun readableReleases(
        releases: JsonArray,
        id: String,
        warnings: Warnings,
    ): JsonArray =
        JsonArray(
            releases.filterIndexed { index, release ->
                try {
                    json.decodeFromJsonElement(PluginRelease.serializer(), release)
                    true
                } catch (e: IllegalArgumentException) {
                    val version = text((release as? JsonObject)?.get("version"))
                    warnings.add {
                        "Registry entry '$id': release '$version' (position ${index + 1}) was skipped: ${reasonOf(e)}"
                    }
                    false
                }
            },
        )

    private fun text(element: JsonElement?): String {
        val value = (element as? JsonPrimitive)?.takeIf { it.isString }?.content ?: return "?"
        return PluginDisplayText.sanitize(raw = value, maxLength = MAX_NAME_LENGTH)
    }

    /** The first line only, without the excerpt of the document that kotlinx appends. */
    private fun reasonOf(e: IllegalArgumentException): String {
        val line =
            e.message
                .orEmpty()
                .substringBefore('\n')
                .substringBefore("JSON input")
        return PluginDisplayText.sanitize(raw = line, maxLength = MAX_REASON_LENGTH)
    }
}
