package dev.kuml.ui.layout

/** Plain-text dump of a layout result for golden tests; one line per node, no platform formatting. */
public object UiLayoutDump {
    /** The dump of [r]. */
    public fun toText(r: UiLayoutResult): String =
        buildString {
            for (s in r.screens) {
                append("screen ")
                    .append(s.screenId)
                    .append(' ')
                    .append(s.device.name)
                    .append('\n')
                node(n = s.frame, depth = 1)
                for (d in s.dialogs) {
                    append("  dialog ").append(d.id).append('\n')
                    node(n = d, depth = 2)
                }
                append("reading:\n")
                s.readingOrder.forEach { append("  ").append(it).append('\n') }
                append("interactive:\n")
                for (i in s.interactive) {
                    append("  ")
                        .append(i.id)
                        .append(' ')
                        .append(i.kind.name)
                        .append(' ')
                        .append(rect(i.rect))
                        .append('\n')
                }
            }
            append("warnings:\n")
            for (w in r.warnings) {
                append("  ")
                    .append(w.code)
                    .append(' ')
                    .append(w.severity.name)
                    .append(' ')
                    .append(w.elementId)
                    .append(' ')
                    .append(w.message)
                    .append('\n')
            }
        }

    private fun rect(r: UiRect): String = "${r.x},${r.y} ${r.width}x${r.height}"

    private fun StringBuilder.node(
        n: UiLayoutNode,
        depth: Int,
    ) {
        repeat(depth) { append("  ") }
        append(n.id)
            .append(' ')
            .append(n.kind.name)
            .append(' ')
            .append(rect(n.rect))
        val t = n.text
        if (t != null && t.lines.isNotEmpty()) append(" \"").append(t.lines.joinToString("|")).append('"')
        append('\n')
        n.children.forEach { node(n = it, depth = depth + 1) }
    }
}
