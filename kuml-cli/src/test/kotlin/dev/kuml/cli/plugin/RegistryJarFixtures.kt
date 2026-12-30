package dev.kuml.cli.plugin

import java.io.ByteArrayOutputStream
import java.util.zip.CRC32
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/** A JAR as the JDK tooling writes it: deflated entries with data descriptors, directories stored. */
internal fun jarBytes(
    entries: Map<String, ByteArray>,
    method: Int = ZipEntry.DEFLATED,
): ByteArray {
    val out = ByteArrayOutputStream()
    ZipOutputStream(out).use { zip ->
        entries.forEach { (name, content) ->
            val entry = ZipEntry(name)
            if (method == ZipEntry.STORED || name.endsWith('/')) {
                entry.method = ZipEntry.STORED
                entry.size = content.size.toLong()
                entry.compressedSize = content.size.toLong()
                entry.crc = CRC32().apply { update(content) }.value
            }
            zip.putNextEntry(entry)
            zip.write(content)
            zip.closeEntry()
        }
    }
    return out.toByteArray()
}

/** Replaces every occurrence of [from] by [to], which has the same length; the structure stays as it is. */
internal fun ByteArray.patched(
    from: String,
    to: String,
): ByteArray {
    require(from.length == to.length)
    return toString(Charsets.ISO_8859_1).replace(from, to).toByteArray(Charsets.ISO_8859_1)
}

/** A manifest that can be published; a null value leaves the field out. */
internal fun manifestJson(vararg overrides: Pair<String, String?>): ByteArray {
    val fields =
        linkedMapOf<String, String?>(
            "schemaVersion" to "1",
            "id" to "\"dev.kuml.test.plugin\"",
            "name" to "\"P\"",
            "version" to "\"1.2.0\"",
            "pluginApiVersion" to "\"1.0\"",
            "extensions" to """[{"category":"theme","implementation":"dev.kuml.cli.plugin.CanaryPlugin","id":"e"}]""",
            "permissions" to "[]",
        )
    overrides.forEach { (name, value) -> fields[name] = value }
    return fields
        .filterValues { it != null }
        .entries
        .joinToString(prefix = "{", postfix = "}") { "\"${it.key}\":${it.value}" }
        .toByteArray()
}
