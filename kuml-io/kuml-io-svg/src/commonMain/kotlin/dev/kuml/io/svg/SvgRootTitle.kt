package dev.kuml.io.svg

import dev.kuml.io.svg.ui.xmlEscape

/** Accessible name of a diagram without a usable name of its own. */
internal const val DEFAULT_SVG_TITLE: String = "kUML diagram"

/** Single-line accessible name: control chars and whitespace runs become one space, trimmed, blank -> default. */
internal fun accessibleSvgTitle(name: String?): String {
    if (name == null) return DEFAULT_SVG_TITLE
    val out = StringBuilder(name.length)
    var pendingSpace = false
    for (c in name) {
        if (c.isWhitespace() || c.isISOControl()) {
            pendingSpace = out.isNotEmpty()
        } else {
            if (pendingSpace) out.append(' ')
            pendingSpace = false
            out.append(c)
        }
    }
    return if (out.isEmpty()) DEFAULT_SVG_TITLE else out.toString()
}

/** `<title>…</title>` for the root svg; the name is untrusted input. No id: ids collide when SVGs are inlined. */
internal fun svgRootTitleElement(name: String?): String = "<title>${xmlEscape(s = accessibleSvgTitle(name = name))}</title>"
