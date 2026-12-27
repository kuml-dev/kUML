package dev.kuml.core.model.note

/**
 * Stable diagnostic codes for notes, shared by every notation and every surface
 * (CLI, workspace validation, Desktop, MCP). All eleven are warnings: a note that
 * cannot be anchored is shown free-standing or not at all, it never aborts a render.
 *
 * Messages name note ids, anchor ids and diagram ids, never the note body.
 */
public object KumlNoteCodes {
    /** The anchor id of a note refers to no element of the model. */
    public const val ANCHOR_UNKNOWN: String = "KUML-NOTE-W001"

    /**
     * The note is declared for a diagram but not drawn in it: the anchor exists, but this diagram kind cannot draw
     * an anchor of that kind, or the diagram does not show the anchor at its level (see [NoteNotDrawnReason]).
     */
    public const val ANCHOR_NOT_DRAWABLE: String = "KUML-NOTE-W002"

    /** A display limit was applied: more than [MAX_ANCHORS_PER_NOTE] anchors or more than [MAX_NOTES_PER_DIAGRAM] notes. */
    public const val LIMIT_APPLIED: String = "KUML-NOTE-W003"

    /** A note placement hint (ABOVE/BELOW/LEFT/RIGHT) could not be honoured; the note was placed by the default rules. */
    public const val PLACEMENT_NOT_HONOURED: String = "KUML-NOTE-W004"

    /** Reserved: a note placement hint in a diagram type that does not evaluate it. No longer emitted since Nacharbeit 103 (every family evaluates the hint). */
    public const val PLACEMENT_IGNORED: String = "KUML-NOTE-W005"

    /** The text of a note starts with a configured prefix that maps to a different [NoteKind] than the note has (opt-in, workspace marker `[note-prefixes]`). */
    public const val PREFIX_KIND_MISMATCH: String = "KUML-NOTE-W006"

    /** A note with an explicit position (`pin`) covers other elements or crosses a frame; it stays where it was put. */
    public const val PIN_OVERLAPS: String = "KUML-NOTE-W007"

    /** A `pin` could not be honoured on this surface; its side was used as a placement hint. */
    public const val PIN_UNSUPPORTED: String = "KUML-NOTE-W008"

    /** A pinned note lies completely inside a frame (group, lane, boundary) that does not hold its anchor. */
    public const val PIN_IN_FOREIGN_FRAME: String = "KUML-NOTE-W009"

    /** A pinned note lies completely outside the frame (lane, pool, boundary) that holds its first anchor, without touching it. */
    public const val PIN_OUTSIDE_HOME_FRAME: String = "KUML-NOTE-W010"

    /** The anchor line of a pinned note is longer than [PIN_ANCHOR_LINE_MAX_PX] or runs over foreign elements. */
    public const val PIN_ANCHOR_LINE: String = "KUML-NOTE-W011"

    /** Longest anchor line (px) of a pinned note that `KUML-NOTE-W011` accepts. */
    public const val PIN_ANCHOR_LINE_MAX_PX: Float = 320f

    /** At most this many element ids are named in a `KUML-NOTE-W007` and `KUML-NOTE-W011` message. */
    public const val MAX_PIN_OVERLAP_IDS: Int = 3

    /** Anchors beyond this count are not drawn (first ones in declaration order win). */
    public const val MAX_ANCHORS_PER_NOTE: Int = 8

    /** Notes beyond this count per diagram are not drawn (first ones in declaration order win). */
    public const val MAX_NOTES_PER_DIAGRAM: Int = 200

    /** Reasons of a `KUML-NOTE-W002` "note not drawn", the text in parentheses of the message. */
    public object NoteNotDrawnReason {
        /** The anchor is a part (or other element) nested inside a composite whose level this diagram does not draw. */
        public const val NESTED: String = "nested"

        /** The anchor is only a row in a compartment (an action or attribute of a definition), not a drawn box. */
        public const val ROW_ONLY: String = "row-only"

        /** The anchor belongs to another level or owner than the one this diagram shows. */
        public const val OTHER_LEVEL: String = "other-level"

        /** This diagram kind cannot draw an anchor of that kind at all. */
        public const val KIND_UNSUPPORTED: String = "kind-unsupported"
    }
}
