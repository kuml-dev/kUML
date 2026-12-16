package dev.kuml.io.xmi

/** Collects warnings; details are capped, left-out element types are counted and summarised in one line. */
internal class Warnings(
    private val max: Int,
    private val scopeLabel: String = "OMG XMI export (${OmgXmi.SCOPE_TEXT})",
) {
    private val details = mutableListOf<String>()
    private var suppressed = 0
    private val leftOutCounts = LinkedHashMap<String, Int>()
    private val ignoredCounts = LinkedHashMap<String, Int>()

    fun warn(message: String) {
        if (details.size < max) details += message else suppressed++
    }

    /** An element of a type this export does not cover. */
    fun leftOut(kind: String) {
        leftOutCounts.merge(capped(counts = leftOutCounts, kind = kind), 1, Int::plus)
    }

    /** Hostile input may carry unlimited distinct names; beyond [MAX_KINDS] they are counted together. */
    private fun capped(
        counts: Map<String, Int>,
        kind: String,
    ): String = if (kind in counts || counts.size < MAX_KINDS) kind else "other"

    /** An element or attribute of another namespace, or an unknown feature, that is not read (import only). */
    fun ignored(kind: String) {
        ignoredCounts.merge(capped(counts = ignoredCounts, kind = kind), 1, Int::plus)
    }

    /** A model string that may appear in a message: shortened, without control, format and line break characters. */
    fun safe(text: String): String {
        val shortened = if (text.length > MAX_ECHO) text.take(MAX_ECHO) else text
        val cleaned = StringBuilder(shortened.length)
        // By code point: valid pairs (emoji) stay, a lone surrogate (also one cut by the shortening) goes.
        shortened.codePoints().forEach { cp -> if (isPrintable(cp)) cleaned.appendCodePoint(cp) }
        return if (text.length > MAX_ECHO) "$cleaned…" else cleaned.toString()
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
            if (leftOutCounts.isNotEmpty()) {
                val list = leftOutCounts.entries.joinToString(", ") { (kind, n) -> "$n x $kind" }
                add(
                    "$scopeLabel left out ${leftOutCounts.values.sum()} element(s): $list",
                )
            }
            if (ignoredCounts.isNotEmpty()) {
                val list = ignoredCounts.entries.joinToString(", ") { (kind, n) -> "$n x $kind" }
                add(
                    "$scopeLabel ignored ${ignoredCounts.values.sum()} element(s)/attribute(s) " +
                        "of other namespaces or unknown features: $list",
                )
            }
        }

    private companion object {
        const val MAX_ECHO = 80
        const val MAX_KINDS = 200
    }
}
