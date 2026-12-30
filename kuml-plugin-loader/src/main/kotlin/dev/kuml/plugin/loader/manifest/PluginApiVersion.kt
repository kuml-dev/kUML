package dev.kuml.plugin.loader.manifest

/** A plugin API version `major.minor`. */
internal data class PluginApiVersion(
    val major: Int,
    val minor: Int,
) {
    override fun toString(): String = "$major.$minor"

    companion object {
        // ASCII digits only, no leading zeros, at most 4 digits per part: no overflow possible.
        private val FORMAT = Regex("""(0|[1-9][0-9]{0,3})\.(0|[1-9][0-9]{0,3})""")

        /** Null unless [text] is exactly `major.minor`. */
        fun parseOrNull(text: String): PluginApiVersion? {
            val match = FORMAT.matchEntire(text) ?: return null
            val (major, minor) = match.destructured
            return PluginApiVersion(major = major.toInt(), minor = minor.toInt())
        }
    }
}
