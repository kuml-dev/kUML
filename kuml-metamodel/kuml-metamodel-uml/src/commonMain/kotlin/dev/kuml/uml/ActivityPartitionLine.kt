package dev.kuml.uml

/** The most partition names [partitionLine] lists before it cuts the line with `… (+n)`. */
public const val MAX_SHOWN_PARTITIONS: Int = 3

/** The longest partition name [partitionLine] shows; a longer one is cut and ends with `…`. */
public const val MAX_PARTITION_LABEL_CHARS: Int = 24

/**
 * Resolves the id of an activity partition to its name, over all partitions of [activities]; the first partition wins
 * on a duplicate id. Unknown ids resolve to `null`. The map is built on the first lookup.
 */
public fun partitionNameResolver(activities: Iterable<UmlActivity>): (String) -> String? {
    // Lazy: most nodes are in at most one partition and never ask for a name.
    val names by lazy {
        val map = HashMap<String, String>()
        for (activity in activities) for (partition in activity.partitions) if (partition.id !in map) map[partition.id] = partition.name
        map
    }
    return { id -> names[id] }
}

/**
 * The line `(B, C)` above the name of an activity node that is in more than one partition (UML 2.5.1 15.6): the node is
 * drawn in the lane of its first partition, the line names the others. Single source for the SVG, LaTeX and Kuiver
 * renderers and the box size estimator.
 *
 * `null` if there is nothing to draw: the node is not an action, call behavior action or object node, or it has at
 * most one distinct partition. A partition without a known, non-blank name ([nameOf]) shows its id. Control characters
 * and the Unicode line and paragraph separators become a space; a name longer than [MAX_PARTITION_LABEL_CHARS] is cut.
 * At most [MAX_SHOWN_PARTITIONS] names are listed, the rest is `… (+n)`. Plain text: the renderer escapes it.
 *
 * Stereotype lines of activity nodes are not drawn yet; if they are added, they go above this line.
 */
public fun UmlActivityNode.partitionLine(nameOf: (String) -> String?): String? {
    if (kind != UmlActivityNodeKind.ACTION &&
        kind != UmlActivityNodeKind.CALL_BEHAVIOR &&
        kind != UmlActivityNodeKind.OBJECT &&
        kind != UmlActivityNodeKind.DATA_STORE
    ) {
        return null
    }
    val rest = partitionIds.distinct().drop(1)
    if (rest.isEmpty()) return null
    val shown = rest.take(MAX_SHOWN_PARTITIONS).map { id -> shortPartitionName(nameOf(id)?.takeIf { it.isNotBlank() } ?: id) }
    val more = rest.size - shown.size
    return shown.joinToString(", ", prefix = "(", postfix = if (more > 0) ", … (+$more))" else ")")
}

/** One line, at most [MAX_PARTITION_LABEL_CHARS] characters, never ending in half a surrogate pair. */
private fun shortPartitionName(raw: String): String {
    // Look one character further than the limit; that is enough to know whether the name must be cut.
    val head = raw.take(MAX_PARTITION_LABEL_CHARS + 1)
    val clean = head.map { if (it.isISOControl() || it == '\u2028' || it == '\u2029') ' ' else it }.joinToString("")
    if (clean.length <= MAX_PARTITION_LABEL_CHARS) return clean
    var cut = clean.take(MAX_PARTITION_LABEL_CHARS - 1)
    if (cut.last().isHighSurrogate()) cut = cut.dropLast(1)
    return "$cut…"
}
