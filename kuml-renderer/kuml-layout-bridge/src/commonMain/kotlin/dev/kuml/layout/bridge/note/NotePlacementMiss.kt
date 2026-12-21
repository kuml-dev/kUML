package dev.kuml.layout.bridge.note

import dev.kuml.core.model.note.KumlNoteCodes
import dev.kuml.core.model.note.NotePlacement

/**
 * A note whose placement hint ([wanted], one of ABOVE/BELOW/LEFT/RIGHT) could not be honoured: the hard layout rules
 * left no free position on that side, so the default rules decided and the note ended up on [placed]
 * ([NotePlacement.NEAR] when it sits on no single side of its anchors). Reported as `KUML-NOTE-W004`.
 *
 * [outsideHomeLane] (Nacharbeit 120, BPMN): the note also ended up outside the lane or pool of its anchor, because no
 * free position inside it existed; the message then says so.
 *
 * The message names the note id and the two sides, never the note body.
 */
public data class PlacementHintMiss(
    val noteId: String,
    val wanted: NotePlacement,
    val placed: NotePlacement,
    val sourceLine: Int? = null,
    val outsideHomeLane: Boolean = false,
    /** Finding code override: a `labelAt` port label hint that was not honoured is `KUML-IBD-W001` (PAL Welle B), a port label without a free position `KUML-IBD-W002` (PAL Welle S); neither is a note finding. */
    val code: String? = null,
    /** Message override for [code] findings; never a note or label body. */
    val customMessage: String? = null,
) {
    /**
     * The text of the finding: `placement hint not honoured: <id>, wanted <SIDE>, placed <SIDE|NEAR>`, followed by
     * `, outside the lane or pool of its anchor` when [outsideHomeLane] is set.
     */
    public fun message(): String =
        customMessage
            ?: "placement hint not honoured: $noteId, wanted ${wanted.name}, placed ${placed.name}" +
            if (outsideHomeLane) ", outside the lane or pool of its anchor" else ""

    public companion object {
        /** `KUML-NOTE-W007`: the pinned note covers [covered] (the first [KumlNoteCodes.MAX_PIN_OVERLAP_IDS] ids are named). */
        public fun pinOverlaps(
            noteId: String,
            side: NotePlacement,
            covered: List<String>,
            truncated: Boolean = false,
            sourceLine: Int? = null,
        ): PlacementHintMiss {
            val named = covered.take(KumlNoteCodes.MAX_PIN_OVERLAP_IDS).joinToString(", ")
            val more = if (covered.size > KumlNoteCodes.MAX_PIN_OVERLAP_IDS) ", …" else ""
            val cut = if (truncated) " (check truncated)" else ""
            return PlacementHintMiss(
                noteId = noteId,
                wanted = side,
                placed = side,
                sourceLine = sourceLine,
                code = KumlNoteCodes.PIN_OVERLAPS,
                customMessage = "pinned note position covers ${covered.size} element(s): $named$more: $noteId$cut",
            )
        }

        /** `KUML-NOTE-W009`: the pinned note lies completely inside frame [frameId], which does not hold its anchor. */
        public fun pinInForeignFrame(
            noteId: String,
            side: NotePlacement,
            frameId: String,
            sourceLine: Int? = null,
        ): PlacementHintMiss =
            PlacementHintMiss(
                noteId = noteId,
                wanted = side,
                placed = side,
                sourceLine = sourceLine,
                code = KumlNoteCodes.PIN_IN_FOREIGN_FRAME,
                customMessage =
                    "pinned note is inside frame $frameId that does not hold its anchor; " +
                        "move the pin or anchor the note inside the frame: $noteId",
            )

        /** `KUML-NOTE-W010`: the pinned note lies completely outside frame [frameId] of its anchor. */
        public fun pinOutsideHomeFrame(
            noteId: String,
            side: NotePlacement,
            frameId: String,
            sourceLine: Int? = null,
        ): PlacementHintMiss =
            PlacementHintMiss(
                noteId = noteId,
                wanted = side,
                placed = side,
                sourceLine = sourceLine,
                code = KumlNoteCodes.PIN_OUTSIDE_HOME_FRAME,
                customMessage = "pinned note is outside frame $frameId of its anchor; reduce gap/shift or change side: $noteId",
            )

        /**
         * `KUML-NOTE-W011`: the anchor line is [lengthPx] px long (null: within the limit) and/or crosses [crossed]
         * (the first [KumlNoteCodes.MAX_PIN_OVERLAP_IDS] ids are named).
         */
        public fun pinAnchorLine(
            noteId: String,
            side: NotePlacement,
            lengthPx: Int?,
            crossed: List<String>,
            truncated: Boolean = false,
            sourceLine: Int? = null,
        ): PlacementHintMiss {
            val parts = mutableListOf<String>()
            if (lengthPx != null) parts += "is $lengthPx px long (limit ${KumlNoteCodes.PIN_ANCHOR_LINE_MAX_PX.toInt()})"
            if (crossed.isNotEmpty()) {
                val named = crossed.take(KumlNoteCodes.MAX_PIN_OVERLAP_IDS).joinToString(", ")
                val more = if (crossed.size > KumlNoteCodes.MAX_PIN_OVERLAP_IDS) ", …" else ""
                parts += "crosses ${crossed.size} element(s): $named$more"
            }
            val cut = if (truncated) " (check truncated)" else ""
            return PlacementHintMiss(
                noteId = noteId,
                wanted = side,
                placed = side,
                sourceLine = sourceLine,
                code = KumlNoteCodes.PIN_ANCHOR_LINE,
                customMessage =
                    "anchor line of pinned note ${parts.joinToString(" and ")}; reduce gap or change side: $noteId$cut",
            )
        }

        /** `KUML-NOTE-W008`: [surface] cannot honour the pin; [side] is used as a placement hint. */
        public fun pinUnsupported(
            noteId: String,
            side: NotePlacement,
            surface: String,
            sourceLine: Int? = null,
        ): PlacementHintMiss =
            PlacementHintMiss(
                noteId = noteId,
                wanted = side,
                placed = NotePlacement.NEAR,
                sourceLine = sourceLine,
                code = KumlNoteCodes.PIN_UNSUPPORTED,
                customMessage = "pinned note position not supported in $surface, side ${side.name} used as hint: $noteId",
            )

        /** `labelAt` of a port could not be honoured (PAL Welle B). */
        public const val PORT_LABEL_HINT_NOT_HONOURED: String = "KUML-IBD-W001"

        /** A port label still touches a part, pin, title, label or edge after the bounded repair search (PAL Welle S). */
        public const val PORT_LABEL_NO_FREE_POSITION: String = "KUML-IBD-W002"
    }
}

/**
 * Collects the [PlacementHintMiss]es of one render run, exactly like [NoteUndrawnCollector] does for undrawn notes:
 * a surface wraps its render call in [collecting]; outside it [report] does nothing. Per thread on the JVM, global on
 * the single-threaded JS and wasm targets.
 */
public object NotePlacementMissCollector {
    /** Runs [block] and returns its value with the misses reported while it ran (each note once per finding code). */
    public fun <T> collecting(block: () -> T): Pair<T, List<PlacementHintMiss>> {
        val previous = currentPlacementMissSink()
        val sink = mutableListOf<PlacementHintMiss>()
        setPlacementMissSink(sink)
        try {
            val value = block()
            return value to sink.toList()
        } finally {
            setPlacementMissSink(previous)
        }
    }

    /** Hands [misses] to the surrounding [collecting] scope, if any. */
    public fun report(misses: List<PlacementHintMiss>) {
        if (misses.isEmpty()) return
        val sink = currentPlacementMissSink() ?: return
        for (m in misses) {
            // once per note and finding code: a W008 and a W004 of the same note are two findings
            val code = m.code ?: KumlNoteCodes.PLACEMENT_NOT_HONOURED
            if (sink.none { it.noteId == m.noteId && (it.code ?: KumlNoteCodes.PLACEMENT_NOT_HONOURED) == code }) sink += m
        }
    }
}

internal expect fun currentPlacementMissSink(): MutableList<PlacementHintMiss>?

internal expect fun setPlacementMissSink(sink: MutableList<PlacementHintMiss>?)
