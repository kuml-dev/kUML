package dev.kuml.ui.validate

import dev.kuml.ui.dsl.IdSuggestion

private const val MAX_POOL = 1000
private const val MAX_INPUT = 128
private const val MAX_HINTS = 50
private const val MAX_CELLS = 20_000_000L

/**
 * One work budget per `UiValidator.validate` call (DoS): at most [MAX_HINTS] "did you mean" lookups and
 * about [MAX_CELLS] Levenshtein cells in total, shared by all suggesters of the call.
 */
internal class SuggestionBudget {
    private var hintsLeft = MAX_HINTS
    private var cellsLeft = MAX_CELLS

    /** Reserves one lookup costing [cells]; `false` when the call-wide budget is exhausted. */
    fun trySpend(cells: Long): Boolean {
        if (hintsLeft <= 0 || cells > cellsLeft) return false
        hintsLeft -= 1
        cellsLeft -= cells
        return true
    }
}

/**
 * "Did you mean" suggestions with a hard work bound (DoS): the candidate pool is cut to 1000 ids and
 * every lookup is charged against the call-wide [SuggestionBudget], then answers without a suggestion.
 */
internal class Suggester(
    candidates: Iterable<String>,
    private val budget: SuggestionBudget,
) {
    private val pool: List<String> =
        candidates
            .asSequence()
            .distinct()
            .take(MAX_POOL)
            .toList()
    private val poolChars: Long = pool.sumOf { minOf(it.length, MAX_INPUT).toLong() }

    /** `"; did you mean `x`?"` or the empty string. */
    fun hint(raw: String): String {
        if (pool.isEmpty()) return ""
        // Upper bound: two distance passes (full id and last segment) per candidate.
        val cost = 2L * poolChars * minOf(raw.length, MAX_INPUT).coerceAtLeast(1)
        if (!budget.trySpend(cells = cost)) return ""
        val best = IdSuggestion.closest(raw = raw, candidates = pool) ?: return ""
        return "; did you mean `${shownPlain(text = best)}`?"
    }
}
