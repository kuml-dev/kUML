package dev.kuml.mcp.tools

/**
 * Teaching text for LLM clients that author UI wireframe scripts (ADR-0019 wave 2a, decisions 3 and 21).
 *
 * Delivered by `kuml.examples language=ui` (field `authoringGuide`), by the resource `kuml://dsl/reference/ui`
 * and, as the system prompt, by the UI authoring benchmark. Deliberately short (token budget) and English,
 * like the other MCP texts. `UiAuthoringTextTest` checks every rule id against `UiRules`.
 */
internal object UiAuthoringText {
    internal const val RESOURCE_URI: String = "kuml://dsl/reference/ui"

    internal val guide: String =
        """
        # Writing a kUML UI wireframe (ui DSL)

        A wireframe is a script whose last expression is `ui(...)`. Write ONE script, nothing else.

        ```kuml
        ui(name = "Account", lang = "en") {
            screen(title = "Sign in", id = "sign-in") {
                region(kind = RegionKind.Content) {
                    form(title = "Welcome back") {
                        field(label = "Email", kind = FieldKind.Email, required = true, autocomplete = "username", id = "email")
                        action(label = "Sign in", intent = ActionIntent.Primary)
                    }
                }
                variant(name = "Failed") {
                    patch(target = elementRef("email")) { state = UiState.Error(message = "Unknown address") }
                }
            }
        }
        ```

        ## Structure
        - `lang` is required and must be a BCP 47 tag matching the text language, e.g. "de" or "en" (UI-STR-006).
        - A screen needs a non-empty, unique title (UI-STR-001). Content goes into regions:
          exactly one `RegionKind.Content`, at most one Header and one Footer, in the order
          Header, Navigation, Content, Footer (UI-STR-008, UI-STR-009).
        - Use building blocks only inside the scope that allows them (UI-STR-005): a field belongs into a form,
          `col`, `sampleRow` and `whenEmpty` into a collection, `entry` into a detail, `tab` into tabs.

        ## Semantic building blocks (write these, never concrete widgets)
        Write what a thing MEANS; the renderer decides how it looks. Concrete widgets are renderer-internal.
        - Text and media: `text`, `icon`, `image`, `placeholder`, `stat`, `notice`, `chip`, `divider`.
        - Input: `field(label, kind = FieldKind.Text|Secret|Email|Number|Date|Multiline|Search)`, `action(label, intent, emphasis)`.
        - Grouping: `section`, `card`, `form`, `detail` with `entry(label, value)`, `tabs` with `tab`.
        - Data: `collection(title, presentation = CollectionView.Table|List|Cards)` with `col(header)`,
          `sampleRow(...)`, `whenEmpty { }`, `whenLoading { }`, `whenError { }`.
        - Layout: `column`, `row`, `box`, `spacer`. A `dialog(...)` belongs to a screen next to its regions.
        - Texts are shown to users: write them in the language given by `lang`.

        ## Identity and references
        - Give every element that is a target an explicit `id = "kebab-case"` (lower case letters, digits, hyphen; UI-ID-005).
          Ids are unique within a screen (UI-ID-001).
        - Refer to a target ONLY by `elementRef("id")` (elements) or `screenRef("id")` (screens), for example in
          `patch(target = ...)`, `rowTarget = ...` or `returnFocusTo`. Never keep handles in variables.
        - An unknown reference is an error (UI-ID-003). Referring to an id you did not write yourself (a derived id)
          only warns (UI-ID-004), but it breaks when the text changes, so set the id explicitly.
        - Variants: `variant(name = "...") { patch(target = elementRef("x")) { state = ... } }`.
          The variant name `error` additionally needs `variant(name = "error", screenState = UiState.Error(message = "...")) { }` (UI-STA-004).
          An error state needs a non-empty message (UI-STA-003).

        ## Rules that fail most often (E = error, W = warning)
        - UI-VOC-001 E: a collection needs at least one `col`. UI-VOC-003 E: each `sampleRow` has exactly as many cells as columns.
        - UI-VOC-004 E: `tabs` needs tabs and exactly one with `selected = true`.
        - UI-VOC-005 E: `rowTarget` and navigation targets are screens (`screenRef`), not elements.
        - UI-VOC-010 E: choice and toggle fields need consistent options and selection.
        - UI-VOC-011 W: a field outside a form. UI-VOC-012 W: a form without an action, a detail without entries.
        - UI-VOC-013 W: at most one `ActionIntent.Primary` per scope.
        - UI-A11Y-001 E: every interactive element has an accessible name (a label). UI-A11Y-004 E: images need alt text.
        - UI-A11Y-005 E: field labels are not empty. UI-A11Y-018 W: a screen needs a heading (its title).
        - UI-A11Y-008 W: a `FieldKind.Secret` field needs an autocomplete token such as "current-password".
        - UI-DLG-001 E, UI-DLG-004 E: a dialog needs an accessible title and at least one focusable element.

        ## Workflow
        1. `kuml.examples` with `language=ui` (optionally `diagramType` form, list, detail, dashboard) for working scripts.
        2. Write the script, then call `kuml.validate`. Each violation's `constraintId` is the rule id above: fix by rule.
        3. Repeat until there is no error. Warnings are allowed but worth fixing.
        4. `kuml.render` returns the SVG (optional `screen`, `variant`, `textScale`).
        5. `kuml.list_elements` and `kuml.describe` show ids and structure of a script.
        """.trimIndent()
}
