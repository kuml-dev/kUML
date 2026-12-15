package dev.kuml.io.xmi

/** Gives every node a unique `xmi:id` (an NCName) derived from its raw id, in pre-order. */
internal object XmiIdAssigner {
    fun assign(root: XNode) = assign(listOf(root))

    /** Several roots share one id space (the model first, then the stereotype applications). */
    fun assign(roots: List<XNode>) {
        val used = HashSet<String>()
        val nextSuffix = HashMap<String, Int>()
        for (root in roots) {
            val pending = ArrayDeque<XNode>()
            pending.addLast(root)
            while (pending.isNotEmpty()) {
                val node = pending.removeLast()
                node.xmiId = unique(base = toNcName(node.rawId), used = used, nextSuffix = nextSuffix)
                for (index in node.children.indices.reversed()) {
                    val child = node.children[index]
                    if (child is XChild.Element) pending.addLast(child.node)
                }
            }
        }
    }

    private fun unique(
        base: String,
        used: MutableSet<String>,
        nextSuffix: MutableMap<String, Int>,
    ): String {
        if (used.add(base)) return base
        var n = nextSuffix[base] ?: 2
        while (!used.add("$base-$n")) n++
        nextSuffix[base] = n + 1
        return "$base-$n"
    }

    /** `::` becomes `.`; only `A-Z a-z 0-9 . _ -` stay; the first character is a letter or `_`. */
    fun toNcName(raw: String): String {
        val replaced = raw.replace("::", ".")
        if (replaced.isEmpty()) return "_"
        val result = StringBuilder(replaced.length + 1)
        for (c in replaced) {
            result.append(if (isAsciiLetter(c) || c in '0'..'9' || c == '.' || c == '_' || c == '-') c else '_')
        }
        if (!isAsciiLetter(result[0]) && result[0] != '_') result.insert(0, '_')
        return result.toString()
    }

    private fun isAsciiLetter(c: Char): Boolean = c in 'a'..'z' || c in 'A'..'Z'
}
