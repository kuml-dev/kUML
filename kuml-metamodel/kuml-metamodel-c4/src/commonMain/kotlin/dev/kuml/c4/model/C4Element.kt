package dev.kuml.c4.model

import dev.kuml.core.model.KumlElement
import kotlinx.serialization.Serializable

/**
 * Sealed interface for all C4 model elements.
 *
 * Exhaustive `when` expressions are possible when processing C4 models.
 * Extends the open [KumlElement] core interface from kuml-core-model.
 */
@Serializable
public sealed interface C4Element : KumlElement {
    public val name: String
    public val description: String?
}

// ── Type alias for element IDs ────────────────────────────────────────────

public typealias ElementId = String
