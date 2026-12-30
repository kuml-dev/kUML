package dev.kuml.cli.plugin

import java.nio.ByteBuffer
import java.nio.charset.CharacterCodingException
import java.nio.charset.CodingErrorAction
import java.util.zip.CRC32
import java.util.zip.DataFormatException
import java.util.zip.Inflater

/** Why a JAR cannot be published, and what its author can do. */
internal class ReleaseProblem(
    val message: String,
    val fix: String,
)

internal class ReleaseProblemException(
    val problem: ReleaseProblem,
) : RuntimeException(problem.message)

internal class RegistryJarLimits(
    val maxEntries: Int = 50_000,
    val maxTotalSize: Long = 256L shl 20,
    val maxManifestSize: Int = 1 shl 20,
)

/**
 * Reads `kuml-plugin.json` from a JAR held in memory, with the rules of the registry check
 * (`plugins.kuml.dev/scripts/lib/jar.mjs`); keep both in step. Only a strict subset of ZIP is accepted, so that
 * no other reader can see different content: one disk, no ZIP64, no encryption, stored or deflate, local headers
 * back to back from offset 0 up to the central directory and identical to it, every entry inflated and checked.
 *
 * `java.util.zip.ZipFile` is not used: it accepts much of what the registry refuses.
 */
internal object RegistryJar {
    private const val LOCAL = 0x04034b50L
    private const val CENTRAL = 0x02014b50L
    private const val END = 0x06054b50L
    private const val DESCRIPTOR = 0x08074b50L
    private const val ZIP64_LOCATOR = 0x07064b50L
    private const val ALLOWED_FLAGS = 0x2 or 0x4 or 0x8 or 0x800
    private const val STORED = 0
    private const val DEFLATED = 8
    private const val NONE_16 = 0xffff
    private const val NONE_32 = 0xffffffffL
    private const val END_LENGTH = 22
    private const val CENTRAL_LENGTH = 46
    private const val LOCAL_LENGTH = 30
    private const val CHUNK = 64 * 1024
    private const val MANIFEST = "kuml-plugin.json"
    private val VERSIONED_MANIFEST = Regex("""META-INF/versions/[^/]+/kuml-plugin\.json/?""", RegexOption.IGNORE_CASE)

    private const val REBUILD = "build the JAR with the standard Gradle or JDK jar tooling and publish it under a new version."
    private const val MANIFEST_FIX = "put exactly one kuml-plugin.json at the root of the JAR and publish it under a new version."

    private class Entry(
        val flags: Int,
        val method: Int,
        val crc: Long,
        val compressedSize: Long,
        val size: Long,
        val offset: Long,
        val nameStart: Int,
        val nameLength: Int,
        val name: String,
    )

    private class Directory(
        val entries: List<Entry>,
        val offset: Long,
    )

    /**
     * Bytes of the only `kuml-plugin.json`. Nothing is loaded, executed or written.
     *
     * @throws ReleaseProblemException if the JAR is not acceptable
     */
    fun readManifest(
        jar: ByteArray,
        limits: RegistryJarLimits = RegistryJarLimits(),
    ): ByteArray {
        val directory = centralDirectory(jar = jar, limits = limits)
        var expected = 0L
        var manifest: ByteArray? = null
        for (entry in directory.entries.sortedBy { it.offset }) {
            if (entry.offset != expected) broken("gap or overlap between entries")
            val (start, next) = localHeader(jar = jar, entry = entry, limit = directory.offset)
            val isManifest = entry.name == MANIFEST
            if (isManifest && entry.size > limits.maxManifestSize) overLimit("kuml-plugin.json is too large")
            val content = content(jar = jar, entry = entry, start = start, keep = isManifest)
            if (isManifest) manifest = content
            expected = next
        }
        if (expected != directory.offset) broken("unlisted data before the central directory")
        return manifest ?: fail(message = "the JAR has no kuml-plugin.json at its root", fix = MANIFEST_FIX)
    }

    private fun centralDirectory(
        jar: ByteArray,
        limits: RegistryJarLimits,
    ): Directory {
        if (jar.size < END_LENGTH + 4 || u32(bytes = jar, at = 0) != LOCAL) broken("it does not start with a local file header")
        val end = jar.size - END_LENGTH
        if (u32(bytes = jar, at = end) != END ||
            u16(bytes = jar, at = end + 20) != 0
        ) {
            broken("no end of central directory record at the end of the file")
        }
        val onDisk = u16(bytes = jar, at = end + 8)
        val total = u16(bytes = jar, at = end + 10)
        val size = u32(bytes = jar, at = end + 12)
        val offset = u32(bytes = jar, at = end + 16)
        if (u16(bytes = jar, at = end + 4) != 0 ||
            u16(bytes = jar, at = end + 6) != 0 ||
            onDisk != total
        ) {
            broken("split archives are not supported")
        }
        if (total == NONE_16 || size == NONE_32 || offset == NONE_32) broken("ZIP64 is not supported")
        if (end >= 20 && u32(bytes = jar, at = end - 20) == ZIP64_LOCATOR) broken("ZIP64 is not supported")
        if (offset + size != end.toLong()) broken("the central directory does not end at the end record")
        // Before anything is allocated per entry.
        if (total > limits.maxEntries) overLimit("more than ${limits.maxEntries} entries")

        val decoder =
            Charsets.UTF_8
                .newDecoder()
                .onMalformedInput(CodingErrorAction.REPORT)
                .onUnmappableCharacter(CodingErrorAction.REPORT)
        val names = HashSet<String>()
        val entries = ArrayList<Entry>(total)
        var position = offset.toInt()
        var totalSize = 0L
        repeat(total) {
            if (position + CENTRAL_LENGTH > end || u32(bytes = jar, at = position) != CENTRAL) broken("malformed central directory")
            val nameLength = u16(bytes = jar, at = position + 28)
            val extraLength = u16(bytes = jar, at = position + 30)
            val commentLength = u16(bytes = jar, at = position + 32)
            val next = position + CENTRAL_LENGTH + nameLength + extraLength + commentLength
            if (next > end) broken("malformed central directory")
            val flags = u16(bytes = jar, at = position + 8)
            val method = u16(bytes = jar, at = position + 10)
            val compressedSize = u32(bytes = jar, at = position + 20)
            val entrySize = u32(bytes = jar, at = position + 24)
            val entryOffset = u32(bytes = jar, at = position + 42)
            if (flags and ALLOWED_FLAGS.inv() != 0) broken("encrypted or otherwise unsupported entry")
            if (method != STORED && method != DEFLATED) broken("unsupported compression method")
            if (compressedSize == NONE_32 || entrySize == NONE_32 || entryOffset == NONE_32) broken("ZIP64 is not supported")
            if (u16(bytes = jar, at = position + 34) != 0) broken("split archives are not supported")
            val nameStart = position + CENTRAL_LENGTH
            checkExtra(jar = jar, start = nameStart + nameLength, length = extraLength)
            val name =
                try {
                    decoder.decode(ByteBuffer.wrap(jar, nameStart, nameLength)).toString()
                } catch (e: CharacterCodingException) {
                    broken("an entry name is not valid UTF-8")
                }
            if (!names.add(name)) {
                if (name == MANIFEST) fail(message = "the JAR contains kuml-plugin.json more than once", fix = MANIFEST_FIX)
                broken("duplicate entry name")
            }
            if (name.lowercase() == "$MANIFEST/" || VERSIONED_MANIFEST.matches(name)) {
                fail(message = "the JAR contains a second, shadowing kuml-plugin.json", fix = MANIFEST_FIX)
            }
            totalSize += entrySize
            entries +=
                Entry(
                    flags = flags,
                    method = method,
                    crc = u32(bytes = jar, at = position + 16),
                    compressedSize = compressedSize,
                    size = entrySize,
                    offset = entryOffset,
                    nameStart = nameStart,
                    nameLength = nameLength,
                    name = name,
                )
            position = next
        }
        if (position != end) broken("the central directory has trailing bytes")
        // Declared sizes, checked before anything is inflated; inflating is capped at the declared size.
        if (totalSize > limits.maxTotalSize) overLimit("more than ${limits.maxTotalSize} bytes uncompressed")
        return Directory(entries = entries, offset = offset)
    }

    private fun checkExtra(
        jar: ByteArray,
        start: Int,
        length: Int,
    ) {
        val end = start + length
        var position = start
        while (position < end) {
            if (position + 4 > end) broken("malformed extra field")
            val id = u16(bytes = jar, at = position)
            position += 4 + u16(bytes = jar, at = position + 2)
            if (id == 1) broken("ZIP64 is not supported")
        }
        if (position != end) broken("malformed extra field")
    }

    /** Checks the local header of [entry]; where its data starts and where the next header starts. */
    private fun localHeader(
        jar: ByteArray,
        entry: Entry,
        limit: Long,
    ): Pair<Int, Long> {
        if (entry.offset + LOCAL_LENGTH > limit ||
            u32(bytes = jar, at = entry.offset.toInt()) != LOCAL
        ) {
            broken("malformed local file header")
        }
        val at = entry.offset.toInt()
        val nameLength = u16(bytes = jar, at = at + 26)
        val extraLength = u16(bytes = jar, at = at + 28)
        val start = entry.offset + LOCAL_LENGTH + nameLength + extraLength
        if (start + entry.compressedSize > limit) broken("an entry reaches into the central directory")
        val sameName =
            nameLength == entry.nameLength &&
                (0 until nameLength).all { jar[at + LOCAL_LENGTH + it] == jar[entry.nameStart + it] }
        if (u16(bytes = jar, at = at + 6) != entry.flags || u16(bytes = jar, at = at + 8) != entry.method || !sameName) {
            broken("local header and central directory differ")
        }
        checkExtra(jar = jar, start = at + LOCAL_LENGTH + nameLength, length = extraLength)

        val local = listOf(u32(bytes = jar, at = at + 14), u32(bytes = jar, at = at + 18), u32(bytes = jar, at = at + 22))
        val central = listOf(entry.crc, entry.compressedSize, entry.size)
        var next = start + entry.compressedSize
        if (entry.flags and 0x8 != 0) {
            if (entry.method != DEFLATED) broken("data descriptor on a stored entry")
            if (local.indices.any { local[it] != 0L && local[it] != central[it] }) broken("local header and central directory differ")
            if (next + 16 > limit || u32(bytes = jar, at = next.toInt()) != DESCRIPTOR) broken("data descriptor missing")
            if (central.indices.any { u32(bytes = jar, at = next.toInt() + 4 + 4 * it) != central[it] }) {
                broken("data descriptor and central directory differ")
            }
            next += 16
        } else if (local != central) {
            broken("local header and central directory differ")
        }
        return start.toInt() to next
    }

    /** Checks size and CRC of [entry]; its bytes only if [keep], otherwise nothing is collected. */
    private fun content(
        jar: ByteArray,
        entry: Entry,
        start: Int,
        keep: Boolean,
    ): ByteArray? {
        val crc = CRC32()
        // With keep, the size is at most the manifest limit.
        val kept = if (keep) ByteArray(entry.size.toInt()) else null
        val compressed = entry.compressedSize.toInt()
        if (entry.method == STORED) {
            if (entry.compressedSize != entry.size) broken("an entry does not have its declared size")
            crc.update(jar, start, compressed)
            kept?.let { jar.copyInto(destination = it, startIndex = start, endIndex = start + compressed) }
        } else {
            inflate(jar = jar, entry = entry, start = start, crc = crc, kept = kept)
        }
        if (crc.value != entry.crc) broken("CRC mismatch")
        return kept
    }

    private fun inflate(
        jar: ByteArray,
        entry: Entry,
        start: Int,
        crc: CRC32,
        kept: ByteArray?,
    ) {
        val inflater = Inflater(true)
        try {
            inflater.setInput(jar, start, entry.compressedSize.toInt())
            val chunk = ByteArray(CHUNK)
            var total = 0L
            while (!inflater.finished()) {
                val count = inflater.inflate(chunk)
                if (count == 0) {
                    // Truncated input or a preset dictionary: no further progress is possible.
                    if (inflater.finished()) break
                    broken("an entry cannot be inflated to its declared size")
                }
                if (total + count > entry.size) broken("an entry cannot be inflated to its declared size")
                crc.update(chunk, 0, count)
                kept?.let { chunk.copyInto(destination = it, destinationOffset = total.toInt(), endIndex = count) }
                total += count
            }
            if (inflater.bytesRead != entry.compressedSize) broken("compressed data ends early")
            if (total != entry.size) broken("an entry does not have its declared size")
        } catch (e: DataFormatException) {
            broken("an entry cannot be inflated to its declared size")
        } finally {
            inflater.end()
        }
    }

    private fun u16(
        bytes: ByteArray,
        at: Int,
    ): Int = (bytes[at].toInt() and 0xff) or ((bytes[at + 1].toInt() and 0xff) shl 8)

    private fun u32(
        bytes: ByteArray,
        at: Int,
    ): Long = u16(bytes = bytes, at = at).toLong() or (u16(bytes = bytes, at = at + 2).toLong() shl 16)

    private fun broken(reason: String): Nothing = fail(message = "the artefact is not an acceptable JAR: $reason", fix = REBUILD)

    private fun overLimit(reason: String): Nothing = fail(message = "the artefact exceeds a limit: $reason", fix = REBUILD)

    private fun fail(
        message: String,
        fix: String,
    ): Nothing = throw ReleaseProblemException(ReleaseProblem(message = message, fix = fix))
}
