package dev.kuml.io.bpmn

/** Collects warnings; single messages are capped, repeated losses are counted per kind. */
internal class BpmnXmlWarnings(
    private val max: Int,
    /** "imported" or "written". */
    private val verb: String,
) {
    private val details = LinkedHashSet<String>()
    private var suppressed = 0
    private val tallies = LinkedHashMap<String, Int>()

    fun warn(message: String) {
        if (details.size < max) {
            details += message
        } else if (message !in details) {
            suppressed++
        }
    }

    /** An element or attribute of the given kind that has no counterpart. */
    fun leftOut(kind: String) {
        val what = if ('@' in kind) "attribute(s)" else "element(s)"
        tally("'${safe(text = kind)}' $what not $verb")
    }

    /** Something that is skipped as a whole; [kind] is a text of this code, never of the document. */
    fun ignored(kind: String) {
        tally("$kind ignored")
    }

    /** Counts [suffix] (a text that follows the number), capped at [MAX_KINDS] distinct kinds. */
    fun tally(suffix: String) {
        val key = if (suffix in tallies || tallies.size < MAX_KINDS) suffix else "other element(s) or attribute(s) not $verb"
        tallies.merge(key, 1, Int::plus)
    }

    /** A document or model string that may appear in a message: shortened, without control, format and line break characters. */
    fun safe(
        text: String,
        maxLength: Int = MAX_ECHO,
    ): String {
        val shortened = if (text.length > maxLength) text.take(maxLength) else text
        val cleaned = StringBuilder(shortened.length)
        shortened.codePoints().forEach { cp -> if (isPrintable(cp)) cleaned.appendCodePoint(cp) }
        return if (text.length > maxLength) "$cleaned…" else cleaned.toString()
    }

    private fun isPrintable(cp: Int): Boolean {
        val type = Character.getType(cp).toByte()
        return !Character.isISOControl(cp) &&
            type != Character.FORMAT &&
            type != Character.LINE_SEPARATOR &&
            type != Character.PARAGRAPH_SEPARATOR &&
            type != Character.SURROGATE
    }

    fun result(): List<String> =
        buildList {
            addAll(details)
            if (suppressed > 0) add("… and $suppressed more warning(s)")
            tallies.forEach { (suffix, n) -> add("$n $suffix") }
        }

    private companion object {
        const val MAX_ECHO = 80
        const val MAX_KINDS = 40
    }
}
