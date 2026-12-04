package dev.kuml.layout.bridge.note

import dev.kuml.core.model.note.NotePlacement

/** The findings of this result with the script lines of their notes. */
internal fun NotePlacementResult.withSourceLines(lines: Map<String, Int?>): NotePlacementResult =
    copy(
        hintNotHonoured = hintNotHonoured.map { it.copy(sourceLine = lines[it.noteId]) },
        pinFindings = pinFindings.map { it.copy(sourceLine = lines[it.noteId]) },
    )

/** `KUML-NOTE-W008` for a pinned note that stays with the diagram layout because none of its anchors can be drawn. */
internal fun reportUndrawablePin(
    noteId: String,
    side: NotePlacement,
) {
    NotePlacementMissCollector.report(
        listOf(PlacementHintMiss.pinUnsupported(noteId = noteId, side = side, surface = "a note without a drawable anchor")),
    )
}
