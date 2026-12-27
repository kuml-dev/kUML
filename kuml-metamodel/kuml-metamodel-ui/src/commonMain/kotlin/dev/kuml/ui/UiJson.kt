package dev.kuml.ui

import kotlinx.serialization.json.Json

/**
 * JSON form of a [UiModel]. Defaults and nulls are always written, so the JSON holds the fully
 * resolved model. Polymorphism uses the `@type` discriminator with stable short names.
 */
public object UiJson {
    /** The configured JSON instance. Not pretty-printed, so output is deterministic. */
    public val json: Json =
        Json {
            encodeDefaults = true
            explicitNulls = true
            classDiscriminator = "@type"
        }

    /** Encodes [model] to JSON text. */
    public fun encode(model: UiModel): String = json.encodeToString(UiModel.serializer(), model)

    /** Decodes JSON text to a [UiModel]; throws on unknown discriminators or unsupported schema versions. */
    public fun decode(text: String): UiModel = json.decodeFromString(UiModel.serializer(), text)
}
