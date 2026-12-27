package dev.kuml.ui.dsl

/**
 * A hard error of the builder. [ruleId] is the ADR-0019 rule id (for example `UI-ID-005`) or `null`
 * where the ADR names no rule. The message starts with `"<ruleId>: "` when a rule id is given.
 */
public class UiBuildException(
    public val ruleId: String?,
    message: String,
) : IllegalArgumentException(if (ruleId == null) message else "$ruleId: $message")

private const val MAX_QUOTED_LENGTH = 40

/** Quotes a user-supplied string for an error message, cut to a bounded length. */
internal fun quoted(value: String): String {
    val cut = if (value.length > MAX_QUOTED_LENGTH) value.take(MAX_QUOTED_LENGTH) + "..." else value
    return "\"$cut\""
}
