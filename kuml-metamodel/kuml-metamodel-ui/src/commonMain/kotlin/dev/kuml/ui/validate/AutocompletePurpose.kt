package dev.kuml.ui.validate

private class PurposeRule(
    val token: String,
    val words: Set<String>,
    val stems: List<String>,
)

/**
 * Heuristic for UI-A11Y-020: which WCAG 1.3.5 input purpose a field label suggests. Word lists exist for
 * German and English only. Short words must match a whole word (so "ort" does not hit "Passwort"), longer
 * stems (6 or more letters) may appear anywhere in the letters of the label. Linear in the label length,
 * no regular expression.
 */
internal object AutocompletePurpose {
    private val rules: List<PurposeRule> =
        listOf(
            PurposeRule(token = "username", words = emptySet(), stems = listOf("benutzername", "nutzername", "username")),
            PurposeRule(token = "email", words = setOf("email", "mail"), stems = listOf("emailadresse", "emailaddress")),
            PurposeRule(token = "given-name", words = setOf("vorname"), stems = listOf("vorname", "firstname", "givenname")),
            PurposeRule(
                token = "family-name",
                words = setOf("nachname"),
                stems = listOf("nachname", "familienname", "lastname", "surname", "familyname"),
            ),
            PurposeRule(
                token = "bday",
                words = setOf("birthday"),
                stems = listOf("geburtsdatum", "geburtstag", "birthday", "birthdate", "dateofbirth"),
            ),
            PurposeRule(
                token = "postal-code",
                words = setOf("plz", "zip", "postcode"),
                stems = listOf("postleitzahl", "postalcode", "zipcode"),
            ),
            PurposeRule(
                token = "street-address",
                words = emptySet(),
                stems = listOf("strasse", "stra\u00dfe", "adresse", "address", "anschrift"),
            ),
            PurposeRule(token = "address-level2", words = setOf("ort", "stadt", "city", "town"), stems = listOf("wohnort")),
            PurposeRule(token = "country-name", words = setOf("land", "country"), stems = listOf("country")),
            PurposeRule(
                token = "tel",
                words = setOf("tel", "phone", "handy", "mobil"),
                stems = listOf("telefon", "telephone", "handynummer", "mobilnummer"),
            ),
            PurposeRule(
                token = "organization",
                words = setOf("firma", "company"),
                stems = listOf("organisation", "organization", "firmenname", "unternehmen"),
            ),
            PurposeRule(token = "name", words = setOf("name"), stems = emptyList()),
        )

    /** The suggested token for [label] in [lang] (BCP 47), or `null` when none is suggested. */
    fun suggest(
        label: String,
        lang: String,
    ): String? {
        val primary = lang.substringBefore('-').lowercase()
        if (primary != "de" && primary != "en") return null
        val words = mutableListOf<String>()
        val compact = StringBuilder()
        val current = StringBuilder()
        for (c in label.lowercase()) {
            if (c.isLetterOrDigit()) {
                current.append(c)
                if (c.isLetter()) compact.append(c)
            } else if (current.isNotEmpty()) {
                words += current.toString()
                current.clear()
            }
        }
        if (current.isNotEmpty()) words += current.toString()
        val letters = compact.toString()
        val wordSet = words.toHashSet()
        for (rule in rules) {
            if (rule.words.any { it in wordSet } || rule.stems.any { it in letters }) return rule.token
        }
        return null
    }
}
