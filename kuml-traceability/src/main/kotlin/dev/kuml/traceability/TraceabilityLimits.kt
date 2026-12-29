package dev.kuml.traceability

/** Thrown when a model or its report exceeds a limit. Nothing is ever cut off silently. */
public class TraceabilityLimitException(
    message: String,
) : IllegalArgumentException(message)

// Scripts can generate arbitrarily large models with a loop.
internal const val MAX_REQUIREMENTS: Int = 5_000
internal const val MAX_RELATIONS: Int = 20_000

// Link entries over all rows; duplicate element ids multiply them.
internal const val MAX_LINK_ENTRIES: Int = 2 * MAX_RELATIONS
internal const val MAX_REPORT_CHARS: Int = 2_000_000

// Traceability checks (TraceabilityChecks): number of findings and length of a quoted id or name.
internal const val MAX_FINDINGS: Int = 1_000
internal const val MAX_LABEL_CHARS: Int = 200

internal fun reportTooLarge(): TraceabilityLimitException =
    TraceabilityLimitException("The traceability report exceeds $MAX_REPORT_CHARS characters; split the model.")
