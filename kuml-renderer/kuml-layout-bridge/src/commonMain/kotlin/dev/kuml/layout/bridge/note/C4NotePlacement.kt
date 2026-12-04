package dev.kuml.layout.bridge.note

import dev.kuml.c4.model.C4Diagram
import dev.kuml.c4.model.C4Model
import dev.kuml.core.model.note.isHint
import dev.kuml.layout.EdgeId
import dev.kuml.layout.GroupId
import dev.kuml.layout.GroupLayout
import dev.kuml.layout.LayoutResult
import dev.kuml.layout.NodeId
import dev.kuml.layout.Point
import dev.kuml.layout.Rect
import dev.kuml.layout.Size
import kotlin.math.ceil
import kotlin.math.max

/**
 * Note placement for C4 diagrams. A note is shown when the diagram lists it in `noteIds` or when one of its
 * anchors (an element id, i.e. a layout node or group, or a relationship id, i.e. a layout edge) is visible.
 * Before this existed `note(...)` in the C4 DSL was a no-op. The `placement` hint of a note is evaluated as a soft
 * hint; when no position on the requested side obeys the layout rules the default placement is used and
 * `KUML-NOTE-W004` is reported.
 */
public object C4NotePlacement {
    /**
     * PAL Welle X7: height of the strip under the top edge of a system boundary frame that stays free of notes inside the frame:
     * the two title lines (baselines at y = 14 and y = 30) need 34 px of ink, plus a gap of [C4_FRAME_NOTE_GAP_PX]. The title
     * obstacle of the shared note placement (`Sysml2NotePlacement.COMPOSITE_TITLE_HEIGHT`) is only 30 px.
     */
    public const val C4_FRAME_TITLE_KEEP_OUT_PX: Float = 46f

    /** PAL Welle X7: cap on the positions tried inside a frame (step 6 px; the shared cap of 600 stops after the first 84 px of a wide frame). */
    internal const val C4_FRAME_HOME_MAX_CANDIDATES: Int = 30_000

    /** PAL Welle X7: clear distance of a note inside a system boundary frame to the frame lines. */
    public const val C4_FRAME_NOTE_GAP_PX: Float = 12f

    /**
     * PAL Welle Y7: extra clear distance of a note that moves into a grown frame strip, on top of [C4_FRAME_NOTE_GAP_PX]. The shift
     * of a growth side is the note size plus both gaps, rounded up to the 4 px grid. Equal to [C4_FRAME_NOTE_GAP_PX]; a separate
     * constant so the detector test can name it.
     */
    public const val C4_FRAME_GROWTH_GAP_PX: Float = 12f

    private const val GROWTH_GRID_PX: Float = 4f

    /** Places the notes of [model] that [diagram] shows; returns the layout unchanged when there are none. */
    public fun place(
        model: C4Model,
        diagram: C4Diagram,
        layout: LayoutResult,
        config: NotePlacementConfig = NotePlacementConfig(),
    ): NotePlacementResult {
        var placed = placeNotes(model = model, diagram = diagram, layout = layout, config = config)
        if (placed.findings.isNotEmpty()) {
            val lines = model.notes.associate { it.id to it.sourceLine }
            placed = placed.withSourceLines(lines)
            NotePlacementMissCollector.report(placed.findings)
        }
        val drawn =
            placed.layout.nodes.keys
                .map { it.value }
                .toSet()
        val undrawn = undrawnNotes(model = model, diagram = diagram, drawnNoteIds = drawn)
        NoteUndrawnCollector.report(undrawn)
        return if (undrawn.isEmpty()) placed else placed.copy(undrawn = undrawn)
    }

    /**
     * Notes [diagram] declares (lists in `noteIds`, or anchors in its elements and relationships) that are not in
     * [drawnNoteIds]. Notes with only unknown anchors are `KUML-NOTE-W001`, not W002.
     */
    public fun undrawnNotes(
        model: C4Model,
        diagram: C4Diagram,
        drawnNoteIds: Set<String>,
    ): List<UndrawnNote> {
        if (model.notes.isEmpty()) return emptyList()
        val known = model.elements.map { it.id }.toSet() + model.relationships.map { it.id }
        val explicit = diagram.noteIds.toSet()
        val scope = diagram.elements.toSet() + diagram.relationships
        val out = mutableListOf<UndrawnNote>()
        for (n in model.notes) {
            if (n.id in drawnNoteIds) continue
            val anchors =
                model.noteLinks
                    .filter { it.noteId == n.id }
                    .map { it.targetId }
                    .filter { it in known }
            if (anchors.isEmpty()) continue
            if (n.id !in explicit && anchors.none { it in scope }) continue
            val anchor = anchors.firstOrNull { it in scope } ?: anchors.first()
            out +=
                UndrawnNote(
                    noteId = n.id,
                    anchorId = anchor,
                    reason = dev.kuml.core.model.note.KumlNoteCodes.NoteNotDrawnReason.OTHER_LEVEL,
                    sourceLine = n.sourceLine,
                )
        }
        return out
    }

    private fun placeNotes(
        model: C4Model,
        diagram: C4Diagram,
        layout: LayoutResult,
        config: NotePlacementConfig,
    ): NotePlacementResult {
        val none = NotePlacementResult(layout = layout, unresolved = emptyList(), truncated = emptyList())
        if (model.notes.isEmpty()) return none
        val resolver = AnchorGeometryResolver(layout = layout)
        val explicit = diagram.noteIds.toSet()
        val taken =
            layout.nodes.keys
                .map { it.value }
                .toSet()
        val inputs =
            model.notes
                .filter { n ->
                    n.id !in taken &&
                        (n.id in explicit || model.noteLinks.any { it.noteId == n.id && resolver.canResolve(it.targetId) })
                }.map { n ->
                    NotePlacementInput(
                        noteId = n.id,
                        body = n.body,
                        kind = n.kind,
                        placement = n.placement,
                        pin = n.pin,
                        anchors =
                            model.noteLinks.filter { it.noteId == n.id }.map {
                                NoteAnchorRef(
                                    linkId = it.id,
                                    targetId = it.targetId,
                                )
                            },
                    )
                }
        if (inputs.isEmpty()) return none
        val labels = model.relationships.associate { it.id to listOfNotNull(it.label.takeIf { l -> l.isNotEmpty() }) }
        val obstacles = Sysml2NotePlacement.obstaclesOf(layout = layout, edgeLabels = { labels[it].orEmpty() })
        frameKeepOut(layout = layout, obstacles = obstacles)
        // A pinned note has its position: no frame home, so no frame growth either.
        val frameHomes = frameHomes(model = model, inputs = inputs.filter { it.pin == null }, layout = layout, resolver = resolver)
        val homes = frameHomes.mapValues { it.value.home }
        val placeConfig =
            config.let {
                if (homes.isEmpty()) {
                    it
                } else {
                    it.copy(
                        noteHomes = homes,
                        noteHomeClearance = C4_FRAME_NOTE_GAP_PX,
                        noteHomeMaxCandidates = C4_FRAME_HOME_MAX_CANDIDATES,
                        edgeClearance = C4_FRAME_NOTE_GAP_PX,
                    )
                }
            }
        val first =
            NotePlacer.place(
                layout = layout,
                notes = inputs,
                resolver = resolver,
                obstacles = obstacles,
                config = placeConfig,
            )
        if (frameHomes.isEmpty()) return first
        return growFrames(
            model = model,
            first = first,
            inputs = inputs,
            frameHomes = frameHomes,
            placeConfig = placeConfig,
            labels = labels,
        )
    }

    /** PAL Welle Y7: the side of a frame a note strip may be added to (never the top: the title stays put). */
    private enum class GrowSide { RIGHT, BOTTOM, LEFT }

    /** PAL Welle Y7: a note whose frame has to grow on [side] by [shift] px. */
    private class GrowPlan(
        val input: NotePlacementInput,
        val frameId: GroupId,
        val side: GrowSide,
        val shift: Float,
    )

    /**
     * PAL Welle Y7: a note whose anchors are all members of a system boundary frame but that the first pass had to put outside
     * (no slot inside that its anchor line can reach) makes the frame grow by one note strip on one side, never the top, and is
     * placed there in a second pass. Everything else stays pinned (all other notes are nodes of the layout of the second pass).
     * The nearest side (distance of the centre of the first anchor to the frame line; ties RIGHT, BOTTOM, LEFT) is tried first;
     * a side whose strip, plus a keep-out of [C4_FRAME_GROWTH_GAP_PX] beyond the new line, touches a node, a group or a note
     * outside the old frame is skipped (no cascade, no moving neighbours). Without trigger, with every side blocked or when the
     * second pass does not put every note into its strip, [first] is returned unchanged (same object).
     */
    private fun growFrames(
        model: C4Model,
        first: NotePlacementResult,
        inputs: List<NotePlacementInput>,
        frameHomes: Map<String, FrameHome>,
        placeConfig: NotePlacementConfig,
        labels: Map<String, List<String>>,
    ): NotePlacementResult {
        val firstLayout = first.layout
        val triggers =
            inputs.filter { n ->
                val home = frameHomes[n.noteId] ?: return@filter false
                val frame = firstLayout.groups[home.frameId]?.bounds ?: return@filter false
                val rect = firstLayout.nodes[NodeId(n.noteId)]?.bounds ?: return@filter false
                n.placement?.isHint() != true && !rect.intersects(frame)
            }
        if (triggers.isEmpty()) return first
        val triggerIds = triggers.map { it.noteId }.toSet()
        val grown = LinkedHashMap<GroupId, MutableMap<GrowSide, Float>>()
        val plans = mutableListOf<GrowPlan>()
        for (n in triggers) {
            val home = frameHomes.getValue(n.noteId)
            val frame = firstLayout.groups.getValue(home.frameId).bounds
            val anchor =
                n.anchors
                    .firstNotNullOfOrNull { firstLayout.nodes[NodeId(it.targetId)]?.bounds }
                    ?: continue
            val size =
                DefaultNoteMeasure.measure(body = n.body, maxWidth = placeConfig.maxNoteWidth, kind = n.kind)
            val cx = anchor.left + anchor.size.width / 2f
            val cy = anchor.top + anchor.size.height / 2f
            val order =
                listOf(
                    GrowSide.RIGHT to frame.right - cx,
                    GrowSide.BOTTOM to frame.bottom - cy,
                    GrowSide.LEFT to cx - frame.left,
                ).sortedBy { it.second }.map { it.first }
            for (side in order) {
                val dim = if (side == GrowSide.BOTTOM) size.height else size.width
                val shift = ceil((dim + C4_FRAME_NOTE_GAP_PX + C4_FRAME_GROWTH_GAP_PX) / GROWTH_GRID_PX) * GROWTH_GRID_PX
                val merged = max(shift, grown[home.frameId]?.get(side) ?: 0f)
                val strip = growthStrip(frame = frame, side = side, shift = merged)
                val blocked =
                    firstLayout.nodes.any { (id, node) ->
                        id.value !in triggerIds &&
                            !contains(outer = frame, r = node.bounds) &&
                            node.bounds.intersects(strip)
                    } ||
                        firstLayout.groups.any { (id, g) -> id != home.frameId && g.bounds.intersects(strip) }
                if (blocked) continue
                grown.getOrPut(home.frameId) { LinkedHashMap() }[side] = merged
                plans += GrowPlan(input = n, frameId = home.frameId, side = side, shift = shift)
                break
            }
        }
        if (plans.isEmpty()) return first

        val planned = plans.map { it.input.noteId }.toSet()
        val newBounds =
            grown.mapValues { (id, sides) ->
                val f = firstLayout.groups.getValue(id).bounds
                val l = sides[GrowSide.LEFT] ?: 0f
                val r = sides[GrowSide.RIGHT] ?: 0f
                val b = sides[GrowSide.BOTTOM] ?: 0f
                Rect(origin = Point(x = f.left - l, y = f.top), size = Size(width = f.size.width + l + r, height = f.size.height + b))
            }
        val removedEdges = plans.flatMap { p -> p.input.anchors.map { EdgeId(it.linkId) } }.toSet()
        val layout2 =
            firstLayout.copy(
                nodes = firstLayout.nodes.filterKeys { it.value !in planned },
                edges = firstLayout.edges.filterKeys { it !in removedEdges },
                groups =
                    firstLayout.groups.mapValues { (id, g) ->
                        newBounds[id]?.let { GroupLayout(bounds = it) } ?: g
                    },
            )
        val homes2 = LinkedHashMap<String, Rect>()
        for (p in plans) {
            val old = firstLayout.groups.getValue(p.frameId).bounds
            val nb = newBounds.getValue(p.frameId)
            val g = C4_FRAME_NOTE_GAP_PX
            val top = nb.top + C4_FRAME_TITLE_KEEP_OUT_PX - 12f
            homes2[p.input.noteId] =
                when (p.side) {
                    GrowSide.BOTTOM ->
                        Rect(
                            origin = Point(x = nb.left + g, y = old.bottom - 12f),
                            size = Size(width = nb.size.width - 2f * g, height = nb.bottom - g - (old.bottom - 12f)),
                        )
                    GrowSide.LEFT ->
                        Rect(
                            origin = Point(x = nb.left + g, y = top),
                            size = Size(width = old.left - (nb.left + g), height = nb.bottom - g - top),
                        )
                    GrowSide.RIGHT ->
                        Rect(
                            origin = Point(x = old.right, y = top),
                            size = Size(width = nb.right - g - old.right, height = nb.bottom - g - top),
                        )
                }
        }
        val resolver2 = AnchorGeometryResolver(layout = layout2)
        val obstacles2 = Sysml2NotePlacement.obstaclesOf(layout = layout2, edgeLabels = { labels[it].orEmpty() })
        frameKeepOut(layout = layout2, obstacles = obstacles2)
        val second =
            NotePlacer.place(
                layout = layout2,
                notes = plans.map { it.input },
                resolver = resolver2,
                obstacles = obstacles2,
                config = placeConfig.copy(noteHomes = homes2),
            )
        val g = C4_FRAME_NOTE_GAP_PX
        for (p in plans) {
            val rect = second.layout.nodes[NodeId(p.input.noteId)]?.bounds ?: return first
            val frame = second.layout.groups[p.frameId]?.bounds ?: return first
            val inside =
                rect.left >= frame.left + g - 0.01f &&
                    rect.right <= frame.right - g + 0.01f &&
                    rect.top >= frame.top + g - 0.01f &&
                    rect.bottom <= frame.bottom - g + 0.01f
            if (!inside) return first
        }
        return second.copy(
            unresolved = first.unresolved.filter { it.noteId !in planned } + second.unresolved,
            truncated = first.truncated.filter { it !in planned } + second.truncated,
            dx = first.dx + second.dx,
            dy = first.dy + second.dy,
            degraded = first.degraded.filter { it !in planned } + second.degraded,
            crossings = first.crossings + second.crossings,
            hintNotHonoured = first.hintNotHonoured.filter { it.noteId !in planned } + second.hintNotHonoured,
            pinFindings = first.pinFindings,
        )
    }

    private fun contains(
        outer: Rect,
        r: Rect,
    ): Boolean = r.left >= outer.left && r.right <= outer.right && r.top >= outer.top && r.bottom <= outer.bottom

    /** PAL Welle Y7: the area a growth of [frame] on [side] by [shift] adds, plus [C4_FRAME_GROWTH_GAP_PX] beyond the new line. */
    private fun growthStrip(
        frame: Rect,
        side: GrowSide,
        shift: Float,
    ): Rect {
        val reach = shift + C4_FRAME_GROWTH_GAP_PX
        return when (side) {
            GrowSide.BOTTOM -> Rect(origin = Point(x = frame.left, y = frame.bottom), size = Size(width = frame.size.width, height = reach))
            GrowSide.LEFT ->
                Rect(
                    origin = Point(x = frame.left - reach, y = frame.top),
                    size = Size(width = reach, height = frame.size.height),
                )
            GrowSide.RIGHT -> Rect(origin = Point(x = frame.right, y = frame.top), size = Size(width = reach, height = frame.size.height))
        }
    }

    /**
     * PAL Welle X7: no note may lie on a system boundary frame line. Adds hard [ObstacleKind.KEEP_OUT] strips of
     * [C4_FRAME_NOTE_GAP_PX] on both sides of the left, right and bottom frame line, and a strip over the top line that also
     * covers the title area ([C4_FRAME_TITLE_KEEP_OUT_PX] below the top edge).
     */
    private fun frameKeepOut(
        layout: LayoutResult,
        obstacles: ObstacleIndex,
    ) {
        val g = C4_FRAME_NOTE_GAP_PX
        for ((id, group) in layout.groups) {
            val f = group.bounds
            val x = f.origin.x
            val y = f.origin.y
            val w = f.size.width
            val h = f.size.height
            val strips =
                listOf(
                    Rect(origin = Point(x = x - g, y = y - g), size = Size(width = w + 2f * g, height = g + C4_FRAME_TITLE_KEEP_OUT_PX)),
                    Rect(origin = Point(x = x - g, y = y + h - g), size = Size(width = w + 2f * g, height = 2f * g)),
                    Rect(origin = Point(x = x - g, y = y - g), size = Size(width = 2f * g, height = h + 2f * g)),
                    Rect(origin = Point(x = x + w - g, y = y - g), size = Size(width = 2f * g, height = h + 2f * g)),
                )
            strips.forEach { obstacles.addRect(kind = ObstacleKind.KEEP_OUT, r = it, ownerId = id.value) }
        }
    }

    /**
     * PAL Welle X7: the area inside a system boundary frame for every note whose anchors are all members of that frame (a node
     * that lies inside the frame). A note anchored to the boundary itself, to an element outside the frame, to a relationship or
     * with mixed anchors has no area and stays outside as before. The area starts [C4_FRAME_NOTE_GAP_PX] inside the frame, its top
     * edge is [C4_FRAME_TITLE_KEEP_OUT_PX] - 12 px (the shared home search adds 12 px) below the frame top, so the first slot
     * lies below the title ink plus the gap.
     */
    private fun frameHomes(
        model: C4Model,
        inputs: List<NotePlacementInput>,
        layout: LayoutResult,
        resolver: AnchorGeometryResolver,
    ): Map<String, FrameHome> {
        if (layout.groups.isEmpty()) return emptyMap()
        val g = C4_FRAME_NOTE_GAP_PX
        val top = C4_FRAME_TITLE_KEEP_OUT_PX - 12f
        val out = LinkedHashMap<String, FrameHome>()
        for (n in inputs) {
            val targets =
                model.noteLinks
                    .filter { it.noteId == n.noteId }
                    .map { it.targetId }
                    .filter { resolver.canResolve(it) }
            if (targets.isEmpty()) continue
            val frameEntry =
                layout.groups.entries.firstOrNull { (_, group) ->
                    val f = group.bounds
                    targets.all { t ->
                        val b = layout.nodes[NodeId(t)]?.bounds ?: return@all false
                        b.left >= f.left && b.right <= f.right && b.top >= f.top && b.bottom <= f.bottom
                    }
                } ?: continue
            val frame = frameEntry.value.bounds
            val w = frame.size.width - 2f * g
            val h = frame.size.height - top - g
            if (w <= 0f || h <= 0f) continue
            out[n.noteId] =
                FrameHome(
                    frameId = frameEntry.key,
                    home = Rect(origin = Point(x = frame.left + g, y = frame.top + top), size = Size(width = w, height = h)),
                )
        }
        return out
    }

    /** PAL Welle Y7: the area for a note inside its frame, and the frame it belongs to. */
    private class FrameHome(
        val frameId: GroupId,
        val home: Rect,
    )

    /** Warnings (`KUML-NOTE-W001`) for note anchors of [model] that name no element or relationship. */
    public fun unknownAnchors(model: C4Model): List<Pair<String, String>> {
        val known = model.elements.map { it.id }.toSet() + model.relationships.map { it.id }
        return model.noteLinks.filter { it.targetId !in known }.map { it.noteId to it.targetId }
    }
}
