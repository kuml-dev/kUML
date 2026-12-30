package dev.kuml.plugin.loader.loader

import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.security.MessageDigest
import java.util.jar.Attributes
import java.util.jar.Manifest
import java.util.zip.ZipInputStream

private const val MAX_JAR_BYTES = 128 * 1024 * 1024
private const val MAX_UNPACKED_BYTES = 256L * 1024 * 1024
private const val MAX_ENTRIES = 100_000
private const val VERSIONS_PREFIX = "META-INF/versions/"
private const val FIRST_MULTI_RELEASE_VERSION = 9

// End of central directory record: 22 bytes plus a comment of at most 65535 bytes.
private const val END_RECORD_BYTES = 22
private const val MAX_COMMENT_BYTES = 0xFFFF

/**
 * A plugin JAR read into memory once: [sha256] and [entries] come from the same bytes, so what is checked is what is
 * loaded.
 *
 * @param entries Content of the file entries, with the entries of a multi-release JAR already applied
 */
internal class PluginJarSnapshot private constructor(
    val file: File,
    val sha256: String,
    val entries: Map<String, ByteArray>,
) {
    /** Limits of [read]; other values are only for tests. */
    class Limits(
        val jarBytes: Int = MAX_JAR_BYTES,
        val unpackedBytes: Long = MAX_UNPACKED_BYTES,
        val entries: Int = MAX_ENTRIES,
    )

    companion object {
        /** @throws IOException if the file is not a readable ZIP within the limits */
        fun read(
            jar: File,
            limits: Limits = Limits(),
        ): PluginJarSnapshot {
            val bytes = readBytes(jar = jar, limit = limits.jarBytes)
            return PluginJarSnapshot(file = jar, sha256 = sha256(bytes), entries = unpack(bytes = bytes, limits = limits))
        }

        fun readBytes(
            jar: File,
            limit: Int = MAX_JAR_BYTES,
        ): ByteArray {
            if (!jar.isFile) throw IOException("not a regular file")
            val bytes = jar.inputStream().use { it.readNBytes(limit + 1) }
            if (bytes.size > limit) throw IOException("the JAR is larger than ${limit / (1024 * 1024)} MiB")
            return bytes
        }

        /** A new [MessageDigest] per call: instances are not thread safe. */
        fun sha256(bytes: ByteArray): String = MessageDigest.getInstance("SHA-256").digest(bytes).toHexString()

        private fun unpack(
            bytes: ByteArray,
            limits: Limits,
        ): Map<String, ByteArray> {
            // ZipInputStream silently returns nothing for garbage and stops early for a truncated file.
            if (!looksLikeZip(bytes)) throw IOException("not a complete ZIP file")
            val entries = LinkedHashMap<String, ByteArray>()
            val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
            var count = 0
            var unpacked = 0L
            ZipInputStream(ByteArrayInputStream(bytes)).use { zip ->
                while (true) {
                    val entry = zip.nextEntry ?: break
                    if (++count > limits.entries) throw IOException("the JAR has too many entries")
                    val content = ByteArrayOutputStream()
                    while (true) {
                        val read = zip.read(buffer)
                        if (read < 0) break
                        // Counted while reading, the size in the entry header is not trusted.
                        unpacked += read
                        if (unpacked > limits.unpackedBytes) throw IOException("the unpacked JAR is too large")
                        content.write(buffer, 0, read)
                    }
                    if (!entry.isDirectory) entries[entry.name] = content.toByteArray()
                }
            }
            applyMultiRelease(entries)
            return entries
        }

        private fun looksLikeZip(bytes: ByteArray): Boolean {
            fun signature(
                offset: Int,
                third: Int,
                fourth: Int,
            ) = bytes[offset] == 'P'.code.toByte() &&
                bytes[offset + 1] == 'K'.code.toByte() &&
                bytes[offset + 2] == third.toByte() &&
                bytes[offset + 3] == fourth.toByte()

            if (bytes.size < END_RECORD_BYTES) return false
            if (!signature(offset = 0, third = 3, fourth = 4) && !signature(offset = 0, third = 5, fourth = 6)) return false
            val last = bytes.size - END_RECORD_BYTES
            val first = maxOf(0, last - MAX_COMMENT_BYTES)
            return (last downTo first).any { signature(offset = it, third = 5, fourth = 6) }
        }

        private fun applyMultiRelease(entries: MutableMap<String, ByteArray>) {
            val manifest = entries["META-INF/MANIFEST.MF"] ?: return
            val multiRelease =
                Manifest(ByteArrayInputStream(manifest)).mainAttributes.getValue(Attributes.Name.MULTI_RELEASE)
            if (!multiRelease.equals("true", ignoreCase = true)) return
            val current = Runtime.version().feature()
            entries.keys
                .filter { it.startsWith(VERSIONS_PREFIX) }
                .mapNotNull { name ->
                    val rest = name.substring(VERSIONS_PREFIX.length)
                    val version = rest.substringBefore('/').toIntOrNull() ?: return@mapNotNull null
                    val target = rest.substringAfter('/', missingDelimiterValue = "")
                    val applies = version in FIRST_MULTI_RELEASE_VERSION..current
                    if (!applies || target.isEmpty() || target.startsWith("META-INF/")) {
                        null
                    } else {
                        Triple(version, target, name)
                    }
                }.sortedBy { it.first }
                .forEach { (_, target, name) -> entries[target] = entries.getValue(name) }
        }
    }
}
