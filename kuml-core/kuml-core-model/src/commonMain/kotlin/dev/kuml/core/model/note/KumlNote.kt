package dev.kuml.core.model.note

import kotlinx.serialization.EncodeDefault
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.Serializable

/**
 * Limits shared by every note implementation (SysML 2, BPMN, ERM).
 *
 * [MAX_BODY_CHARS] is a hard limit enforced in [KumlNote]'s `init` block, so it
 * applies uniformly to the DSL, JSON decoding and XML import. The display
 * limits are soft: layout and SVG rendering truncate the visible text and the
 * CLI reports a `NOTE_TRUNCATED` diagnostic.
 */
public object KumlNoteLimits {
    /** Hard limit for the body length (DSL, JSON decode, XML import). */
    public const val MAX_BODY_CHARS: Int = 65_536

    /** Display limit in characters (applied before any line splitting). */
    public const val MAX_DISPLAY_CHARS: Int = 2_000

    /** Display limit in lines (applied after wrapping). */
    public const val MAX_DISPLAY_LINES: Int = 30

    /** Marker appended to the last visible line of a truncated note. */
    public const val ELLIPSIS: String = "…"

    /** Characters from this position on are never interpreted as markup (see [NoteMarkup]). */
    public const val MAX_PARSE_CHARS: Int = 2_000

    /** Maximum number of formatted (non-plain) spans per note; the rest of the note stays plain text. */
    public const val MAX_SPANS: Int = 256

    /** Maximum nesting depth of link, bold and italic (bold-italic counts as two levels). */
    public const val MAX_NESTING: Int = 3

    /** Maximum length of a link target. */
    public const val MAX_URL_LEN: Int = 2_048

    /** Largest gap of a [NotePin] in px. */
    public const val PIN_MAX_GAP: Double = 1000.0

    /** Largest absolute shift of a [NotePin] in px. */
    public const val PIN_MAX_SHIFT: Double = 2000.0
}

/**
 * Semantic kind of a note. [NOTE] is the plain note (no symbol, no colour); every other
 * kind carries a symbol and a colour tone in the SVG output. The kind is serialised only
 * when it differs from [NOTE], so existing JSON stays byte-identical.
 */
@Serializable
public enum class NoteKind {
    NOTE,
    INFO,
    HINT,
    WARNING,
    ERROR,
    IMPORTANT,
    SUCCESS,
    QUESTION,
    TODO,
    DECISION,
    ASSUMPTION,
    RISK,
    EXAMPLE,
    REFERENCE,
    DEPRECATED,
    ;

    /** True for every kind except [NOTE]. */
    public val hasIcon: Boolean get() = this != NOTE
}

/**
 * Soft placement hint for a note: the side of its anchor(s) the author would like it on.
 * [NEAR] is the default behaviour (nearest free spot) and never produces a warning. The hint is
 * serialised whenever it is set (also [NEAR]) and omitted when `null`, so existing JSON stays byte-identical.
 * Hard layout rules (no overlap, edge clearance, frame bands) always win over the hint.
 */
@Serializable
public enum class NotePlacement {
    ABOVE,
    BELOW,
    LEFT,
    RIGHT,
    NEAR,
}

/** True when this is an actual side wish (ABOVE/BELOW/LEFT/RIGHT), false for `null` and [NotePlacement.NEAR]. */
public fun NotePlacement?.isHint(): Boolean = this != null && this != NotePlacement.NEAR

/**
 * Free-text note shared by the notations that have no UML comment: SysML 2,
 * BPMN and ERM. A plain value type used via composition; it deliberately does
 * not implement [dev.kuml.core.model.KumlElement].
 *
 * The `init` block is the single DoS boundary. Error messages name the note
 * id but never echo the body.
 */
@Serializable
@OptIn(ExperimentalSerializationApi::class)
public data class KumlNote(
    val id: String,
    val body: String,
    @EncodeDefault(EncodeDefault.Mode.NEVER) val kind: NoteKind = NoteKind.NOTE,
    /**
     * Line of the script the note was declared on (`comment(...)` / `note(...)`), 1-based, `null` when unknown.
     * Serialised only when set, so existing JSON stays byte-identical. Used by findings (`KUML-NOTE-W001/W002`).
     */
    @EncodeDefault(EncodeDefault.Mode.NEVER) val sourceLine: Int? = null,
    /** Soft placement hint, `null` when unset. Serialised only when set. */
    @EncodeDefault(EncodeDefault.Mode.NEVER) val placement: NotePlacement? = null,
    /** Explicit position, `null` when unset. Serialised only when set. See [NotePin]. */
    @EncodeDefault(EncodeDefault.Mode.NEVER) val pin: NotePin? = null,
) {
    init {
        require(id.isNotBlank()) { "Note id must not be blank" }
        require(body.length <= KumlNoteLimits.MAX_BODY_CHARS) {
            "Note '$id' body has ${body.length} chars, limit is ${KumlNoteLimits.MAX_BODY_CHARS}"
        }
        require(placement == null || pin == null || placement == pin.side) {
            "Note '$id': placement $placement contradicts pin side ${pin?.side}"
        }
    }

    /** Equality ignores [sourceLine]: where a note was written is not part of what the note is (round-trips through the printer differ in it). */
    override fun equals(other: Any?): Boolean =
        other is KumlNote &&
            id == other.id &&
            body == other.body &&
            kind == other.kind &&
            placement == other.placement &&
            pin == other.pin

    override fun hashCode(): Int {
        val base = 31 * (31 * (31 * id.hashCode() + body.hashCode()) + kind.hashCode()) + (placement?.hashCode() ?: 0)
        return if (pin == null) base else 31 * base + pin.hashCode()
    }
}

/** Anchor link from a note ([noteId]) to the annotated element ([targetId]). */
@Serializable
public data class KumlNoteLink(
    val id: String,
    val noteId: String,
    val targetId: String,
) {
    init {
        require(id.isNotBlank()) { "Note link id must not be blank" }
        require(noteId.isNotBlank()) { "Note link '$id' has a blank noteId" }
        require(targetId.isNotBlank()) { "Note link '$id' has a blank targetId" }
    }
}

/**
 * Structural finding about notes in a model (unknown anchor, duplicate id,
 * unsupported anchor type, note shown nowhere). Produced by the per-notation
 * note checkers; the CLI prints it next to the other diagnostics.
 */
public data class KumlNoteIssue(
    val code: String,
    val severity: Severity,
    val subjectId: String,
    val message: String,
    /** Script line of the note the finding is about (1-based), `null` when unknown. */
    val sourceLine: Int? = null,
) {
    public enum class Severity { ERROR, WARNING }
}
