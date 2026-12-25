package dev.kuml.layout.bridge.bpmn

import dev.kuml.bpmn.model.BpmnModel
import dev.kuml.bpmn.model.CollaborationDiagram
import dev.kuml.core.model.KumlElement
import dev.kuml.layout.LayoutResult

/**
 * Readability pass over a finished BPMN process or collaboration layout (wave L1b). It runs between the layout engine and
 * the renderer (and the JSON dump). It is idempotent: refining an already refined layout changes nothing, because
 * the WASM path renders a dumped layout and refines it a second time.
 *
 * Very large or deeply nested diagrams only get contour clipping, labels below their symbols and canvas normalisation.
 */
public object BpmnLayoutRefinement {
    /** Key of the external label rectangle of an event or gateway in [dev.kuml.layout.NodeLayout.labels]. */
    public const val NODE_LABEL_KEY: String = "node"

    /** Estimated advance of one label character, in pixels. */
    public const val LABEL_CHAR_PX: Float = 7f

    /** Refines the layout of a process diagram; [elements] are the renderable elements of the diagram. */
    public fun refineProcess(
        elements: List<KumlElement>,
        layout: LayoutResult,
    ): LayoutResult = refine(scene = processScene(elements = elements, layout = layout), layout = layout)

    /** Refines the layout of a collaboration diagram; an unknown collaboration leaves [layout] unchanged. */
    public fun refineCollaboration(
        model: BpmnModel,
        diagram: CollaborationDiagram,
        layout: LayoutResult,
    ): LayoutResult {
        val scene = collaborationScene(model = model, diagram = diagram, layout = layout) ?: return layout
        return refine(scene = scene, layout = layout)
    }

    private fun refine(
        scene: RefineScene,
        layout: LayoutResult,
    ): LayoutResult {
        if (!fitsFullRefinement(scene = scene, layout = layout)) {
            val clipped = clipToContours(scene = scene, layout = layout)
            val boxes = simpleLabelBoxes(scene = scene, layout = clipped)
            return normalize(placeSymbolLabels(scene = scene, layout = clipped, boxes = boxes))
        }
        var current = layout
        // A shortened route can free a blocked growth, so the geometry stages repeat until stable (bounded).
        for (round in 0 until MAX_GEOMETRY_ROUNDS) {
            val clipped = clipToContours(scene = scene, layout = current)
            val grown = growContainers(scene = scene, layout = alignPools(scene = scene, layout = clipped))
            val next = stretchPoolsAndLanes(scene = scene, layout = grown)
            val stable = closeTo(a = current, b = next)
            current = next
            if (stable) break
        }
        return normalize(placeSymbolLabels(scene = scene, layout = current))
    }

    /**
     * Frame growth and obstacle-aware label placement cost about labels x nesting depth x shapes, so a small script with
     * loops could keep a render thread busy for minutes. The limits depend only on counts that the refinement does not
     * change, so a second pass takes the same way.
     */
    private fun fitsFullRefinement(
        scene: RefineScene,
        layout: LayoutResult,
    ): Boolean {
        if (scene.containers.size > MAX_CONTAINERS) return false
        val depth = scene.maxDepth()
        if (depth > MAX_NESTING_DEPTH) return false
        val shapes = layout.nodes.size + layout.groups.size + layout.edges.size
        if (shapes > MAX_SHAPES) return false
        val labels = scene.symbols.count { !it.label.isNullOrBlank() }
        return labels.toLong() * maxOf(depth, 1) * shapes <= MAX_LABEL_WORK
    }

    private const val MAX_GEOMETRY_ROUNDS = 4
    private const val MAX_CONTAINERS = 200
    private const val MAX_NESTING_DEPTH = 16
    private const val MAX_SHAPES = 5_000
    private const val MAX_LABEL_WORK = 2_000_000L
}
