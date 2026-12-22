package dev.kuml.ui.validate

import dev.kuml.ui.FieldKind
import dev.kuml.ui.UiField
import dev.kuml.ui.UiForm

/** UI-A11Y-008, -020 and -021 (autocomplete of fields). */
internal object A11yFieldRules {
    fun check(
        ctx: ScreenContext,
        walk: A11yWalk,
    ) {
        val secretsOfForm = LinkedHashMap<Int, MutableList<UiField>>()
        val formsByOrdinal = HashMap<Int, UiForm>()
        for (scoped in walk.nodes) {
            val node = scoped.node
            if (node !is UiField) continue
            if (node.kind == FieldKind.Secret) {
                val ac = node.autocomplete?.trim()?.lowercase()
                if (ac == "off") {
                    ctx.sink.add(
                        ruleId = "UI-A11Y-008",
                        message = "Secret field ${shown(text = node.id)} has autocomplete off; password managers need a token.",
                        elementId = node.id,
                    )
                }
                val form = scoped.form
                if (form != null) {
                    secretsOfForm.getOrPut(scoped.formOrdinal) { mutableListOf() } += node
                    formsByOrdinal[scoped.formOrdinal] = form
                }
            } else if (node.autocomplete == null && node.kind !is FieldKind.Toggle) {
                val token = AutocompletePurpose.suggest(label = node.label, lang = ctx.facts.model.lang)
                if (token != null) {
                    ctx.sink.add(
                        ruleId = "UI-A11Y-020",
                        message = "Field ${shown(text = node.id)} looks like the input purpose \"$token\" but has no autocomplete token.",
                        elementId = node.id,
                    )
                }
            }
        }
        for ((ordinal, secrets) in secretsOfForm) {
            if (secrets.size > 1 && secrets.all { it.autocomplete?.trim()?.lowercase() == "current-password" }) {
                val form = formsByOrdinal.getValue(ordinal)
                ctx.sink.add(
                    ruleId = "UI-A11Y-021",
                    message =
                        "Form ${shown(text = form.id)} has ${secrets.size} secret fields that are all current-password; " +
                            "a confirmation field should be new-password.",
                    elementId = form.id,
                )
            }
        }
    }
}
