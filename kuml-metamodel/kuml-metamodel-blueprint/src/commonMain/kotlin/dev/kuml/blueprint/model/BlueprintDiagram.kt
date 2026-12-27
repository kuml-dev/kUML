package dev.kuml.blueprint.model

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * A named diagram view (projection) over a [BlueprintModel].
 *
 * Two concrete views share one metamodel:
 * - [JourneyDiagram] — slim Journey Map (Customer layer + emotion curve).
 * - [BlueprintDiagramFull] — full Service Blueprint (4 layers + 3 lines).
 *
 * V3.1.21
 */
@Serializable
public sealed interface BlueprintDiagram {
    public val name: String
    public val elementIds: List<String>

    /** Diagram-level `layout { }` hints (PAL wave 2B); `null` if none. The Service Blueprint grid ignores them (W001). */
    public val layout: dev.kuml.core.model.layout.LayoutSpec?

    /** Display texts (swimlane headers, line captions, tooltips); English by default (PAL wave 2G-c). */
    public val labels: BlueprintLabels
}

/**
 * Journey-Map view: by default only the Customer-Actions layer plus the
 * emotion curve. Empty [elementIds] means the whole model is projected.
 *
 * V3.1.21
 */
@Serializable
@SerialName("JourneyDiagram")
public data class JourneyDiagram(
    override val name: String,
    val visibleLayers: Set<BlueprintLayer> = setOf(BlueprintLayer.CUSTOMER_ACTIONS),
    val showEmotionCurve: Boolean = true,
    override val elementIds: List<String> = emptyList(),
    override val layout: dev.kuml.core.model.layout.LayoutSpec? = null,
    override val labels: BlueprintLabels = BlueprintLabels.ENGLISH,
) : BlueprintDiagram

/**
 * Service-Blueprint view: all four layers and all three separator lines by
 * default. Empty [elementIds] means the whole model is projected.
 *
 * V3.1.21
 */
@Serializable
@SerialName("BlueprintDiagramFull")
public data class BlueprintDiagramFull(
    override val name: String,
    val visibleLayers: Set<BlueprintLayer> = BlueprintLayer.entries.toSet(),
    val showLines: Set<BlueprintLine> = BlueprintLine.entries.toSet(),
    val showEmotionCurve: Boolean = false,
    override val elementIds: List<String> = emptyList(),
    override val layout: dev.kuml.core.model.layout.LayoutSpec? = null,
    override val labels: BlueprintLabels = BlueprintLabels.ENGLISH,
) : BlueprintDiagram
