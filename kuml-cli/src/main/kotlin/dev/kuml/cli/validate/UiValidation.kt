package dev.kuml.cli.validate

import dev.kuml.io.svg.ui.validate.UiRenderValidator
import dev.kuml.ui.UiModel
import dev.kuml.ui.validate.DiagnosticLevel
import dev.kuml.ui.validate.UiDiagnostic

/**
 * `kuml validate` for UI wireframe models (ADR-0019 wave 1d-2).
 *
 * [check] runs [UiRenderValidator.validateAll]: the model rules of `UiValidator` plus the layout and theme
 * rules, with the default layout and the wireframe theme. `UiValidator` is deliberately not called a second
 * time, because `validateAll` already includes it and a second call would report every finding twice.
 *
 * All text that reaches the terminal or JSON goes through [sanitize] (defence in depth: the validator already
 * cuts embedded user values to 40 characters and removes control characters, the rule texts themselves are
 * not touched by it).
 */
internal object UiValidation {
    /** Pseudo rule id for a validation that could not complete (not a rule of the ADR). */
    const val INTERNAL_RULE_ID = "UI-INTERNAL"

    private const val DEFAULT_MAX = 500

    /**
     * All findings of [model], errors, warnings and hints, in validator order. Never throws: a hostile model
     * (for example an extremely deep tree) that makes the validation fail yields one [INTERNAL_RULE_ID] error.
     */
    fun check(model: UiModel): List<UiDiagnostic> =
        try {
            UiRenderValidator.validateAll(model = model)
        } catch (e: Exception) {
            listOf(internalFailure(e))
        } catch (e: StackOverflowError) {
            listOf(internalFailure(e))
        }

    private fun internalFailure(cause: Throwable): UiDiagnostic =
        UiDiagnostic(
            ruleId = INTERNAL_RULE_ID,
            level = DiagnosticLevel.Error,
            message = "UI validation could not complete: ${cause::class.simpleName}",
            screenId = null,
            elementId = null,
            variant = null,
        )

    /** The finding as a violation of the shared report shape (category `ui`). Text is sanitized. */
    fun toViolation(d: UiDiagnostic): StructuralViolation =
        StructuralViolation(
            id = sanitize(text = d.ruleId),
            severity = severityOf(d.level),
            message = sanitize(text = d.message),
            location = sanitize(text = d.location),
            category = "ui",
        )

    fun severityOf(level: DiagnosticLevel): String =
        when (level) {
            DiagnosticLevel.Error -> "error"
            DiagnosticLevel.Warning -> "warning"
            DiagnosticLevel.Hint -> "hint"
        }

    /**
     * [text] made safe for terminal and JSON output: line breaks and tabs become spaces, other control
     * characters (C0, DEL, C1) and the bidirectional controls (U+061C, U+200E, U+200F, U+202A to U+202E,
     * U+2066 to U+2069) are removed, and the result is cut to [max] characters, marked with `...`.
     */
    fun sanitize(
        text: String,
        max: Int = DEFAULT_MAX,
    ): String {
        // Bounded work for a hostile input: look at a prefix that is long enough to still fill [max] after removals.
        val prefix = text.take(max * 2 + 1)
        val cleaned = StringBuilder(prefix.length)
        for (c in prefix) {
            when {
                c == '\n' || c == '\r' || c == '\t' -> cleaned.append(' ')
                isRemoved(c) -> Unit
                else -> cleaned.append(c)
            }
        }
        return if (cleaned.length > max || text.length > prefix.length) cleaned.take(max).toString() + "..." else cleaned.toString()
    }

    private fun isRemoved(c: Char): Boolean {
        val code = c.code
        return code < 0x20 ||
            code == 0x7f ||
            code in 0x80..0x9f ||
            code == 0x061c ||
            code == 0x200e ||
            code == 0x200f ||
            code in 0x202a..0x202e ||
            code in 0x2066..0x2069
    }
}
