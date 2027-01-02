package dev.kuml.render.smil

import dev.kuml.runtime.KumlRuntimeJson
import dev.kuml.runtime.TraceFile
import java.io.ByteArrayOutputStream
import java.io.File

/**
 * Loads a [TraceFile] from a JSON file on disk.
 *
 * Reads at most one byte more than the size cap (also from files that report no length, like pipes)
 * and rejects deeply nested JSON before decoding, to prevent heap and stack exhaustion from malicious
 * inputs. Error messages name the file, never its absolute path or its content.
 *
 * V3.1.31 — STM + Activity SMIL Renderers
 */
public object TraceFileLoader {
    /** Default maximum file size in bytes (5 MB). */
    public const val DEFAULT_MAX_BYTES: Long = 5_000_000L

    /** Deepest nesting of objects and arrays a trace file may have. */
    private const val MAX_NESTING_DEPTH = 128

    /** A schema string that is safe to repeat in an error message. */
    private val KUML_SCHEMA_ID = Regex("""kuml\.[a-z]+\.v\d{1,3}""")

    /**
     * Loads a [TraceFile] from [file].
     *
     * @param file The JSON file to load. Must exist and be readable.
     * @param maxBytes Maximum allowed file size in bytes. Defaults to [DEFAULT_MAX_BYTES].
     * @return The decoded [TraceFile].
     * @throws IllegalArgumentException if the file exceeds [maxBytes], is nested deeper than 128 levels,
     *   is not valid JSON of a trace, or the schema string does not match [TraceFile.SCHEMA].
     * @throws java.io.IOException if the file cannot be read.
     */
    public fun load(
        file: File,
        maxBytes: Long = DEFAULT_MAX_BYTES,
    ): TraceFile {
        val bytes = readAtMost(file = file, limit = maxBytes)
        require(bytes != null) {
            "Trace file '${file.name}' exceeds the maximum size of $maxBytes bytes."
        }

        val raw = String(bytes, Charsets.UTF_8)
        require(!exceedsNestingDepth(text = raw, maxDepth = MAX_NESTING_DEPTH)) {
            "Trace file '${file.name}' is nested deeper than $MAX_NESTING_DEPTH levels."
        }

        val traceFile =
            try {
                KumlRuntimeJson.decodeFromString(TraceFile.serializer(), raw)
            } catch (
                // SerializationException is a subtype. Its message quotes the input, so neither it nor the
                // cause is passed on.
                @Suppress("SwallowedException") e: IllegalArgumentException,
            ) {
                throw IllegalArgumentException(
                    "Invalid trace file '${file.name}': not a valid ${TraceFile.SCHEMA} JSON file.",
                )
            }

        require(traceFile.schema == TraceFile.SCHEMA) {
            val found =
                if (KUML_SCHEMA_ID.matches(traceFile.schema)) "schema '${traceFile.schema}'" else "an unsupported schema"
            "Trace file '${file.name}' has $found, expected '${TraceFile.SCHEMA}'."
        }

        return traceFile
    }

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
}
