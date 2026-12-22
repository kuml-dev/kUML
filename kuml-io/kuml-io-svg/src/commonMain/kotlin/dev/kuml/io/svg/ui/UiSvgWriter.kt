package dev.kuml.io.svg.ui

/** XML-escapes [s] for text content or (with [attribute]) for a double-quoted attribute value. */
internal fun xmlEscape(
    s: String,
    attribute: Boolean = false,
): String {
    val sb = StringBuilder(s.length + 8)
    var i = 0
    while (i < s.length) {
        val c = s[i]
        when {
            c == '&' -> sb.append("&amp;")
            c == '<' -> sb.append("&lt;")
            c == '>' -> sb.append("&gt;")
            c == '"' -> sb.append("&quot;")
            c == '\'' -> sb.append("&#39;")
            c.isHighSurrogate() ->
                if (i + 1 < s.length && s[i + 1].isLowSurrogate()) {
                    sb.append(c).append(s[i + 1])
                    i++
                } else {
                    sb.append('\uFFFD')
                }
            c.isLowSurrogate() -> sb.append('\uFFFD')
            c == '\t' || c == '\n' || c == '\r' -> sb.append(if (attribute) ' ' else c)
            c.code < 0x20 -> sb.append('\uFFFD')
            c.code == 0xFFFE || c.code == 0xFFFF -> sb.append('\uFFFD')
            else -> sb.append(c)
        }
        i++
    }
    return sb.toString()
}

/** Attribute: a `null` value is left out. */
internal typealias Attr = Pair<String, String?>

/** Tiny deterministic SVG writer: Int-only numbers, attributes in the given order, every dynamic value escaped. */
internal class SvgOut {
    private val sb = StringBuilder()
    private val stack = ArrayList<String>()

    private fun tag(
        name: String,
        attrs: Array<out Attr>,
    ) {
        sb.append('<').append(name)
        for ((k, v) in attrs) {
            if (v != null) {
                sb
                    .append(' ')
                    .append(k)
                    .append("=\"")
                    .append(xmlEscape(s = v, attribute = true))
                    .append('"')
            }
        }
    }

    fun open(
        name: String,
        vararg attrs: Attr,
    ) {
        tag(name = name, attrs = attrs)
        sb.append('>')
        stack += name
    }

    fun leaf(
        name: String,
        vararg attrs: Attr,
    ) {
        tag(name = name, attrs = attrs)
        sb.append("/>")
    }

    fun text(
        name: String,
        content: String,
        vararg attrs: Attr,
    ) {
        tag(name = name, attrs = attrs)
        sb
            .append('>')
            .append(xmlEscape(s = content))
            .append("</")
            .append(name)
            .append('>')
    }

    fun close() {
        val name = stack.removeAt(stack.lastIndex)
        sb.append("</").append(name).append('>')
    }

    fun result(): String {
        check(stack.isEmpty()) { "Unclosed elements: $stack" }
        return sb.toString()
    }
}

internal fun Int.s(): String = this.toString()
