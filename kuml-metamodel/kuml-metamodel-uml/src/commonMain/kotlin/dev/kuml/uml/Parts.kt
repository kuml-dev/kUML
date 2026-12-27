package dev.kuml.uml

import dev.kuml.core.model.KumlMetaValue
import kotlinx.serialization.EncodeDefault
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.Serializable

/**
 * A part of a structured class (UML-0009): a typed, composite property that is drawn as a nested box.
 *
 * @property id Unique within the model, usually `"Class::name"`.
 * @property name Role name; empty for an anonymous part.
 * @property type Type of the part. The type is never expanded.
 * @property multiplicity Number of instances; the default `1..1` is not drawn.
 */
@Serializable
@OptIn(ExperimentalSerializationApi::class)
public data class UmlPart(
    val id: String,
    @EncodeDefault(EncodeDefault.Mode.NEVER) val name: String = "",
    val type: UmlTypeRef,
    @EncodeDefault(EncodeDefault.Mode.NEVER) val multiplicity: Multiplicity = Multiplicity(),
    @EncodeDefault(EncodeDefault.Mode.NEVER) val metadata: Map<String, KumlMetaValue> = emptyMap(),
)

/** `name : Type [multiplicity]`, or `: Type` for an anonymous part. Shared by size provider and renderers. */
public fun partLabel(part: UmlPart): String {
    val head = if (part.name.isEmpty()) ": ${part.type.name}" else "${part.name} : ${part.type.name}"
    val multiplicity = multiplicityLabel(multiplicity = part.multiplicity, explicit = false)
    return if (multiplicity == null) head else "$head [$multiplicity]"
}
