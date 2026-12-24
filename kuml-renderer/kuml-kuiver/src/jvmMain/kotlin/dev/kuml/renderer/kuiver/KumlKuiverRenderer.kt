package dev.kuml.renderer.kuiver

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import com.dk.kuiver.rememberKuiverViewerState
import com.dk.kuiver.renderer.KuiverViewer
import com.dk.kuiver.renderer.KuiverViewerConfig
import dev.kuml.c4.model.C4Diagram
import dev.kuml.c4.model.C4Model
import dev.kuml.core.model.ClassDiagramConfig
import dev.kuml.core.model.KumlDiagram
import dev.kuml.layout.LayoutResult
import dev.kuml.layout.bridge.uml.UmlActivityFrameGeometry
import dev.kuml.renderer.kuiver.uml.UmlActivityFrameNode
import dev.kuml.renderer.kuiver.uml.UmlActivityLaneNode
import dev.kuml.renderer.kuiver.uml.UmlActivityRegionNode
import dev.kuml.renderer.kuiver.uml.UmlInterruptBoltNode
import dev.kuml.renderer.kuiver.uml.UmlStructuredNodeFrame
import dev.kuml.renderer.theme.KumlTheme
import dev.kuml.renderer.theme.PlainTheme
import dev.kuml.uml.UmlActivity
import dev.kuml.uml.UmlActivityEdge
import dev.kuml.uml.UmlInheritedMembers
import dev.kuml.uml.operationDetailLines

/**
 * Renders a kUML diagram with a pre-computed [LayoutResult] using Compose Multiplatform
 * via the [Kuiver](https://github.com/justdeko/kuiver) graph viewer.
 *
 * Two overloads are provided — one for UML ([KumlDiagram]) and one for C4 ([C4Diagram]).
 * Both accept the same [theme] and [modifier] parameters.
 *
 * The renderer is headless-capable: it does not require a dedicated `KuiverViewerState`
 * with pan/zoom interaction. Callers that need interactive pan/zoom should wrap the
 * output in their own `KuiverViewer` + `rememberKuiverViewerState` (see follow-up
 * ticket `kuml-widget-compose`).
 *
 * **Deviation from spec:** `KuiverViewer` unconditionally requires a `KuiverViewerState`.
 * We construct one internally via `rememberKuiverViewerState` with a
 * `LayoutConfig.Custom` provider that reproduces the `LayoutResult` positions —
 * effectively a no-op layout pass. This keeps the renderer API clean while satisfying
 * the Kuiver API constraint.
 *
 * Example:
 * ```kotlin
 * val layoutResult = elkEngine.layout(layoutGraph)
 * KumlKuiverRenderer.Render(diagram, layoutResult, PlainTheme)
 * ```
 *
 * @see dev.kuml.renderer.theme.PlainTheme the V1 default theme
 * @see dev.kuml.renderer.kuiver.KuiverGraphAdapter
 */
public object KumlKuiverRenderer {
    /**
     * Renders a [KumlDiagram] (UML) with a pre-computed [layoutResult].
     *
     * Node and edge Composables are dispatched via [NodeContentDispatcher] and
     * [EdgeContentDispatcher] respectively.
     *
     * @param diagram the UML diagram — provides the element list for node dispatch
     * @param layoutResult positions and dimensions produced by any [dev.kuml.layout.KumlLayoutEngine]
     * @param theme visual theme; defaults to [PlainTheme]
     * @param modifier Compose modifier applied to the viewer container
     */
    @Composable
    public fun Render(
        diagram: KumlDiagram,
        layoutResult: LayoutResult,
        theme: KumlTheme = PlainTheme,
        modifier: Modifier = Modifier,
    ) {
        // Wave D8: the actions owned by action input pins are not drawn; the pins show their expression.
        @Suppress("NAME_SHADOWING")
        val diagram =
            remember(diagram) {
                dev.kuml.layout.bridge.UmlEmbeddedActionView
                    .apply(diagram)
            }

        // UML-0081: with an activity the frames and parameter nodes are placed as in the SVG and LaTeX output.
        val frameFit =
            remember(diagram, layoutResult) {
                if (diagram.elements.any { it is UmlActivity }) {
                    UmlActivityFrameGeometry.fitAuto(
                        layout = layoutResult,
                        elements = diagram.elements,
                        padding = 0f,
                        frameInsetPx = 0f,
                        layoutSpec = diagram.layout,
                    )
                } else {
                    null
                }
            }
        val effectiveLayout = frameFit?.layout ?: layoutResult
        val frames = frameFit?.plans.orEmpty()
        val frameIndex = remember(frames) { KuiverActivityFrames.index(frames) }
        val laneIndex = remember(frames) { KuiverActivityFrames.laneIndex(frames) }
        val regionIndex = remember(frames) { KuiverActivityFrames.regionIndex(frames) }
        val structuredIndex = remember(frames) { KuiverActivityFrames.structuredIndex(frames) }
        val boltIndex = remember(frames) { KuiverActivityFrames.boltIndex(frames) }
        val activityParameters = remember(diagram) { KuiverActivityFrames.parameters(diagram.elements) }
        // UML-0083: the activities by ID, for the name a call behavior action shows.
        val activitiesById =
            remember(diagram) {
                dev.kuml.uml.ActivityFrames
                    .activitiesById(diagram.elements)
            }
        // UML-0087: activity edges carry the element ID as edge ID, so their endpoints are passed on explicitly.
        val activityEdges = remember(diagram) { diagram.elements.filterIsInstance<UmlActivityEdge>() }
        val activityEdgeEndpoints = remember(activityEdges) { activityEdges.associate { it.id to (it.sourceId to it.targetId) } }
        val activityEdgeByEnds = remember(activityEdges) { activityEdges.reversed().associateBy { it.sourceId to it.targetId } }
        val kuiver = KuiverGraphAdapter.toKuiver(layoutResult = effectiveLayout, frames = frames, edgeEndpoints = activityEdgeEndpoints)
        val layoutConfig = KuiverGraphAdapter.layoutConfig(layoutResult = effectiveLayout, frames = frames)
        val state =
            rememberKuiverViewerState(
                initialKuiver = kuiver,
                layoutConfig = layoutConfig,
            )

        // Build a quick lookup: Kuiver node ID → KumlElement
        val elementIndex = diagram.elements.associateBy { it.id }
        // UML-0010: only class diagrams carry the option.
        val showVisibility = (diagram.config as? ClassDiagramConfig)?.showVisibility ?: true
        // UML-0016: one resolver per diagram, only when the switch is on.
        val inherited =
            if ((diagram.config as? ClassDiagramConfig)?.showInheritedMembers == true) {
                UmlInheritedMembers.forRoots(diagram.elements)
            } else {
                null
            }

        // UML-0050: parameter sets and methods under the operations; on unless the class diagram turns it off.
        val operationDetails: (dev.kuml.uml.UmlOperation) -> List<String> =
            if ((diagram.config as? ClassDiagramConfig)?.showOperationDetails == false) {
                { emptyList() }
            } else {
                val behaviorName = dev.kuml.uml.behaviorNameResolver(diagram.elements)
                ({ op -> op.operationDetailLines(behaviorName) })
            }

        KuiverViewer(
            state = state,
            modifier = modifier,
            config =
                KuiverViewerConfig(
                    showDebugBounds = false,
                    fitToContent = false,
                ),
            nodeContent = { kuiverNode ->
                val framePlan = KuiverActivityFrames.lookup(kuiverNodeId = kuiverNode.id, index = frameIndex)
                val lane = KuiverActivityFrames.lookupLane(kuiverNodeId = kuiverNode.id, index = laneIndex)
                val element = elementIndex[kuiverNode.id]
                if (framePlan != null) {
                    UmlActivityFrameNode(plan = framePlan, theme = theme)
                } else if (lane != null) {
                    UmlActivityLaneNode(lane = lane.lane, theme = theme)
                } else if (KuiverActivityFrames.lookupRegion(kuiverNodeId = kuiverNode.id, index = regionIndex) != null) {
                    UmlActivityRegionNode(
                        region = KuiverActivityFrames.lookupRegion(kuiverNodeId = kuiverNode.id, index = regionIndex)!!,
                        theme = theme,
                    )
                } else if (KuiverActivityFrames.lookupBolt(kuiverNodeId = kuiverNode.id, index = boltIndex) != null) {
                    UmlInterruptBoltNode()
                } else if (structuredIndex[kuiverNode.id] != null) {
                    UmlStructuredNodeFrame(band = structuredIndex.getValue(kuiverNode.id), theme = theme)
                } else if (element != null) {
                    NodeContentDispatcher.render(
                        element = element,
                        theme = theme,
                        showVisibility = showVisibility,
                        inherited = inherited,
                        operationDetails = operationDetails,
                        parameters = activityParameters,
                        activitiesById = activitiesById,
                    )
                } else {
                    GenericFallbackNode(
                        element =
                            object : dev.kuml.core.model.KumlElement {
                                override val id = kuiverNode.id
                                override val metadata = emptyMap<String, dev.kuml.core.model.KumlMetaValue>()
                            },
                        theme = theme,
                    )
                }
            },
            edgeContent = { kuiverEdge, sourceOffset, targetOffset ->
                // Edge IDs encode "sourceId--targetId"; look up the relationship by ID
                // from the diagram if present. Fall back to a generic edge otherwise.
                val rel =
                    diagram.elements
                        .filterIsInstance<dev.kuml.core.model.KumlElement>()
                        .find { it.id == kuiverEdge.fromId + "--" + kuiverEdge.toId }
                        ?: activityEdgeByEnds[kuiverEdge.fromId to kuiverEdge.toId]
                if (rel != null) {
                    EdgeContentDispatcher.render(
                        relationship = rel,
                        kuiverEdge = kuiverEdge,
                        source = sourceOffset,
                        target = targetOffset,
                        theme = theme,
                    )
                } else {
                    GenericFallbackEdge(source = sourceOffset, target = targetOffset, theme = theme)
                }
            },
        )
    }

    /**
     * Renders a [C4Diagram] with a pre-computed [layoutResult].
     *
     * Elements are resolved from the [model] registry by ID.
     *
     * @param diagram the C4 diagram — provides the element-ID list for node dispatch
     * @param model the root C4 model; element lookup is performed here
     * @param layoutResult positions and dimensions produced by any [dev.kuml.layout.KumlLayoutEngine]
     * @param theme visual theme; defaults to [PlainTheme]
     * @param modifier Compose modifier applied to the viewer container
     */
    @Composable
    public fun Render(
        diagram: C4Diagram,
        model: C4Model,
        layoutResult: LayoutResult,
        theme: KumlTheme = PlainTheme,
        modifier: Modifier = Modifier,
    ) {
        val kuiver = KuiverGraphAdapter.toKuiver(layoutResult = layoutResult)
        val layoutConfig = KuiverGraphAdapter.layoutConfig(layoutResult = layoutResult)
        val state =
            rememberKuiverViewerState(
                initialKuiver = kuiver,
                layoutConfig = layoutConfig,
            )

        // Build lookup: element ID → C4Element
        val elementIndex = model.elements.associateBy { it.id }
        val relationshipIndex = model.relationships.associateBy { it.id }

        KuiverViewer(
            state = state,
            modifier = modifier,
            config =
                KuiverViewerConfig(
                    showDebugBounds = false,
                    fitToContent = false,
                ),
            nodeContent = { kuiverNode ->
                val element = elementIndex[kuiverNode.id]
                if (element != null) {
                    NodeContentDispatcher.render(element = element, theme = theme)
                } else {
                    GenericFallbackNode(
                        element =
                            object : dev.kuml.core.model.KumlElement {
                                override val id = kuiverNode.id
                                override val metadata = emptyMap<String, dev.kuml.core.model.KumlMetaValue>()
                            },
                        theme = theme,
                    )
                }
            },
            edgeContent = { kuiverEdge, sourceOffset, targetOffset ->
                val rel = relationshipIndex[kuiverEdge.fromId + "--" + kuiverEdge.toId]
                if (rel != null) {
                    EdgeContentDispatcher.render(
                        relationship = rel,
                        kuiverEdge = kuiverEdge,
                        source = sourceOffset,
                        target = targetOffset,
                        theme = theme,
                    )
                } else {
                    GenericFallbackEdge(source = sourceOffset, target = targetOffset, theme = theme)
                }
            },
        )
    }
}
