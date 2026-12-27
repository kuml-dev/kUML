package dev.kuml.ui.validate

/** The order of findings within one bucket (the model level or one screen). */
public object UiDiagnosticOrder {
    /** Variant (base model first), rule id, element id, message: the order [UiValidator] uses within one bucket. */
    public val comparator: Comparator<UiDiagnostic> =
        compareBy<UiDiagnostic>(
            { it.variant != null },
            { it.variant.orEmpty() },
            { it.ruleId },
            { it.elementId.orEmpty() },
            { it.message },
        )
}
