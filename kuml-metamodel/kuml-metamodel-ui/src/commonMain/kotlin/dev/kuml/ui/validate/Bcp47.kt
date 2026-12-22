package dev.kuml.ui.validate

private const val MAX_TAG_LENGTH = 256
private const val MAX_EXTLANGS = 3
private const val PRIVATE_USE = "x"

/**
 * Structural check of a BCP 47 language tag (RFC 5646 `langtag` and `privateuse`), hand-written for
 * common code: no `java.util.Locale`, no regex. Case-insensitive, at most 256 characters. The IANA
 * registry is not consulted; grandfathered tags and language subtags of 4 to 8 letters are not accepted.
 */
internal object Bcp47 {
    fun isValid(tag: String): Boolean {
        if (tag.isEmpty() || tag.length > MAX_TAG_LENGTH) return false
        val parts = tag.split('-')
        if (parts.any { it.isEmpty() }) return false
        return if (parts[0].equals(PRIVATE_USE, ignoreCase = true)) {
            privateUse(parts = parts, from = 0)
        } else {
            langtag(parts = parts)
        }
    }

    private fun langtag(parts: List<String>): Boolean {
        val language = parts[0]
        if (language.length !in 2..3 || !language.all { isAlpha(c = it) }) return false
        var i = 1
        var extlangs = 0
        while (i < parts.size && extlangs < MAX_EXTLANGS && parts[i].length == 3 && parts[i].all { isAlpha(c = it) }) {
            i++
            extlangs++
        }
        if (i < parts.size && parts[i].length == 4 && parts[i].all { isAlpha(c = it) }) i++
        if (i < parts.size && isRegion(part = parts[i])) i++
        while (i < parts.size && isVariant(part = parts[i])) i++
        while (i < parts.size && isSingleton(part = parts[i])) {
            val start = i
            i++
            while (i < parts.size && parts[i].length in 2..8 && parts[i].all { isAlnum(c = it) }) i++
            if (i == start + 1) return false
        }
        if (i < parts.size && parts[i].equals(PRIVATE_USE, ignoreCase = true)) return privateUse(parts = parts, from = i)
        return i == parts.size
    }

    private fun privateUse(
        parts: List<String>,
        from: Int,
    ): Boolean {
        if (parts.size == from + 1) return false
        return (from + 1 until parts.size).all { parts[it].length in 1..8 && parts[it].all { c -> isAlnum(c = c) } }
    }

    private fun isRegion(part: String): Boolean =
        (part.length == 2 && part.all { isAlpha(c = it) }) || (part.length == 3 && part.all { it in '0'..'9' })

    private fun isVariant(part: String): Boolean =
        (part.length in 5..8 && part.all { isAlnum(c = it) }) ||
            (part.length == 4 && part[0] in '0'..'9' && part.all { isAlnum(c = it) })

    private fun isSingleton(part: String): Boolean =
        part.length == 1 && isAlnum(c = part[0]) && !part.equals(PRIVATE_USE, ignoreCase = true)

    private fun isAlpha(c: Char): Boolean = c in 'a'..'z' || c in 'A'..'Z'

    private fun isAlnum(c: Char): Boolean = isAlpha(c = c) || c in '0'..'9'
}
