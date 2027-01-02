package dev.kuml.cli

import dev.kuml.render.smil.TraceFileLoader
import dev.kuml.runtime.TraceFile
import java.io.File

/**
 * The `--trace` file of `kuml render` is not usable. [RenderCommand] prints the message and exits with
 * [ExitCodes.IO_ERROR]. An [IllegalArgumentException], so that [RenderPipeline.run] passes it through.
 */
internal class TraceInputException(
    message: String,
) : IllegalArgumentException(message)

/** Reading and using the `--trace` file; every [IllegalArgumentException] becomes a [TraceInputException]. */
internal object TraceInput {
    /** Loads [file] with [TraceFileLoader]; an [java.io.IOException] passes through unchanged. */
    fun load(file: File): TraceFile =
        try {
            TraceFileLoader.load(file = file)
        } catch (e: IllegalArgumentException) {
            throw TraceInputException(e.message.orEmpty())
        }

    /**
     * Runs [block], a trace-driven renderer call. The renderers refuse traces with too many entries; with a
     * [traceFile] that is an error of that file. Without one (demo trace) the exception is not changed.
     */
    fun <T> animating(
        traceFile: File?,
        block: () -> T,
    ): T =
        try {
            block()
        } catch (e: IllegalArgumentException) {
            if (traceFile == null) throw e
            throw TraceInputException("Trace file '${traceFile.name}': ${e.message}")
        }
}
