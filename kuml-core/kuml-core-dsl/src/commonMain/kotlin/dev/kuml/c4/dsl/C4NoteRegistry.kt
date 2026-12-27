package dev.kuml.c4.dsl

import dev.kuml.c4.model.C4Element
import dev.kuml.core.model.note.KumlNote
import dev.kuml.core.model.note.KumlNoteLink
import dev.kuml.core.model.note.NoteKind
import dev.kuml.core.model.note.NotePin
import dev.kuml.core.model.note.NotePlacement
import dev.kuml.core.model.note.callerScriptLine

/**
 * Collects the notes of one C4 model: those declared on the model and those declared inside a diagram block.
 * Ids are `note-<n>` in declaration order (or the explicit id), so output is deterministic.
 */
public class C4NoteRegistry {
    public val notes: MutableList<KumlNote> = mutableListOf()
    public val links: MutableList<KumlNoteLink> = mutableListOf()

    /** Registers a note anchored to [anchors] and returns its id. */
    public fun add(
        text: String,
        anchors: List<C4Element>,
        id: String?,
        kind: NoteKind = NoteKind.NOTE,
        placement: NotePlacement? = null,
        pin: NotePin? = null,
    ): String {
        val noteId = id ?: "note-${notes.size + 1}"
        require(notes.none { it.id == noteId }) { "duplicate note id '$noteId'" }
        notes += KumlNote(id = noteId, body = text, kind = kind, placement = placement, pin = pin, sourceLine = callerScriptLine())
        for (a in anchors) links += KumlNoteLink(id = "note-link:$noteId::${a.id}", noteId = noteId, targetId = a.id)
        return noteId
    }
}
