package dev.kuml.ui.dsl

private const val MAX_SUGGESTION_INPUT = 128
private const val MIN_SUGGESTION_DISTANCE = 2
private const val SUGGESTION_DIVISOR = 3

/** "Did you mean" suggestions for unknown references. */
internal object IdSuggestion {
    /**
     * The candidate closest to [raw] by Levenshtein distance over the full id and over its last
     * segment (so `email` finds `...e-mail`), or `null` if none is within `max(2, raw.length / 3)`.
     * Ties go to the earlier candidate. All inputs are cut to 128 characters (DoS bound).
     */
    fun closest(
        raw: String,
        candidates: List<String>,
    ): String? {
        val needle = raw.take(MAX_SUGGESTION_INPUT)
        val limit = maxOf(MIN_SUGGESTION_DISTANCE, needle.length / SUGGESTION_DIVISOR)
        var best: String? = null
        var bestDistance = Int.MAX_VALUE
        for (candidate in candidates) {
            val full = candidate.take(MAX_SUGGESTION_INPUT)
            val d = minOf(distance(a = needle, b = full), distance(a = needle, b = full.substringAfterLast('.')))
            if (d <= limit && d < bestDistance) {
                best = candidate
                bestDistance = d
            }
        }
        return best
    }

    private fun distance(
        a: String,
        b: String,
    ): Int {
        var prev = IntArray(b.length + 1) { it }
        var cur = IntArray(b.length + 1)
        for (i in 1..a.length) {
            cur[0] = i
            for (j in 1..b.length) {
                val cost = if (a[i - 1] == b[j - 1]) 0 else 1
                cur[j] = minOf(minOf(cur[j - 1] + 1, prev[j] + 1), prev[j - 1] + cost)
            }
            val tmp = prev
            prev = cur
            cur = tmp
        }
        return prev[b.length]
    }
}
