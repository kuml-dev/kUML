package dev.kuml.layout.bridge

import dev.kuml.core.model.ActivityDiagramConfig
import dev.kuml.core.model.ActivityOrientation
import dev.kuml.core.model.DiagramType
import dev.kuml.core.model.KumlDiagram
import dev.kuml.core.model.KumlMetaValue
import dev.kuml.core.model.StateDiagramConfig
import dev.kuml.core.model.StateDiagramOrientation
import dev.kuml.core.model.layout.LayoutMetaKeys
import dev.kuml.layout.DiagramKind
import dev.kuml.layout.KumlLayoutEngine
import dev.kuml.layout.LayoutDirection
import dev.kuml.layout.LayoutEngineId
import dev.kuml.layout.LayoutEngineRegistry
import dev.kuml.layout.LayoutHints
import dev.kuml.layout.Spacing
import dev.kuml.uml.GeneralizationSets
import dev.kuml.uml.UmlClassifier

/**
 * UML-0024: the one derivation of layout settings of a UML diagram, used by every render path, so the same
 * script gives the same layout everywhere.
 *
 * @property hints base hints for [LayoutSpecRunner]; the diagram's `layout { }` block is NOT applied to them,
 *   the runner does that itself.
 * @property sizeProvider content-aware sizes, built for the flow direction the spec results in.
 */
public class DiagramLayoutSetup private constructor(
    public val hints: LayoutHints,
    public val sizeProvider: SizeProvider,
    public val engineId: LayoutEngineId,
    public val specKind: SpecDiagramKind,
    private val diagramKind: DiagramKind,
    private val engineOverride: String?,
    private val metadataEngine: String?,
) {
    /** `true` when neither an override nor diagram metadata names an engine. */
    public val isDefaultEngine: Boolean get() = engineOverride == null && metadataEngine == null

    /**
     * Resolves [engineId] in [LayoutEngineRegistry]; the caller registers the providers.
     *
     * @throws IllegalStateException when the requested engine is not registered.
     */
    public fun engine(): KumlLayoutEngine =
        when {
            engineOverride != null ->
                LayoutEngineRegistry.get(engineId)
                    ?: error(
                        "Layout engine '$engineOverride' not found. Available: ${LayoutEngineRegistry.ids().map { it.value }}",
                    )
            metadataEngine != null ->
                LayoutEngineRegistry.get(engineId)
                    ?: error("Layout engine '$metadataEngine' (from diagram metadata) not found.")
            else ->
                LayoutEngineRegistry.pickFor(kind = diagramKind, preferredEngineId = engineId)
                    ?: error("No layout engine available for diagram kind $diagramKind.")
        }

    /** Layout graph of [diagram] with these sizes, laid out by [engine] with the diagram's `layout { }` applied. */
    public fun layout(
        diagram: KumlDiagram,
        engine: KumlLayoutEngine = engine(),
    ): SpecLayoutOutcome =
        LayoutSpecRunner.layout(
            engine = engine,
            graph = UmlLayoutBridge.toLayoutGraph(diagram = diagram, sizeProvider = sizeProvider),
            hints = hints,
            spec = diagram.layout,
            kind = specKind,
            diagramName = diagram.name,
        )

    public companion object {
        private const val DEFAULT_ENGINE = "elk.layered"

        /** @param engineOverride engine named by the caller (`--layout`); `null` or `"auto"` = none. */
        public fun derive(
            diagram: KumlDiagram,
            base: LayoutHints = LayoutHints.DEFAULT,
            engineOverride: String? = null,
        ): DiagramLayoutSetup {
            val mergeEdges = (diagram.metadata[LayoutMetaKeys.MERGE_EDGES] as? KumlMetaValue.Flag)?.value
            val direction =
                when (val config = diagram.config) {
                    is ActivityDiagramConfig ->
                        LayoutDirection.LeftToRight.takeIf { config.orientation == ActivityOrientation.LEFT_RIGHT }
                    is StateDiagramConfig ->
                        LayoutDirection.LeftToRight.takeIf { config.orientation == StateDiagramOrientation.LEFT_RIGHT }
                    else -> null
                }
            // State machines pack many transition labels around shared states, so they get much more room.
            val spacing =
                if (diagram.type == DiagramType.STATE) {
                    Spacing(nodeToNode = 110f, edgeToEdge = 56f, groupPadding = 28f, layerToLayer = 130f)
                } else {
                    base.spacing
                }
            val hints =
                base.copy(
                    mergeEdges = mergeEdges ?: base.mergeEdges,
                    spacing = spacing,
                    direction = direction ?: base.direction,
                    // Sequence diagrams are the one type where declaration order carries meaning.
                    preserveNodeOrder = diagram.type == DiagramType.SEQUENCE,
                )
            // The spec's flow direction decides where edges dock, so it sizes the boxes and the layer gap too.
            val flow = LayoutSpecRunner.hintsWith(base = hints, spec = diagram.layout).direction
            val labelGap = generalizationSetLabelGap(diagram = diagram, direction = flow)
            val spaced =
                if (labelGap > 0f &&
                    !(hints.spacing.layerToLayer >= labelGap)
                ) {
                    hints.copy(spacing = hints.spacing.copy(layerToLayer = labelGap))
                } else {
                    hints
                }
            val override = engineOverride?.takeIf { it != "auto" }
            val metadataEngine = (diagram.metadata[LayoutMetaKeys.ENGINE] as? KumlMetaValue.Text)?.value
            return DiagramLayoutSetup(
                hints = spaced,
                sizeProvider = UmlContentSizeProvider(diagram = diagram, layoutDirection = flow),
                engineId = normaliseEngineId(override ?: metadataEngine ?: DEFAULT_ENGINE),
                specKind = SpecDiagramKinds.of(diagram.type),
                diagramKind = diagramKindOf(diagram.type),
                engineOverride = override,
                metadataEngine = metadataEngine.takeIf { override == null },
            )
        }

        /**
         * Layer gap a class diagram with a horizontal flow needs so that generalization set labels fit between the
         * layers; `0` when there is nothing to make room for (vertical flows have enough height).
         */
        private fun generalizationSetLabelGap(
            diagram: KumlDiagram,
            direction: LayoutDirection,
        ): Float {
            val horizontal = direction == LayoutDirection.LeftToRight || direction == LayoutDirection.RightToLeft
            if (diagram.type != DiagramType.CLASS || !horizontal) return 0f
            val names = diagram.elements.filterIsInstance<UmlClassifier>().associate { it.id to it.name }
            val setLines =
                GeneralizationSets
                    .setsOf(diagram.elements)
                    .flatMap { GeneralizationSets.labelLines(set = it, powertypeName = it.powertypeId?.let(names::get)) }
            val arrowLabels = GeneralizationSets.generalizationsById(diagram.elements).values.mapNotNull(GeneralizationSets::memberLabel)
            val longest = (setLines + arrowLabels).maxOfOrNull { it.length } ?: return 0f
            return longest * SET_LABEL_CHAR_PX + SET_LABEL_STEM_PX
        }

        private const val SET_LABEL_CHAR_PX = 5.4f
        private const val SET_LABEL_STEM_PX = 90f

        /** Maps the short forms `elk` and `grid` to engine IDs. */
        public fun normaliseEngineId(raw: String): LayoutEngineId =
            LayoutEngineId(
                when (raw) {
                    "elk" -> DEFAULT_ENGINE
                    "grid" -> "kuml.grid"
                    else -> raw
                },
            )

        public fun diagramKindOf(type: DiagramType): DiagramKind =
            when (type) {
                DiagramType.CLASS -> DiagramKind.UmlClass
                DiagramType.COMPONENT -> DiagramKind.UmlComponent
                DiagramType.USE_CASE -> DiagramKind.UmlUseCase
                DiagramType.STATE -> DiagramKind.UmlState
                DiagramType.SEQUENCE -> DiagramKind.UmlSequence
                else -> DiagramKind.Generic
            }
    }
}
