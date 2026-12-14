package dev.kuml.uml

/** Why the super partition of an [UmlActivityPartition] is ignored (UML-0090). A self reference is a [CYCLE]. */
public enum class PartitionDefect { UNKNOWN_PARENT, CYCLE, TOO_DEEP }

/**
 * The hierarchy of the partitions of one activity (UML-0090), the single source for validation, layout, XMI export,
 * script renderer and BPMN mapping. Safe against hostile input: only the first [UmlActivity.MAX_PARTITIONS] distinct IDs
 * count; an unusable [UmlActivityPartition.superPartitionId] (unknown or beyond that cap, member of a cycle, more than
 * [UmlActivityPartition.MAX_PARTITION_DEPTH] levels) is listed in [defects] and the partition is treated as top-level.
 * A partition that only hangs below a cycle stays a valid child. All walks are iterative and bounded.
 */
public class ActivityPartitionTree private constructor(
    /** All partitions, outer before inner (preorder); top-level partitions and siblings keep their list order. */
    public val preorder: List<UmlActivityPartition>,
    /** Partition ID to the reason its super partition is ignored. */
    public val defects: Map<String, PartitionDefect>,
    private val parents: Map<String, String>,
    private val children: Map<String, List<UmlActivityPartition>>,
) {
    private val byId: Map<String, UmlActivityPartition> = preorder.associateBy { it.id }

    /** `true` if at least one partition lies inside another. */
    public val isNested: Boolean get() = parents.isNotEmpty()

    /** ID of the effective super partition, `null` for a top-level, defective or unknown partition. */
    public fun parentOf(id: String): String? = parents[id]

    /** Direct sub-partitions in list order. */
    public fun childrenOf(id: String): List<UmlActivityPartition> = children[id].orEmpty()

    /** `0` for a top-level (or unknown) partition. */
    public fun depthOf(id: String): Int = (path(id).size - 1).coerceAtLeast(0)

    /** The chain from the top-level partition down to [id]; empty for an unknown ID. */
    public fun path(id: String): List<UmlActivityPartition> {
        val result = ArrayList<UmlActivityPartition>()
        var current = byId[id]
        while (current != null && result.size <= UmlActivityPartition.MAX_PARTITION_DEPTH) {
            result += current
            current = parents[current.id]?.let { byId[it] }
        }
        result.reverse()
        return result
    }

    public companion object {
        public fun of(partitions: List<UmlActivityPartition>): ActivityPartitionTree {
            val list = partitions.distinctBy { it.id }.take(UmlActivity.MAX_PARTITIONS)
            val ids = list.mapTo(HashSet()) { it.id }
            val defects = LinkedHashMap<String, PartitionDefect>()
            val raw = HashMap<String, String>()
            for (p in list) {
                val parent = p.superPartitionId ?: continue
                if (parent in ids) raw[p.id] = parent else defects[p.id] = PartitionDefect.UNKNOWN_PARENT
            }
            // Members of a cycle: the walk upwards returns to the start.
            val onCycle = HashSet<String>()
            for (p in list) {
                val visited = HashSet<String>()
                var current = raw[p.id]
                while (current != null && current != p.id && visited.add(current)) current = raw[current]
                if (current == p.id) onCycle += p.id
            }
            for (id in onCycle) {
                raw.remove(id)
                defects[id] = PartitionDefect.CYCLE
            }
            // Depth over the now acyclic parents.
            val tooDeep =
                list.map { it.id }.filter { id ->
                    var depth = 0
                    var current = raw[id]
                    while (current != null && depth <= UmlActivityPartition.MAX_PARTITION_DEPTH) {
                        depth++
                        current = raw[current]
                    }
                    depth > UmlActivityPartition.MAX_PARTITION_DEPTH
                }
            for (id in tooDeep) {
                raw.remove(id)
                defects[id] = PartitionDefect.TOO_DEEP
            }
            val children = LinkedHashMap<String, MutableList<UmlActivityPartition>>()
            for (p in list) raw[p.id]?.let { children.getOrPut(it) { mutableListOf() } += p }
            val preorder = ArrayList<UmlActivityPartition>(list.size)
            val stack = ArrayList<UmlActivityPartition>()
            for (p in list.asReversed()) if (p.id !in raw) stack += p
            while (stack.isNotEmpty()) {
                val p = stack.removeAt(stack.lastIndex)
                preorder += p
                stack.addAll(children[p.id].orEmpty().asReversed())
            }
            return ActivityPartitionTree(preorder = preorder, defects = defects, parents = raw, children = children)
        }
    }
}
