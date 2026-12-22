package dev.kuml.ui.dsl.print

import dev.kuml.ui.ActionEmphasis
import dev.kuml.ui.ActionIntent
import dev.kuml.ui.AspectRatio
import dev.kuml.ui.BoxAlign
import dev.kuml.ui.CollectionView
import dev.kuml.ui.CrossAlign
import dev.kuml.ui.Dimension
import dev.kuml.ui.Elevation
import dev.kuml.ui.ErrorSummary
import dev.kuml.ui.FieldKind
import dev.kuml.ui.FormLayout
import dev.kuml.ui.HAlign
import dev.kuml.ui.MainArrange
import dev.kuml.ui.PlaceholderKind
import dev.kuml.ui.RowDensity
import dev.kuml.ui.SelectionMode
import dev.kuml.ui.Severity
import dev.kuml.ui.Spacing
import dev.kuml.ui.Trend
import dev.kuml.ui.TypeStyle
import dev.kuml.ui.UiState
import dev.kuml.ui.dsl.fill
import dev.kuml.ui.dsl.fixed
import dev.kuml.ui.dsl.grid
import dev.kuml.ui.dsl.hug

/** One fixture per building block and per parameter group; expected texts reviewed by hand against the ADR rules. */
internal fun blockFixtures(): List<BlockFixture> =
    listOf(
        BlockFixture(name = "text", expected = "text(\"Hallo\")\n") { text(content = "Hallo") },
        BlockFixture(
            name = "text-params",
            expected = "text(\"Klein\", style = TypeStyle.Caption, width = fill(), height = fixed(dp = 40))\n",
        ) { text(content = "Klein", style = TypeStyle.Caption, width = fill(), height = fixed(dp = 40)) },
        BlockFixture(name = "divider", expected = "divider()\n") { divider() },
        BlockFixture(
            name = "divider-params",
            expected = "divider(id = \"trenner\", width = fixed(Dimension.S))\n",
        ) { divider(id = "trenner", width = fixed(token = Dimension.S)) },
        BlockFixture(name = "icon-decorative", expected = "icon(\"star\")\n") { icon(name = "star") },
        BlockFixture(
            name = "icon-labeled",
            expected = "icon(\"star\", label = \"Favorit\")\n",
        ) { icon(name = "star", label = "Favorit") },
        BlockFixture(name = "image-alt", expected = "image(alt = \"Diagramm\")\n") { image(alt = "Diagramm") },
        BlockFixture(name = "image-decorative", expected = "image(alt = null)\n") { image(alt = null) },
        BlockFixture(
            name = "image-ratio",
            expected = "image(alt = \"Foto\", ratio = AspectRatio.Square, state = UiState.Loading)\n",
        ) { image(alt = "Foto", ratio = AspectRatio.Square, state = UiState.Loading) },
        BlockFixture(name = "placeholder", expected = "placeholder(\"Bild\")\n") { placeholder(label = "Bild") },
        BlockFixture(
            name = "placeholder-params",
            expected = "placeholder(\"Karte\", kind = PlaceholderKind.Map, ratio = AspectRatio.R4x3)\n",
        ) { placeholder(label = "Karte", kind = PlaceholderKind.Map, ratio = AspectRatio.R4x3) },
        BlockFixture(name = "stat", expected = "stat(\"Umsatz\", value = \"12\")\n") { stat(label = "Umsatz", value = "12") },
        BlockFixture(
            name = "stat-params",
            expected = "stat(\"Umsatz\", value = \"12\", delta = \"+1\", trend = Trend.Up)\n",
        ) { stat(label = "Umsatz", value = "12", delta = "+1", trend = Trend.Up) },
        BlockFixture(name = "notice", expected = "notice(\"Achtung\")\n") { notice(message = "Achtung") },
        BlockFixture(
            name = "notice-params",
            expected = "notice(\"Achtung\", severity = Severity.Warning, title = \"Titel\")\n",
        ) { notice(message = "Achtung", severity = Severity.Warning, title = "Titel") },
        BlockFixture(name = "chip", expected = "chip(\"Offen\")\n") { chip(label = "Offen") },
        BlockFixture(
            name = "chip-params",
            expected = "chip(\"Offen\", selectable = true, icon = \"dot\", state = UiState.Selected)\n",
        ) { chip(label = "Offen", selectable = true, icon = "dot", state = UiState.Selected) },
        BlockFixture(name = "spacer", expected = "spacer()\n") { spacer() },
        BlockFixture(
            name = "spacer-size",
            expected = "spacer(size = Spacing.L, height = fixed(dp = 8))\n",
        ) { spacer(size = Spacing.L, height = fixed(dp = 8)) },
        BlockFixture(name = "action", expected = "action(\"Los\")\n") { action(label = "Los") },
        BlockFixture(
            name = "action-params",
            expected =
                "action(\n    \"Löschen\",\n    intent = ActionIntent.Destructive,\n    emphasis = ActionEmphasis.Link,\n" +
                    "    icon = \"trash\",\n    state = UiState.Disabled,\n)\n",
        ) {
            action(
                label = "Löschen",
                intent = ActionIntent.Destructive,
                emphasis = ActionEmphasis.Link,
                icon = "trash",
                state = UiState.Disabled,
            )
        },
        BlockFixture(name = "field", expected = "field(\"Name\")\n") { field(label = "Name") },
        BlockFixture(
            name = "field-params",
            expected =
                "field(\n    \"Name\",\n    required = true,\n    hint = \"Hinweis\",\n    value = \"Max\",\n" +
                    "    placeholder = \"Vorname\",\n    width = fill(2),\n)\n",
        ) { field(label = "Name", required = true, hint = "Hinweis", value = "Max", placeholder = "Vorname", width = fill(weight = 2)) },
        BlockFixture(name = "section", expected = "section {\n    text(\"x\")\n}\n") { section { text(content = "x") } },
        BlockFixture(
            name = "section-params",
            expected =
                "section(\n    \"Titel\",\n    layout = grid(columns = 2),\n    align = CrossAlign.Center,\n" +
                    "    arrange = MainArrange.End,\n    spacing = Spacing.S,\n    padding = Spacing.M,\n) {\n    text(\"x\")\n}\n",
        ) {
            section(
                title = "Titel",
                layout = grid(columns = 2),
                align = CrossAlign.Center,
                arrange = MainArrange.End,
                spacing = Spacing.S,
                padding = Spacing.M,
            ) { text(content = "x") }
        },
        BlockFixture(
            name = "card-defaults-differ-from-section",
            expected =
                "card(\"K\", elevation = Elevation.Raised) {\n    text(\"x\")\n}\n" +
                    "section(\"S\", spacing = Spacing.S) {\n    text(\"y\")\n}\n",
        ) {
            card(title = "K", elevation = Elevation.Raised) { text(content = "x") }
            section(title = "S", spacing = Spacing.S) { text(content = "y") }
        },
        BlockFixture(
            name = "containers",
            expected =
                "column(align = CrossAlign.Center) {\n    text(\"a\")\n}\nrow(align = CrossAlign.Stretch, padding = Spacing.S) {\n" +
                    "    text(\"b\")\n}\nbox(align = BoxAlign.Center, padding = Spacing.Xs) {\n    text(\"c\")\n}\n",
        ) {
            column(align = CrossAlign.Center) { text(content = "a") }
            row(align = CrossAlign.Stretch, padding = Spacing.S) { text(content = "b") }
            box(align = BoxAlign.Center, padding = Spacing.Xs) { text(content = "c") }
        },
        BlockFixture(
            name = "form-params",
            expected =
                "form(\n    \"F\",\n    layout = FormLayout.Inline,\n    errorSummary = ErrorSummary.None,\n" +
                    "    align = CrossAlign.Start,\n    spacing = Spacing.L,\n) {\n    field(\"a\")\n}\n",
        ) {
            form(
                title = "F",
                layout = FormLayout.Inline,
                errorSummary = ErrorSummary.None,
                align = CrossAlign.Start,
                spacing = Spacing.L,
            ) { field(label = "a") }
        },
        BlockFixture(
            name = "detail",
            expected = "detail(\"D\") {\n    entry(\"A\", value = \"1\")\n    entry(\"B\", value = \"2\", id = \"bee\")\n}\n",
        ) {
            detail(title = "D") {
                entry(label = "A", value = "1")
                entry(label = "B", value = "2", id = "bee")
            }
        },
        BlockFixture(
            name = "collection-minimal",
            expected = "collection { }\n",
        ) { collection { } },
        BlockFixture(
            name = "collection-params",
            expected =
                "collection(\"C\", presentation = CollectionView.Cards, density = RowDensity.Compact) {\n" +
                    "    col(\"A\")\n    col(\"B\", width = hug, align = HAlign.End, id = \"bee\")\n" +
                    "    sampleRow(\"1\", \"2\")\n    sampleRow(\"3\", \"4\", state = UiState.Selected, id = \"r\")\n" +
                    "    whenEmpty {\n        text(\"leer\")\n    }\n    whenLoading { }\n}\n",
        ) {
            collection(title = "C", presentation = CollectionView.Cards, density = RowDensity.Compact) {
                col(header = "A")
                col(header = "B", width = hug, align = HAlign.End, id = "bee")
                sampleRow("1", "2")
                sampleRow("3", "4", state = UiState.Selected, id = "r")
                whenEmpty { text(content = "leer") }
                whenLoading { }
            }
        },
        BlockFixture(
            name = "tabs-first-selected-by-default",
            expected = "tabs {\n    tab(\"A\") {\n        text(\"a\")\n    }\n    tab(\"B\") {\n        text(\"b\")\n    }\n}\n",
        ) {
            tabs {
                tab(label = "A") { text(content = "a") }
                tab(label = "B") { text(content = "b") }
            }
        },
        BlockFixture(
            name = "tabs-second-selected",
            expected = "tabs {\n    tab(\"A\") { }\n    tab(\"B\", selected = true) { }\n}\n",
        ) {
            tabs {
                tab(label = "A") { }
                tab(label = "B", selected = true) { }
            }
        },
        BlockFixture(
            name = "tabs-first-selected-explicitly",
            expected = "tabs(\"L\") {\n    tab(\"A\") { }\n    tab(\"B\") { }\n}\n",
        ) {
            tabs(label = "L") {
                tab(label = "A", selected = true) { }
                tab(label = "B") { }
            }
        },
        BlockFixture(
            name = "tabs-several-selected",
            expected = "tabs {\n    tab(\"A\", selected = true) { }\n    tab(\"B\", selected = true) { }\n}\n",
        ) {
            tabs {
                tab(label = "A", selected = true) { }
                tab(label = "B", selected = true) { }
            }
        },
    ).also { check(it.map { f -> f.name }.toSet().size == it.size) }

/** Every `FieldKind` with the text the printer writes for it. */
internal fun fieldKindFixtures(): List<Pair<FieldKind, String>> =
    listOf(
        FieldKind.Text to "field(\"F\")\n",
        FieldKind.Secret to "field(\"F\", kind = FieldKind.Secret)\n",
        FieldKind.Email to "field(\"F\", kind = FieldKind.Email)\n",
        FieldKind.Number to "field(\"F\", kind = FieldKind.Number)\n",
        FieldKind.Date to "field(\"F\", kind = FieldKind.Date)\n",
        FieldKind.Multiline to "field(\"F\", kind = FieldKind.Multiline)\n",
        FieldKind.Search to "field(\"F\", kind = FieldKind.Search)\n",
        FieldKind.Choice(options = listOf("a", "b")) to "field(\"F\", kind = FieldKind.Choice(options = listOf(\"a\", \"b\")))\n",
        FieldKind.Choice(options = listOf("a", "b"), selection = SelectionMode.Multi, selected = listOf("b")) to
            "field(\n    \"F\",\n    kind = FieldKind.Choice(options = listOf(\"a\", \"b\"), selection = SelectionMode.Multi, selected = listOf(\"b\")),\n)\n",
        FieldKind.Toggle() to "field(\"F\", kind = FieldKind.Toggle())\n",
        FieldKind.Toggle(on = true) to "field(\"F\", kind = FieldKind.Toggle(on = true))\n",
    )
