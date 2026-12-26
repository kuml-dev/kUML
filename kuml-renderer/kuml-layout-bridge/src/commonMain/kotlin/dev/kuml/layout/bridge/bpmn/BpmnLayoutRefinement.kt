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
    ): LayoutResult = refine(sceneOf = { processScene(elements = elements, layout = it) }, layout = layout)

    /** Refines the layout of a collaboration diagram; an unknown collaboration leaves [layout] unchanged. */
    public fun refineCollaboration(
        model: BpmnModel,
        diagram: CollaborationDiagram,
        layout: LayoutResult,
    ): LayoutResult {
        if (model.collaborations.none { it.id == diagram.collaborationId }) return layout
        return refine(
            sceneOf = { requireNotNull(collaborationScene(model = model, diagram = diagram, layout = it)) },
            layout = layout,
        )
    }

    /** [sceneOf] is asked again after every placement, because new nodes change the scene. */
    private fun refine(
        sceneOf: (LayoutResult) -> RefineScene,
        layout: LayoutResult,
    ): LayoutResult {
        val scene = sceneOf(layout)
        if (!fitsFullRefinement(scene = scene, layout = layout)) {
            val clipped = clipToContours(scene = scene, layout = layout)
            val before = sceneOf(clipped)
            val placed = placeBoundaryEvents(scene = before, layout = clipped, events = before.boundary, canGrow = false)
            val after = sceneOf(placed)
            val parted = separateBoundaryDataPorts(scene = after, layout = placed)
            val boxes = simpleLabelBoxes(scene = after, layout = parted)
            return normalize(placeSymbolLabels(scene = after, layout = parted, boxes = boxes))
        }
        var current = settle(scene = scene, layout = layout)
        // Hosts inside a sub-process first: their frame has to grow before an expanded host gets its events.
        for (insideSubProcess in listOf(true, false)) {
            val now = sceneOf(current)
            val stage =
                now.boundary.filter { event ->
                    val container = now.memberOf[event.hostId]?.let { now.container(it) }
                    (container?.kind == ContainerKind.SUBPROCESS) == insideSubProcess
                }
            val next = placeBoundaryEvents(scene = now, layout = current, events = stage, canGrow = true)
            if (next !== current) current = settle(scene = sceneOf(next), layout = next)
        }
        val final = sceneOf(current)
        val routed = avoidSubProcessTitles(scene = final, layout = separateBoundaryDataPorts(scene = final, layout = current))
        return normalize(placeSymbolLabels(scene = final, layout = routed))
    }

    /** A shortened route can free a blocked growth, so the geometry stages repeat until stable (bounded). */
    private fun settle(
        scene: RefineScene,
        layout: LayoutResult,
    ): LayoutResult {
        var current = layout
        for (round in 0 until MAX_GEOMETRY_ROUNDS) {
            val clipped = clipToContours(scene = scene, layout = current)
            val grown = growContainers(scene = scene, layout = alignPools(scene = scene, layout = clipped))
            val next = stretchPoolsAndLanes(scene = scene, layout = grown)
            val stable = closeTo(a = current, b = next)
            current = next
            if (stable) break
        }
        return current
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
        // Events and host loops that are still to be added count already, so a second pass takes the same way.
        val unplaced = scene.boundary.filter { it.eventId !in scene.placedIds }
        val shapes =
            layout.nodes.size + layout.groups.size + layout.edges.size +
                unplaced.size + missingHostLoops(scene = scene, layout = layout).size
        if (shapes > MAX_SHAPES) return false
        val labels = scene.symbols.count { !it.label.isNullOrBlank() } + unplaced.count { it.named }
        return labels.toLong() * maxOf(depth, 1) * shapes <= MAX_LABEL_WORK
    }

    private const val MAX_GEOMETRY_ROUNDS = 4
    private const val MAX_CONTAINERS = 200
    private const val MAX_NESTING_DEPTH = 16
    private const val MAX_SHAPES = 5_000
    private const val MAX_LABEL_WORK = 2_000_000L
}
