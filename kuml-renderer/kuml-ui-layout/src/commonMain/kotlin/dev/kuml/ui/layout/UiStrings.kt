package dev.kuml.ui.layout

/** Texts the renderer produces itself (ADR-0019 2.7). Free author text is never translated. */
public enum class UiString {
    Required,
    EmptyMarker,
    CollectionEmpty,
    CollectionLoading,
    CollectionError,
    TrendUp,
    TrendDown,
    TrendFlat,
    ErrorPrefix,
    SeverityInfo,
    SeveritySuccess,
    SeverityWarning,
    SeverityError,
    Loading,
}

/** String table per language: `de` and `en`; the primary subtag decides, unknown languages use `en`. */
public object UiStrings {
    private val en: List<Pair<UiString, String>> =
        listOf(
            UiString.Required to "Required",
            UiString.EmptyMarker to "No data",
            UiString.CollectionEmpty to "No entries",
            UiString.CollectionLoading to "Loading",
            UiString.CollectionError to "Data could not be loaded",
            UiString.TrendUp to "rising",
            UiString.TrendDown to "falling",
            UiString.TrendFlat to "unchanged",
            UiString.ErrorPrefix to "Error:",
            UiString.SeverityInfo to "Note",
            UiString.SeveritySuccess to "Success",
            UiString.SeverityWarning to "Warning",
            UiString.SeverityError to "Error",
            UiString.Loading to "Loading",
        )

    private val de: List<Pair<UiString, String>> =
        listOf(
            UiString.Required to "Pflichtfeld",
            UiString.EmptyMarker to "Keine Daten",
            UiString.CollectionEmpty to "Keine Einträge",
            UiString.CollectionLoading to "Wird geladen",
            UiString.CollectionError to "Daten konnten nicht geladen werden",
            UiString.TrendUp to "steigend",
            UiString.TrendDown to "fallend",
            UiString.TrendFlat to "unverändert",
            UiString.ErrorPrefix to "Fehler:",
            UiString.SeverityInfo to "Hinweis",
            UiString.SeveritySuccess to "Erfolg",
            UiString.SeverityWarning to "Warnung",
            UiString.SeverityError to "Fehler",
            UiString.Loading to "Wird geladen",
        )

    /** The table for [lang] (primary subtag, lower case; fallback `en`). */
    public fun of(lang: String): Map<UiString, String> {
        val primary = lang.substringBefore('-').substringBefore('_').lowercase()
        return (if (primary == "de") de else en).toMap()
    }
}
