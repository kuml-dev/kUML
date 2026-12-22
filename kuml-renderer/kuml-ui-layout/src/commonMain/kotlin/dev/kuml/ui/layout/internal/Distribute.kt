package dev.kuml.ui.layout.internal

import dev.kuml.ui.MainArrange

/** Distributes [rest] over [weights]: `floor(rest * w / W)`, the remaining pixels go to the lowest indexes (+1 each). */
internal fun distribute(
    rest: Int,
    weights: List<Int>,
): List<Int> {
    if (weights.isEmpty()) return emptyList()
    val r = rest.coerceAtLeast(0).toLong()
    val total = weights.fold(0L) { a, b -> a + b }
    val base = weights.map { (r * it / total).toInt() }.toMutableList()
    var left = (r - base.fold(0L) { a, b -> a + b }).toInt()
    var i = 0
    while (left > 0 && i < base.size) {
        base[i] = base[i] + 1
        left--
        i++
    }
    return base
}

/** Offsets before each of [count] items for [arrange] given [free] space: start offset and extra gap per item index. */
internal class ArrangeOffsets(
    val start: Int,
    private val extras: List<Int>,
) {
    /** Extra space inserted before item [index] (index 0 has none). */
    fun extraBefore(index: Int): Int = if (index in extras.indices) extras[index] else 0
}

internal fun arrangeOffsets(
    arrange: MainArrange,
    free: Int,
    count: Int,
): ArrangeOffsets {
    val f = free.coerceAtLeast(0)
    return when (arrange) {
        MainArrange.Start -> ArrangeOffsets(start = 0, extras = emptyList())
        MainArrange.Center -> ArrangeOffsets(start = f / 2, extras = emptyList())
        MainArrange.End -> ArrangeOffsets(start = f, extras = emptyList())
        MainArrange.SpaceBetween ->
            if (count < 2) {
                ArrangeOffsets(start = 0, extras = emptyList())
            } else {
                val parts = distribute(rest = f, weights = List(count - 1) { 1 })
                ArrangeOffsets(start = 0, extras = listOf(0) + parts)
            }
    }
}
