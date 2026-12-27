package dev.kuml.erm.model

import dev.kuml.core.model.KumlMetaValue
import kotlinx.serialization.Serializable

/**
 * Top-level container for an Entity-Relationship Model.
 *
 * The model is the single source of truth; [diagrams] are projections that
 * select which entities/relationships/views/indexes are visible and in which
 * [ErmNotation].
 *
 * V3.4.1
 */
@Serializable
public data class ErmModel(
    val name: String,
    val entities: List<ErmEntity> = emptyList(),
    val relationships: List<ErmRelationship> = emptyList(),
    val views: List<ErmView> = emptyList(),
    val diagrams: List<ErmDiagram> = emptyList(),
    /**
     * IDEF1X category (subtype) clusters (V3.4.5). Default `emptyList()` keeps
     * older serialized [ErmModel] payloads (without this field) decodable
     * through `ExtractedDiagramCodec`'s IPC boundary.
     */
    val categories: List<ErmCategory> = emptyList(),
    val metadata: Map<String, KumlMetaValue> = emptyMap(),
    /** Free-text notes; an ERM diagram always shows the whole model, so all notes are shown. */
    val notes: List<ErmNote> = emptyList(),
    /** Anchor links from [notes] to entities / views. */
    val noteLinks: List<ErmNoteLink> = emptyList(),
) {
    /** Looks up an entity by id. */
    public fun entityById(id: String): ErmEntity? = entities.firstOrNull { it.id == id }

    /** Looks up a category by id. */
    public fun categoryById(id: String): ErmCategory? = categories.firstOrNull { it.id == id }

    /** All categories where [entityId] is either the supertype or one of the subtypes. */
    public fun categoriesOf(entityId: String): List<ErmCategory> =
        categories.filter { it.supertypeEntityId == entityId || entityId in it.subtypeEntityIds }

    /** Looks up an attribute by id across all entities. */
    public fun attributeById(id: String): ErmAttribute? =
        entities.firstNotNullOfOrNull { entity -> entity.attributes.firstOrNull { it.id == id } }

    /** Looks up an index by id across all entities. */
    public fun indexById(id: String): ErmIndex? = entities.firstNotNullOfOrNull { entity -> entity.indexes.firstOrNull { it.id == id } }

    /** Looks up a check constraint by id across all entities. */
    public fun checkById(id: String): ErmCheckConstraint? =
        entities.firstNotNullOfOrNull { entity -> entity.checks.firstOrNull { it.id == id } }

    /** Looks up a view by id. */
    public fun viewById(id: String): ErmView? = views.firstOrNull { it.id == id }

    /** Looks up a relationship by id. */
    public fun relationshipById(id: String): ErmRelationship? = relationships.firstOrNull { it.id == id }

    /**
     * Looks up any ERM element by id — entities, their nested attributes,
     * indexes, and check constraints, plus model-level relationships,
     * views, and IDEF1X categories.
     */
    public fun elementById(id: String): ErmElement? =
        entities.firstOrNull { it.id == id }
            ?: attributeById(id)
            ?: indexById(id)
            ?: checkById(id)
            ?: relationships.firstOrNull { it.id == id }
            ?: views.firstOrNull { it.id == id }
            ?: categoryById(id)
            ?: notes.firstOrNull { it.id == id }
            ?: noteLinks.firstOrNull { it.id == id }

    /** All relationships with an end (source or target) on the given entity. */
    public fun relationshipsOf(entityId: String): List<ErmRelationship> =
        relationships.filter { it.sourceEntityId == entityId || it.targetEntityId == entityId }

    /** Ids a note may be anchored to: entities and views. */
    public fun anchorableIds(): Set<String> = (entities.map { it.id } + views.map { it.id }).toSet()

    /** The first declared diagram, or `null` if none was declared. */

    public fun firstDiagramOrNull(): ErmDiagram? = diagrams.firstOrNull()
}
