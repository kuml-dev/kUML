package dev.kuml.plugin.api.core

import kotlinx.serialization.Serializable

/**
 * A version with three numeric parts and an optional SemVer pre-release, ordered by SemVer 2.0.0 §11.
 *
 * A pre-release sorts below its release (`1.0.0-rc.1 < 1.0.0`, also `x-SNAPSHOT < x`). Build metadata
 * (`+...`) is ignored and not kept.
 */
@Serializable
public data class PluginVersion(
    val major: Int,
    val minor: Int,
    val patch: Int,
    val preRelease: String? = null,
) : Comparable<PluginVersion> {
    /** A release version without pre-release. */
    public constructor(major: Int, minor: Int, patch: Int) :
        this(major = major, minor = minor, patch = patch, preRelease = null)

    /** Former three-parameter `copy`, kept for binary compatibility. */
    @Deprecated("Binary compatibility", level = DeprecationLevel.HIDDEN)
    public fun copy(
        major: Int = this.major,
        minor: Int = this.minor,
        patch: Int = this.patch,
    ): PluginVersion = PluginVersion(major = major, minor = minor, patch = patch, preRelease = preRelease)

    override fun compareTo(other: PluginVersion): Int {
        val core = compareValuesBy(this, other, { it.major }, { it.minor }, { it.patch })
        if (core != 0) return core
        val own = preRelease
        val theirs = other.preRelease
        return when {
            own == null && theirs == null -> 0
            own == null -> 1
            theirs == null -> -1
            else -> comparePreRelease(left = own, right = theirs)
        }
    }

    override fun toString(): String = if (preRelease == null) "$major.$minor.$patch" else "$major.$minor.$patch-$preRelease"

    public companion object {
        private const val MAX_STRICT_LENGTH = 256
        private const val MAX_CORE_PARTS = 3
        private const val MAX_CORE_DIGITS = 9

        /**
         * Lenient parsing, never throws: non-numeric or missing parts become 0, build metadata is dropped and a
         * malformed pre-release is ignored.
         */
        public fun parse(s: String): PluginVersion {
            val withoutBuild = s.substringBefore('+')
            val parts = withoutBuild.substringBefore('-').split('.').map { it.toIntOrNull() ?: 0 }
            val suffix = if ('-' in withoutBuild) withoutBuild.substringAfter('-') else null
            return PluginVersion(
                major = parts.getOrElse(0) { 0 },
                minor = parts.getOrElse(1) { 0 },
                patch = parts.getOrElse(2) { 0 },
                preRelease = suffix?.takeIf { isPreRelease(it) },
            )
        }

        /**
         * Strict parsing of `major[.minor[.patch]][-pre.release][+build]` (surrounding whitespace allowed,
         * at most 256 characters, up to 9 digits per part). Returns null for anything else.
         */
        public fun parseOrNull(s: String): PluginVersion? {
            val text = s.trim()
            if (text.length > MAX_STRICT_LENGTH) return null
            val build = if ('+' in text) text.substringAfter('+') else null
            if (build != null && !build.split('.').all { isIdentifier(it) }) return null
            val withoutBuild = text.substringBefore('+')
            val suffix = if ('-' in withoutBuild) withoutBuild.substringAfter('-') else null
            if (suffix != null && !isPreRelease(suffix)) return null
            val parts = withoutBuild.substringBefore('-').split('.')
            if (parts.size > MAX_CORE_PARTS) return null
            if (!parts.all { it.length <= MAX_CORE_DIGITS && isNumeric(it) }) return null
            val numbers = parts.map { it.toInt() }
            return PluginVersion(
                major = numbers[0],
                minor = numbers.getOrElse(1) { 0 },
                patch = numbers.getOrElse(2) { 0 },
                preRelease = suffix,
            )
        }

        // Written without regular expressions: a repeated group recurses in java.util.regex on long input.
        private fun isPreRelease(suffix: String): Boolean =
            suffix.split('.').all { isIdentifier(it) && !(isNumeric(it) && it.length > 1 && it.startsWith('0')) }

        private fun isIdentifier(text: String): Boolean =
            text.isNotEmpty() && text.all { it in '0'..'9' || it in 'a'..'z' || it in 'A'..'Z' || it == '-' }

        private fun isNumeric(text: String): Boolean = text.isNotEmpty() && text.all { it in '0'..'9' }

        private fun comparePreRelease(
            left: String,
            right: String,
        ): Int {
            val a = left.split('.')
            val b = right.split('.')
            for (i in 0 until minOf(a.size, b.size)) {
                val result = compareIdentifier(left = a[i], right = b[i])
                if (result != 0) return result
            }
            return a.size.compareTo(b.size)
        }

        private fun compareIdentifier(
            left: String,
            right: String,
        ): Int {
            val leftNumeric = isNumeric(left)
            val rightNumeric = isNumeric(right)
            return when {
                leftNumeric && rightNumeric -> {
                    // Compared as strings: no overflow for arbitrarily large numbers.
                    val a = left.trimStart('0')
                    val b = right.trimStart('0')
                    if (a.length != b.length) a.length.compareTo(b.length) else a.compareTo(b)
                }
                leftNumeric -> -1
                rightNumeric -> 1
                else -> left.compareTo(right)
            }
        }
    }
}
