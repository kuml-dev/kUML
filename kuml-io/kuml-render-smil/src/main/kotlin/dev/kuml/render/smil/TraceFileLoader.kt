package dev.kuml.render.smil

import dev.kuml.runtime.TraceFile
import dev.kuml.runtime.loadTrace
import java.io.File

/**
 * Loads a [TraceFile] from a JSON file on disk.
 *
 * Delegates to [loadTrace], with the smaller size cap of [DEFAULT_MAX_BYTES] for rendering: at most
 * one byte more than the cap is read (also from files that report no length, like pipes) and deeply
 * nested JSON is rejected before decoding, to prevent heap and stack exhaustion from malicious inputs.
 * Error messages name the file, never its absolute path or its content.
 *
 * V3.1.31 — STM + Activity SMIL Renderers
 */
public object TraceFileLoader {
    /** Default maximum file size in bytes (5 MB). */
    public const val DEFAULT_MAX_BYTES: Long = 5_000_000L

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
    ): TraceFile = loadTrace(file = file, maxBytes = maxBytes)
}
