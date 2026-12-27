package dev.kuml.uml

import kotlinx.serialization.KSerializer
import kotlinx.serialization.descriptors.SerialDescriptor
import kotlinx.serialization.encoding.Decoder
import kotlinx.serialization.encoding.Encoder
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonDecoder
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/**
 * Reads the JSON format of [UmlInstanceSpecification] from before UML-0054 and lifts it to the current one:
 * `classifierId` / `classifierName` become one-element `classifierIds` / `classifierNames` (an empty name or id
 * becomes an empty list), and a slot's `value` becomes `values = [value]`. Writing always produces the current
 * format, so a file in the old format is not byte-identical after a rewrite. This is the only intended format
 * change of conformance wave 23.
 *
 * It wraps the generated serializer under the same serial name, so it can stand in for it in the polymorphic
 * registration of [UmlSerializersModule].
 */
public object UmlInstanceSpecificationSerializer : KSerializer<UmlInstanceSpecification> {
    private val delegate: KSerializer<UmlInstanceSpecification> = UmlInstanceSpecification.serializer()

    override val descriptor: SerialDescriptor = delegate.descriptor

    override fun serialize(
        encoder: Encoder,
        value: UmlInstanceSpecification,
    ): Unit = delegate.serialize(encoder, value)

    /**
     * The polymorphic registration has already consumed the class discriminator, but a JSON tree read here still
     * holds it, and the generated serializer rejects it as an unknown key; it is removed first.
     */
    override fun deserialize(decoder: Decoder): UmlInstanceSpecification {
        val input = decoder as? JsonDecoder ?: return delegate.deserialize(decoder)
        val discriminator = input.json.configuration.classDiscriminator
        val tree = input.decodeJsonElement()
        val stripped = if (tree is JsonObject) JsonObject(tree - discriminator) else tree
        return input.json.decodeFromJsonElement(UmlInstanceSpecification.serializer(), transformDeserialize(stripped))
    }

    private fun transformDeserialize(element: JsonElement): JsonElement {
        val source = element as? JsonObject ?: return element
        if ("classifierId" !in source && "classifierName" !in source && source["slots"] == null) return element
        val result = source.toMutableMap()
        result.liftSingle(old = "classifierId", new = "classifierIds")
        result.liftSingle(old = "classifierName", new = "classifierNames")
        (source["slots"] as? JsonArray)?.let { slots ->
            result["slots"] =
                JsonArray(
                    slots.map { slot ->
                        val obj = slot as? JsonObject ?: return@map slot
                        if ("value" !in obj) return@map slot
                        val migrated = obj.toMutableMap()
                        migrated["values"] = JsonArray(listOf(migrated.remove("value")!!))
                        JsonObject(migrated)
                    },
                )
        }
        return JsonObject(result)
    }

    private fun MutableMap<String, JsonElement>.liftSingle(
        old: String,
        new: String,
    ) {
        val value = remove(old) ?: return
        if (new in this) return
        val empty = (value as? JsonPrimitive)?.takeIf { it.isString }?.content?.isEmpty() == true
        this[new] = JsonArray(if (empty) emptyList() else listOf(value))
    }
}
