package dev.kuml.uml

/**
 * The text drawn at an activity edge (UML-0091): the guard as `[guard]`, the weight as `{weight = n}`, both separated
 * by one space. Single source for the SVG, LaTeX and Kuiver renderers.
 *
 * - no guard and no weight: `null` (no label),
 * - guard only: `[guard]`, exactly as before the weight was drawn,
 * - weight only: `{weight = n}`; `*` stays `*`,
 * - both: `[guard] {weight = n}`.
 *
 * The weight is never shortened. A model that skipped validation may carry a longer text; it is cut to
 * [UmlActivityEdge.MAX_WEIGHT_CHARS] characters here (defensive, `KUML-UML-E052` rejects it). A blank weight counts as none.
 *
 * @param shorten applied to the bracketed guard `[guard]` only (a renderer may shorten long guards, never the weight).
 * @param skipBlankGuard `true` drops a blank guard (Kuiver); `false` keeps `[]` for an empty guard (SVG, LaTeX), which
 *   is what those renderers drew before.
 */
fun activityEdgeLabel(
    guard: String?,
    weight: String?,
    shorten: ((String) -> String)? = null,
    skipBlankGuard: Boolean = false,
): String? {
    val g =
        guard
            ?.takeUnless { skipBlankGuard && it.isBlank() }
            ?.let { text -> "[$text]".let { bracketed -> shorten?.invoke(bracketed) ?: bracketed } }
    val w =
        weight
            ?.takeIf { it.isNotBlank() }
            ?.let { "{weight = ${it.take(UmlActivityEdge.MAX_WEIGHT_CHARS)}}" }
    return when {
        g != null && w != null -> "$g $w"
        else -> g ?: w
    }
}
