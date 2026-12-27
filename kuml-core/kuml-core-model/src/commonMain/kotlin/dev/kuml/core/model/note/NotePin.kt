package dev.kuml.core.model.note

import kotlinx.serialization.EncodeDefault
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.Serializable

/**
 * Explicit note position (`pin`): the note is put [gap] px away from the [side] of its **first** anchor and shifted by
 * [shift] px along that side (ABOVE/BELOW: x, positive = right; LEFT/RIGHT: y, positive = down). With `shift = 0` the note
 * is centred on the anchor. No snapping and no collision avoidance: what the note covers is reported as `KUML-NOTE-W007`.
 * Surfaces that cannot honour it report `KUML-NOTE-W008` and use [side] as a placement hint.
 *
 * The limits are hard (also for JSON decoding); the messages name numbers only.
 */
@Serializable
@OptIn(ExperimentalSerializationApi::class)
public data class NotePin(
    val side: NotePlacement,
    @EncodeDefault(EncodeDefault.Mode.ALWAYS) val gap: Double = DEFAULT_GAP,
    @EncodeDefault(EncodeDefault.Mode.ALWAYS) val shift: Double = 0.0,
) {
    init {
        require(side != NotePlacement.NEAR) { "Note pin side must be ABOVE, BELOW, LEFT or RIGHT, got NEAR" }
        require(gap.isFinite() && gap >= 0.0 && gap <= KumlNoteLimits.PIN_MAX_GAP) {
            "Note pin gap $gap outside 0..${KumlNoteLimits.PIN_MAX_GAP}"
        }
        require(shift.isFinite() && shift >= -KumlNoteLimits.PIN_MAX_SHIFT && shift <= KumlNoteLimits.PIN_MAX_SHIFT) {
            "Note pin shift $shift outside +/-${KumlNoteLimits.PIN_MAX_SHIFT}"
        }
    }

    public companion object {
        /** Gap when none is given. */
        public const val DEFAULT_GAP: Double = 24.0
    }
}

/** DSL factory shared by every notation: `pin(side = NotePlacement.BELOW, gap = 48, shift = -120)`. */
public fun pin(
    side: NotePlacement,
    gap: Number = NotePin.DEFAULT_GAP,
    shift: Number = 0,
): NotePin = NotePin(side = side, gap = gap.toDouble(), shift = shift.toDouble())

/** Side used where a pin cannot be honoured (`KUML-NOTE-W008`): the hint if set, else the pin side. */
public fun effectiveHint(
    placement: NotePlacement?,
    pin: NotePin?,
): NotePlacement? = placement ?: pin?.side
