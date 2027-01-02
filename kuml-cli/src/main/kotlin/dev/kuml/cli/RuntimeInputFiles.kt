package dev.kuml.cli

import com.github.ajalt.clikt.core.ProgramResult
import dev.kuml.runtime.Event
import dev.kuml.runtime.TraceFile
import dev.kuml.runtime.loadEvents
import dev.kuml.runtime.loadTrace
import java.io.File
import java.io.IOException

/** Loads a trace file; prints "Failed to load trace: <message>" and exits with [ExitCodes.IO_ERROR] if it is not usable. */
internal fun loadTraceOrExit(file: File): TraceFile = loadOrExit(kind = "trace") { loadTrace(file = file) }

/** Loads an events file; prints "Failed to load events: <message>" and exits with [ExitCodes.IO_ERROR] if it is not usable. */
internal fun loadEventsOrExit(file: File): List<Event> = loadOrExit(kind = "events") { loadEvents(file = file) }

private fun <T> loadOrExit(
    kind: String,
    load: () -> T,
): T =
    try {
        load()
    } catch (e: IllegalArgumentException) {
        exitWithLoadError(kind = kind, message = e.message)
    } catch (e: IOException) {
        exitWithLoadError(kind = kind, message = e.message)
    }

private fun exitWithLoadError(
    kind: String,
    message: String?,
): Nothing {
    System.err.println("Failed to load $kind: $message")
    throw ProgramResult(ExitCodes.IO_ERROR)
}
