package dev.kuml.io.svg.ui

/** Element of the tiny XML tree used by the tests. */
internal class XElem(
    val name: String,
    val attrs: List<Pair<String, String>>,
    val children: MutableList<XElem> = ArrayList(),
    val text: StringBuilder = StringBuilder(),
) {
    fun attr(key: String): String? = attrs.firstOrNull { it.first == key }?.second

    fun flatten(): List<XElem> = listOf(this) + children.flatMap { it.flatten() }
}

/**
 * Strict mini parser: elements, double-quoted attributes, comments, the five predefined entities and
 * numeric character references. Throws on anything malformed (unbalanced tags, bare `&`, `<` in text,
 * duplicate attributes, invalid XML characters), so a successful parse proves well-formedness.
 */
internal object MiniXml {
    fun parse(xml: String): XElem {
        val p = Parser(xml)
        val root = p.element()
        p.skipWs()
        check(p.i == xml.length) { "Trailing content at ${p.i}" }
        return root
    }

    private class Parser(
        val s: String,
    ) {
        var i = 0

        fun skipWs() {
            while (i < s.length && (s[i] == ' ' || s[i] == '\n' || s[i] == '\t' || s[i] == '\r')) i++
        }

        fun element(): XElem {
            skipWs()
            while (s.startsWith("<!--", i)) {
                i = s.indexOf("-->", i) + 3
                check(i >= 3) { "Unterminated comment" }
                skipWs()
            }
            check(s[i] == '<') { "Expected '<' at $i" }
            i++
            val name = name()
            val attrs = ArrayList<Pair<String, String>>()
            while (true) {
                skipWs()
                if (s[i] == '/') {
                    check(s[i + 1] == '>') { "Bad self-closing at $i" }
                    i += 2
                    return XElem(name = name, attrs = attrs)
                }
                if (s[i] == '>') {
                    i++
                    break
                }
                val k = name()
                skipWs()
                check(s[i] == '=') { "Expected '=' at $i" }
                i++
                skipWs()
                check(s[i] == '"') { "Attribute value must be double-quoted at $i" }
                i++
                val sb = StringBuilder()
                while (s[i] != '"') {
                    check(s[i] != '<') { "'<' in attribute at $i" }
                    sb.append(charOrEntity())
                }
                i++
                check(attrs.none { it.first == k }) { "Duplicate attribute $k" }
                attrs += k to sb.toString()
            }
            val e = XElem(name = name, attrs = attrs)
            while (true) {
                if (s.startsWith("</", i)) {
                    i += 2
                    val close = name()
                    check(close == name) { "Mismatched </$close> for <$name>" }
                    skipWs()
                    check(s[i] == '>') { "Bad end tag at $i" }
                    i++
                    return e
                }
                if (s.startsWith("<!--", i)) {
                    i = s.indexOf("-->", i) + 3
                    continue
                }
                if (s[i] == '<') {
                    e.children += element()
                } else {
                    e.text.append(charOrEntity())
                }
            }
        }

        fun name(): String {
            val start = i
            while (i < s.length && (s[i].isLetterOrDigit() || s[i] == '-' || s[i] == ':' || s[i] == '_' || s[i] == '.')) i++
            check(i > start) { "Expected a name at $start" }
            return s.substring(start, i)
        }

        fun charOrEntity(): String {
            val c = s[i]
            if (c == '&') {
                val end = s.indexOf(';', i)
                check(end > i) { "Bare '&' at $i" }
                val ent = s.substring(i + 1, end)
                i = end + 1
                return when {
                    ent == "amp" -> "&"
                    ent == "lt" -> "<"
                    ent == "gt" -> ">"
                    ent == "quot" -> "\""
                    ent == "apos" -> "'"
                    ent.startsWith("#x") ->
                        ent
                            .substring(2)
                            .toInt(16)
                            .toChar()
                            .toString()
                    ent.startsWith("#") ->
                        ent
                            .substring(1)
                            .toInt()
                            .toChar()
                            .toString()
                    else -> error("Unknown entity &$ent;")
                }
            }
            check(valid(c = c, next = s.getOrNull(i + 1))) { "Invalid XML character U+${c.code.toString(16)} at $i" }
            i++
            if (c.isHighSurrogate()) {
                i++
                return "$c${s[i - 1]}"
            }
            return c.toString()
        }

        fun valid(
            c: Char,
            next: Char?,
        ): Boolean =
            when {
                c == '\t' || c == '\n' || c == '\r' -> true
                c.code < 0x20 -> false
                c.code == 0xFFFE || c.code == 0xFFFF -> false
                c.isHighSurrogate() -> next != null && next.isLowSurrogate()
                c.isLowSurrogate() -> false
                else -> true
            }
    }
}

private const val PRECISION: Int = 1000

/** WCAG relative luminance of `#RRGGBB`. */
internal fun luminance(hex: String): Double {
    fun ch(i: Int): Double {
        val v = hex.substring(1 + 2 * i, 3 + 2 * i).toInt(16) / 255.0
        return if (v <= 0.03928) v / 12.92 else kotlin.math.exp(2.4 * kotlin.math.ln((v + 0.055) / 1.055))
    }
    return 0.2126 * ch(0) + 0.7152 * ch(1) + 0.0722 * ch(2)
}

/** WCAG contrast ratio of two `#RRGGBB` colors. */
internal fun contrast(
    a: String,
    b: String,
): Double {
    val la = luminance(a)
    val lb = luminance(b)
    val hi = maxOf(la, lb)
    val lo = minOf(la, lb)
    return (hi + 0.05) / (lo + 0.05)
}

internal fun round3(v: Double): Double = kotlin.math.round(v * PRECISION) / PRECISION
