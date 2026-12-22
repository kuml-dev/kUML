package dev.kuml.ui.validate

/**
 * One validator rule as the spec table lists it. [checkedOnModel] is `false` for a rule that cannot be
 * checked on a resolved [dev.kuml.ui.UiModel] (UI-STR-002: the builder rejects it while building).
 */
data class UiRule(
    val id: String,
    val level: DiagnosticLevel,
    val summary: String,
    val checkedOnModel: Boolean = true,
)

private fun rule(
    id: String,
    level: DiagnosticLevel,
    summary: String,
): UiRule = UiRule(id = id, level = level, summary = summary)

/**
 * The rules of wave 1d-0a (ADR-0019 4.1 and 4.2): UI-DLG, UI-ID and UI-STR. Rule ids are stable and
 * never reused; UI-STR-007 is a deliberate gap.
 */
object UiRules {
    private val e = DiagnosticLevel.Error
    private val w = DiagnosticLevel.Warning
    private val h = DiagnosticLevel.Hint

    /** All rules in id order per family. */
    val all: List<UiRule> =
        listOf(
            rule(id = "UI-DLG-001", level = e, summary = "dialog without an accessible name"),
            rule(id = "UI-DLG-002", level = e, summary = "returnFocusTo is unknown, inside the dialog or not focusable"),
            rule(id = "UI-DLG-003", level = e, summary = "initialFocus is unknown, outside the dialog, not focusable or disabled"),
            rule(id = "UI-DLG-004", level = e, summary = "dialog without a focusable element"),
            rule(id = "UI-DLG-005", level = w, summary = "closeOnEscape is false"),
            rule(id = "UI-DLG-006", level = w, summary = "initial focus lands on a destructive action"),
            rule(id = "UI-DLG-007", level = e, summary = "more than one dialog is open in a resolved state"),
            rule(id = "UI-DLG-008", level = e, summary = "dialog role is neither Dialog nor AlertDialog"),
            rule(id = "UI-DLG-009", level = h, summary = "destructive action in a dialog with role Dialog"),
            rule(id = "UI-DLG-010", level = w, summary = "two or more footer actions but no way to cancel"),
            rule(id = "UI-DLG-011", level = h, summary = "primary action is not the last footer action"),
            rule(id = "UI-DLG-012", level = e, summary = "dialog open in the base model must return focus to the screen start"),
            rule(id = "UI-DLG-013", level = w, summary = "alert dialog without a description"),
            rule(id = "UI-ID-001", level = e, summary = "duplicate id in a screen, or an element id equal to the screen id"),
            rule(id = "UI-ID-002", level = w, summary = "derived id with a numeric suffix because of a slug collision"),
            rule(id = "UI-ID-003", level = e, summary = "reference to an unknown id"),
            rule(id = "UI-ID-004", level = w, summary = "reference to a derived id"),
            rule(id = "UI-ID-005", level = e, summary = "id violates the character rule"),
            rule(id = "UI-STR-001", level = e, summary = "empty screen title or duplicate screen id"),
            UiRule(
                id = "UI-STR-002",
                level = e,
                summary = "implicit content next to an explicit region (enforced by the builder)",
                checkedOnModel = false,
            ),
            rule(id = "UI-STR-003", level = w, summary = "several navigation regions without distinct labels"),
            rule(id = "UI-STR-004", level = w, summary = "duplicate screen title"),
            rule(id = "UI-STR-005", level = e, summary = "building block not allowed in its scope"),
            rule(id = "UI-STR-006", level = e, summary = "model language missing or not a valid BCP 47 tag"),
            rule(id = "UI-STR-008", level = e, summary = "more than one Header, Content or Footer region, or no Content region"),
            rule(id = "UI-STR-009", level = e, summary = "regions not in canonical order"),
        )

    private val index: Map<String, UiRule> = all.associateBy { it.id }

    /** The rule with the given id, or `null`. */
    fun byId(id: String): UiRule? = index[id]

    internal fun levelOf(id: String): DiagnosticLevel = index[id]?.level ?: DiagnosticLevel.Error
}
