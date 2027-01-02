package dev.kuml.runtime

import java.io.ByteArrayOutputStream
import java.io.File

/** Default size limit of trace and event files: about twice the largest token-flow trace (100000 entries). */
internal const val MAX_JSON_FILE_BYTES: Long = 50_000_000L

/** Deepest nesting of objects and arrays a trace or events file may have. */
internal const val MAX_JSON_NESTING_DEPTH: Int = 128

/** A schema string that is safe to repeat in an error message. */
private val KUML_SCHEMA_ID = Regex("""kuml\.[a-z]+\.v\d{1,3}""")

/**
 * Reads [file] with at most [maxBytes] bytes, rejects deeply nested JSON and hands the text to [decode].
 *
 * [kind] (`"trace"` or `"events"`) and [schema] only appear in the error messages. The messages name
 * the file, never its absolute path or its content.
 *
 * @throws IllegalArgumentException if the file is too large, too deeply nested or cannot be decoded.
 * @throws java.io.IOException if the file cannot be read.
 */
internal fun <T> decodeBoundedJson(
    file: File,
    kind: String,
    schema: String,
    maxBytes: Long,
    decode: (String) -> T,
): T {
    val bytes = readAtMost(file = file, limit = maxBytes)
    require(bytes != null) {
        "${label(kind)} file '${file.name}' exceeds the maximum size of $maxBytes bytes."
    }

    val raw = String(bytes, Charsets.UTF_8)
    require(!exceedsNestingDepth(text = raw, maxDepth = MAX_JSON_NESTING_DEPTH)) {
        "${label(kind)} file '${file.name}' is nested deeper than $MAX_JSON_NESTING_DEPTH levels."
    }

    return try {
        decode(raw)
    } catch (
        // SerializationException is a subtype. Its message quotes the input, so neither it nor the
        // cause is passed on.
        @Suppress("SwallowedException") e: IllegalArgumentException,
    ) {
        throw IllegalArgumentException("Invalid $kind file '${file.name}': not a valid $schema JSON file.")
    }
}

/**
 * Rejects a file whose schema string [found] differs from [expected]. Only a well-formed kUML schema
 * id is repeated in the message.
 */
internal fun requireSchema(
    file: File,
    kind: String,
    found: String,
    expected: String,
) {
    require(found == expected) {
        val description = if (KUML_SCHEMA_ID.matches(found)) "schema '$found'" else "an unsupported schema"
        "${label(kind)} file '${file.name}' has $description, expected '$expected'."
    }
}

private fun label(kind: String): String = kind.replaceFirstChar { it.uppercase() }

/**
 * The content of [file], or `null` if it is longer than [limit] bytes. Only uses plain `read`: the
 * bulk reads of [java.io.FileInputStream] ask for the position and fail on pipes.
 */
private fun readAtMost(
    file: File,
    limit: Long,
): ByteArray? =
    file.inputStream().use { input ->
        val content = ByteArrayOutputStream()
        val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
        var read = input.read(buffer)
        while (read >= 0) {
            content.write(buffer, 0, read)
            if (content.size() > limit) return null
            read = input.read(buffer)
        }
        content.toByteArray()
    }

/** `true` if objects and arrays in [text] nest deeper than [maxDepth]; brackets inside strings do not count. */
private fun exceedsNestingDepth(
    text: String,
    maxDepth: Int,
): Boolean {
    var depth = 0
    var inString = false
    var escaped = false
    for (char in text) {
        when {
            escaped -> escaped = false
            inString && char == '\\' -> escaped = true
            char == '"' -> inString = !inString
            inString -> Unit
            char == '{' || char == '[' -> if (++depth > maxDepth) return true
            char == '}' || char == ']' -> depth--
        }
    }
    return false
}
