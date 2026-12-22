package dev.kuml.ui.validate

import dev.kuml.ui.FieldKind
import dev.kuml.ui.UiField

private const val MAX_LISTED = 5

/** A stable key for a field kind; never `KClass.simpleName` (unreliable on JS and Wasm). */
private fun kindKey(kind: FieldKind): String =
    when (kind) {
        FieldKind.Text -> "text"
        FieldKind.Secret -> "secret"
        FieldKind.Email -> "email"
        FieldKind.Number -> "number"
        FieldKind.Date -> "date"
        FieldKind.Multiline -> "multiline"
        FieldKind.Search -> "search"
        is FieldKind.Choice -> "choice"
        is FieldKind.Toggle -> "toggle"
    }

private class Repeated(
    val label: String,
) {
    var count = 0
    val screens = LinkedHashSet<String>()
}

/** UI-A11Y-010 over the whole model (WCAG 3.3.7 redundant entry). */
internal object A11yModelRules {
    fun check(
        facts: ModelFacts,
        sink: DiagnosticSink,
    ) {
        val groups = LinkedHashMap<String, Repeated>()
        for ((position, screen) in facts.model.screens.withIndex()) {
            for (scoped in facts.a11yWalks[position].nodes) {
                val field = scoped.node as? UiField ?: continue
                if (field.kind == FieldKind.Secret || field.label.isBlank()) continue
                val key = kindKey(kind = field.kind) + "|" + field.label.trim().lowercase()
                val group = groups.getOrPut(key) { Repeated(label = field.label.trim()) }
                group.count += 1
                if (group.screens.size < MAX_LISTED) group.screens.add(screen.id)
            }
        }
        for ((key, group) in groups) {
            if (group.count < 2) continue
            val kind = key.substringBefore('|')
            val listed = group.screens.joinToString(separator = ", ") { shown(text = it) }
            sink.add(
                ruleId = "UI-A11Y-010",
                message =
                    "The $kind field ${shown(text = group.label)} is entered ${group.count} times in the model " +
                        "(screens: $listed); ask for it only once or prefill it.",
            )
        }
    }
}
