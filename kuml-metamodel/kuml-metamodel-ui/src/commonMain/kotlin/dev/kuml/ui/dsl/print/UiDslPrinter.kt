package dev.kuml.ui.dsl.print

import dev.kuml.ui.UiModel

/**
 * Prints a [UiModel] as DSL text that builds the same model again (ADR-0019 1.3). The text is the
 * `ui(...) { ... }` expression; it carries no imports, because the script host supplies
 * `dev.kuml.ui.*` and `dev.kuml.ui.dsl.*` (wave 1d-2).
 *
 * What is printed is exactly what differs from the defaults of the model's schema version, with
 * ids, handles and references made as the rules of 1.3 say: `id = "..."` only where the id differs
 * from the derived one, a handle only for a reference that points backwards in the text, otherwise
 * `elementRef("...")` / `screenRef("...")` with the resolved id. Regions are written in canonical
 * order, strings are escaped, the line width is 100.
 *
 * Only models the builder can produce can be printed. A model it could not have produced (a state
 * the matrix forbids, an invalid explicit id, a `null` accessibility field where the standard is
 * set, a block in a scope that does not offer it, a dangling reference, ...) raises
 * [UiPrintException] instead of printing a script that builds something else. [UiModel.metadata]
 * has no DSL form: it is not printed, and a `// TODO` comment line says so.
 */
public object UiDslPrinter {
    /** Returns the script text for [model], ending with a line break. */
    public fun print(model: UiModel): String {
        val ids = IdAudit.run(model = model)
        val first = PrintSession(model = model, ids = ids, plan = null)
        first.printModel()
        first.validateReferences()
        val plan = PrintPlan.from(data = first.data, model = model)
        val second = PrintSession(model = model, ids = ids, plan = plan)
        second.printModel()
        return second.out.toString()
    }
}
