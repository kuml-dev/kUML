package dev.kuml.uml

/**
 * Value pins and action input pins (wave D8, UML 2.5.1 16.3 `ValuePin`, `ActionInputPin`).
 *
 * An action input pin owns an action ([UmlPin.fromActionId]); the owned action is an ordinary [UmlActivityNode] of the same
 * activity that no edge touches. Every drawing consumer hides such nodes with [embeddedActionIds] (or the view that does so)
 * and shows the pin as `name = Display(args)`. All functions here are iterative or bounded by [UmlPin.MAX_EXPR_LEVELS];
 * none of them recurses without a bound, whatever the model looks like.
 */
public object UmlPinExpressions {
    /**
     * The IDs of the nodes that are owned by an action input pin of one of [nodes] and exist in [nodes]. Drawing consumers
     * skip these nodes: they have no geometry of their own. The result is never larger than [nodes].
     */
    public fun embeddedActionIds(nodes: Iterable<UmlActivityNode>): Set<String> {
        val ids = HashSet<String>()
        val referenced = HashSet<String>()
        for (n in nodes) {
            ids += n.id
            for (p in n.pins.take(UmlPin.MAX_PER_ACTION)) {
                val from = p.fromActionId ?: continue
                referenced += from
            }
        }
        if (referenced.isEmpty()) return emptySet()
        return referenced.filterTo(HashSet()) { it in ids }
    }

    /**
     * Copies of [nodes] whose action input pins carry the expression text ([UmlPin.resolvedExpression]) that
     * [UmlPin.displayLabel] draws. Nodes without unresolved action input pins are returned as they are, so the function is idempotent.
     */
    public fun resolve(
        nodes: List<UmlActivityNode>,
        activitiesById: Map<String, UmlActivity> = emptyMap(),
    ): List<UmlActivityNode> {
        if (nodes.none { n -> n.pins.any { it.fromActionId != null && it.resolvedExpression == null } }) return nodes
        val byId = HashMap<String, UmlActivityNode>()
        for (n in nodes) if (n.id !in byId) byId[n.id] = n
        return nodes.map { n ->
            if (n.pins.none { it.fromActionId != null && it.resolvedExpression == null }) {
                n
            } else {
                n.copy(
                    pins =
                        n.pins.map { p ->
                            val from = p.fromActionId
                            if (from == null || p.resolvedExpression != null) {
                                p
                            } else {
                                p.copy(resolvedExpression = expression(from = from, byId = byId, activitiesById = activitiesById))
                            }
                        },
                )
            }
        }
    }

    /** The expression of the action [from]: `Display(arg, ...)`, at most [UmlPin.MAX_EXPR_CHARS] characters. */
    public fun expression(
        from: String,
        byId: Map<String, UmlActivityNode>,
        activitiesById: Map<String, UmlActivity> = emptyMap(),
    ): String {
        val sb = StringBuilder()
        append(sb = sb, id = from, level = 1, visited = HashSet(), byId = byId, activitiesById = activitiesById)
        return shortenExpression(sb.toString())
    }

    private fun append(
        sb: StringBuilder,
        id: String,
        level: Int,
        visited: MutableSet<String>,
        byId: Map<String, UmlActivityNode>,
        activitiesById: Map<String, UmlActivity>,
    ) {
        // Budget: once the text is longer than the drawn limit nothing more is expanded (a shared action is expanded again
        // for every pin that names it, so the depth alone does not bound the work).
        if (sb.length > UmlPin.MAX_EXPR_CHARS) return
        val node = byId[id]
        if (node == null || level > UmlPin.MAX_EXPR_LEVELS || !visited.add(id)) {
            sb.append('\u2026')
            return
        }
        val shown = node.displayName(activitiesById).ifBlank { node.kind.name.lowercase() }
        sb.append(cleanExpression(shown.take(UmlPin.MAX_EXPR_CHARS)))
        val args =
            node.pins
                .take(UmlPin.MAX_PER_ACTION)
                .filter { it.direction == UmlPinDirection.IN && (it.fromActionId != null || it.valueText != null) }
        if (args.isNotEmpty()) {
            sb.append('(')
            for ((i, p) in args.withIndex()) {
                if (sb.length > UmlPin.MAX_EXPR_CHARS) {
                    sb.append('\u2026')
                    break
                }
                if (i > 0) sb.append(", ")
                val from = p.fromActionId
                if (from != null) {
                    append(sb = sb, id = from, level = level + 1, visited = visited, byId = byId, activitiesById = activitiesById)
                } else {
                    sb.append(cleanExpression(shortenExpression(p.valueText.orEmpty())))
                }
            }
            sb.append(')')
        }
        visited -= id
    }
}
