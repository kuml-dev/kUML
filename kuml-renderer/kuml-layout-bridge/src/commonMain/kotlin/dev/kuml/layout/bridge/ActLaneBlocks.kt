package dev.kuml.layout.bridge

/**
 * Keeps the frames of a lane clear of foreign nodes (UML-0092). The column pass orders every layer on its own, so the
 * box around the members of a frame, which spans several layers, can reach into a node beside it (a branch, a second
 * frame). This step treats every frame as one rigid item and moves items that share a layer apart, inner frames first.
 *
 * Items only move to the right and every level is swept once, so it terminates; without a conflict nothing moves.
 */
internal object ActLaneBlocks {
    private const val EPS = 0.01f

    /**
     * Shifts the entries of [x] (cross-axis position of the nodes of one lane). [blocks] are the node sets of the frames
     * in this lane; a set that only partly overlaps a larger one cannot be kept apart and is ignored. [left] and [right]
     * are the outer edges of a node including its reserved room, relative to its [x].
     */
    fun separate(
        x: MutableMap<String, Float>,
        ids: List<String>,
        blocks: List<Set<String>>,
        layerOf: Map<String, Int>,
        left: (String) -> Float,
        right: (String) -> Float,
    ) {
        val nested = ArrayList<Set<String>>()
        for (b in blocks.sortedByDescending { it.size }) {
            val fits = nested.all { a -> a != b && (a.containsAll(b) || b.none { it in a }) }
            if (fits) nested += b
        }
        if (nested.isEmpty()) return

        class Item(
            val members: List<String>,
        ) {
            val first = members.minOf { layerOf.getValue(it) }
            val last = members.maxOf { layerOf.getValue(it) }

            fun lo(): Float = members.minOf { x.getValue(it) + left(it) }

            fun hi(): Float = members.maxOf { x.getValue(it) + right(it) }
        }

        // Bounded: each recursion step takes strictly smaller blocks.
        fun sweep(
            universe: List<String>,
            inside: List<Set<String>>,
        ) {
            val top = inside.filter { b -> inside.none { it.size > b.size && it.containsAll(b) } }
            val items = ArrayList<Item>()
            for (b in top) {
                val own = universe.filter { it in b }
                sweep(universe = own, inside = inside.filter { it.size < b.size && b.containsAll(it) })
                items += Item(own)
            }
            val framed = top.flatMapTo(HashSet()) { it }
            for (id in universe) if (id !in framed) items += Item(listOf(id))
            val placed = ArrayList<Item>()
            for (item in items.sortedWith(compareBy({ it.lo() + it.hi() }, { it.members.first() }))) {
                val lo = item.lo()
                var shift = 0f
                for (p in placed) {
                    if (p.first > item.last || item.first > p.last) continue
                    shift = maxOf(shift, p.hi() + ActLaneColumnPass.NODE_GAP - lo)
                }
                if (shift > EPS) for (id in item.members) x[id] = x.getValue(id) + shift
                placed += item
            }
        }
        sweep(universe = ids, inside = nested)
    }
}
