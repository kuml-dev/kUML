package dev.kuml.runtime

import kotlinx.serialization.builtins.ListSerializer
import java.io.File

/**
 * Lädt eine Event-Liste aus einer JSON-Datei (Schema `kuml.events.v1`).
 * Akzeptiert zusätzlich ein nacktes JSON-Array von Events (`[{"name":"confirm"}]`).
 *
 * Reads at most [maxBytes] bytes (default 50 MB) and rejects JSON nested deeper than 128 levels.
 * Error messages name the file, never its absolute path or its content.
 *
 * @throws IllegalArgumentException if the file is too large, too deeply nested, not valid JSON of
 *   events, or has a schema other than [EventFile.SCHEMA].
 * @throws java.io.IOException if the file cannot be read.
 */
@JvmOverloads
public fun loadEvents(
    file: File,
    maxBytes: Long = MAX_JSON_FILE_BYTES,
): List<Event> {
    val eventFile =
        decodeBoundedJson(file = file, kind = "events", schema = EventFile.SCHEMA, maxBytes = maxBytes) { raw ->
            // No trimStart(): it would copy the whole text.
            if (raw.firstOrNull { !it.isWhitespace() } == '[') {
                EventFile(events = KumlRuntimeJson.decodeFromString(ListSerializer(Event.serializer()), raw))
            } else {
                KumlRuntimeJson.decodeFromString(EventFile.serializer(), raw)
            }
        }
    requireSchema(file = file, kind = "events", found = eventFile.schema, expected = EventFile.SCHEMA)
    return eventFile.events
}

/** Schreibt einen Trace als JSON-Datei (Schema `kuml.trace.v1`). */
public fun writeTrace(
    trace: List<TraceEntry>,
    file: File,
    modelId: String? = null,
) {
    val tf = TraceFile(modelId = modelId, entries = trace)
    file.parentFile?.mkdirs()
    file.writeText(KumlRuntimeJson.encodeToString(TraceFile.serializer(), tf))
}

/**
 * Lädt einen Trace aus einer JSON-Datei (Schema `kuml.trace.v1`; a missing `schema` field is valid).
 *
 * Reads at most [maxBytes] bytes (default 50 MB) and rejects JSON nested deeper than 128 levels.
 * Error messages name the file, never its absolute path or its content.
 *
 * @throws IllegalArgumentException if the file is too large, too deeply nested, not valid JSON of a
 *   trace, or has a schema other than [TraceFile.SCHEMA].
 * @throws java.io.IOException if the file cannot be read.
 */
@JvmOverloads
public fun loadTrace(
    file: File,
    maxBytes: Long = MAX_JSON_FILE_BYTES,
): TraceFile {
    val traceFile =
        decodeBoundedJson(file = file, kind = "trace", schema = TraceFile.SCHEMA, maxBytes = maxBytes) { raw ->
            KumlRuntimeJson.decodeFromString(TraceFile.serializer(), raw)
        }
    requireSchema(file = file, kind = "trace", found = traceFile.schema, expected = TraceFile.SCHEMA)
    return traceFile
}
