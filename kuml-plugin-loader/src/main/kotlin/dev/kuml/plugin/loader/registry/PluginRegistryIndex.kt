package dev.kuml.plugin.loader.registry

import kotlinx.serialization.Serializable
import kotlinx.serialization.Transient

/**
 * Full parsed representation of `plugins/index.json`.
 *
 * `copy` does not carry over what was skipped while reading (see [skippedCount]), because that is not part of
 * the constructor.
 */
@Serializable
public data class PluginRegistryIndex(
    val schemaVersion: Int = 1,
    val baseUrl: String = "https://plugins.kuml.dev",
    val plugins: List<PluginRegistryEntry> = emptyList(),
    /** What was left out while reading the index; not part of the document. */
    @Transient val warnings: List<String> = emptyList(),
) {
    /** What the parser left out, by raw id. Set by the parser only, before the index is handed out. */
    @Transient
    internal var skips: RegistrySkips = RegistrySkips.NONE

    // Built once: asking for every entry must not be quadratic in the size of the index.
    private val countsById: Map<String, Int> by lazy { plugins.groupingBy { it.id }.eachCount() }

    /** Number of entries and releases that could not be read. Unlike [warnings] it is not capped. */
    public val skippedCount: Int get() = skips.total

    /** How many readable entries have the id [id]. */
    internal fun readableCount(id: String): Int = countsById[id] ?: 0

    /** Find a plugin by its ID. */
    public fun find(id: String): PluginRegistryEntry? = plugins.firstOrNull { it.id == id }

    /** Filter by category (exact match, case-sensitive). */
    public fun byCategory(category: String): List<PluginRegistryEntry> = plugins.filter { it.category == category }

    /**
     * Case-insensitive substring search across [PluginRegistryEntry.id], [PluginRegistryEntry.name]
     * and [PluginRegistryEntry.category].
     *
     * A blank or empty [query] returns all plugins.
     */
    public fun search(query: String): List<PluginRegistryEntry> {
        val q = query.trim().lowercase()
        if (q.isEmpty()) return plugins
        return plugins.filter {
            it.id.lowercase().contains(q) ||
                it.name.lowercase().contains(q) ||
                it.category.lowercase().contains(q)
        }
    }
}

/**
 * What could not be read in the registry index. Ids are raw, not sanitised.
 *
 * @param entriesById      skipped entries per id
 * @param entriesWithoutId skipped entries without a readable id
 * @param releaseIds       ids of readable entries that have skipped releases
 * @param total            skipped entries plus skipped releases
 */
internal class RegistrySkips(
    val entriesById: Map<String, Int>,
    val entriesWithoutId: Int,
    val releaseIds: Set<String>,
    val total: Int,
) {
    companion object {
        val NONE = RegistrySkips(entriesById = emptyMap(), entriesWithoutId = 0, releaseIds = emptySet(), total = 0)
    }
}
