package dev.kuml.ui.validate

/** Severity of a validator finding: errors break `validate`, warnings do not, hints show only when asked for. */
public enum class DiagnosticLevel { Error, Warning, Hint }

/**
 * One finding of the UI validator.
 *
 * [screenId] `null` means the model level; [elementId] `null` means the finding is about the screen
 * (or the model) as a whole; [variant] `null` means the base model, otherwise the name of the variant
 * whose resolved state (or patches) the finding is about.
 */
public data class UiDiagnostic(
    val ruleId: String,
    val level: DiagnosticLevel,
    val message: String,
    val screenId: String?,
    val elementId: String?,
    val variant: String?,
) {
    /** Human-readable location, for example `screens[login]/elements[login.help]@variant:error`. */
    val location: String
        get() =
            buildString {
                if (screenId == null) {
                    append("model")
                } else {
                    append("screens[").append(shownPlain(text = screenId)).append(']')
                }
                if (elementId != null) append("/elements[").append(shownPlain(text = elementId)).append(']')
                if (variant != null) append("@variant:").append(shownPlain(text = variant))
            }
}
