package dev.kuml.ui

import io.kotest.assertions.throwables.shouldThrow
import io.kotest.matchers.shouldBe
import kotlinx.serialization.SerializationException
import kotlin.test.Test

class UiJsonRoundTripTest {
    private fun roundTrip(
        what: String,
        model: UiModel,
    ) {
        val text = UiJson.encode(model)
        val back = UiJson.decode(text)
        if (back != model) throw AssertionError("Round trip changed: $what")
    }

    private fun wrap(vararg nodes: UiNode): UiModel =
        UiModel(
            name = "m",
            lang = "en",
            screens =
                listOf(
                    testScreen().copy(
                        regions = listOf(region(kind = RegionKind.Content, children = nodes.toList())),
                        dialogs = emptyList(),
                    ),
                ),
        )

    @Test
    fun everyNodeClass() {
        val nodes = allNodeSamples()
        nodes.size shouldBe 20
        nodes.map { it::class }.toSet().size shouldBe 20
        for (node in nodes) roundTrip(what = node::class.simpleName.orEmpty(), model = wrap(node))
    }

    @Test
    fun wholeModelsAndContainers() {
        roundTrip(what = "UiModel", model = fullModel())
        roundTrip(what = "UiModel metadata", model = modelWithMetadata())
        roundTrip(what = "empty model", model = UiModel(name = "n", lang = "de", screens = emptyList()))
    }

    @Test
    fun everyState() {
        val states =
            listOf(
                UiState.Default,
                UiState.Disabled,
                UiState.Loading,
                UiState.Error(message = "oops"),
                UiState.Error(message = ""),
                UiState.Focused,
                UiState.Selected,
                UiState.Empty,
            )
        for (state in states) {
            val divider = UiDivider(id = "d", width = UiSize.Hug, height = UiSize.Hug, state = state, a11y = testA11y())
            roundTrip(what = "state $state", model = wrap(divider))
        }
    }

    @Test
    fun everySize() {
        val sizes = listOf(UiSize.Hug, UiSize.Fill(weight = 3), UiSize.FixedToken(token = Dimension.Xl), UiSize.FixedDp(dp = 40))
        for (size in sizes) {
            val divider = UiDivider(id = "d", width = size, height = size, state = UiState.Default, a11y = testA11y())
            roundTrip(what = "size $size", model = wrap(divider))
        }
    }

    @Test
    fun everyFieldKindAndLayout() {
        val kinds =
            listOf(
                FieldKind.Text,
                FieldKind.Secret,
                FieldKind.Email,
                FieldKind.Number,
                FieldKind.Date,
                FieldKind.Multiline,
                FieldKind.Search,
                FieldKind.Choice(options = listOf("a", "b")),
                FieldKind.Choice(options = listOf("a"), selection = SelectionMode.Multi, selected = listOf("a")),
                FieldKind.Toggle(on = true),
                FieldKind.Toggle(),
            )
        for (kind in kinds) {
            val f = allNodeSamples().filterIsInstance<UiField>().single().copy(kind = kind)
            roundTrip(what = "field kind $kind", model = wrap(f))
        }
        val layouts = listOf(SectionLayout.Stack, SectionLayout.Grid(columns = 3), SectionLayout.Grid(columns = 0))
        for (layout in layouts) {
            val s = allNodeSamples().filterIsInstance<UiSection>().single().copy(layout = layout)
            roundTrip(what = "section layout $layout", model = wrap(s))
        }
    }

    @Test
    fun a11yWithAllOptionalsSetAndNull() {
        for (a in listOf(fullA11y(), testA11y())) {
            val d = UiDivider(id = "d", width = UiSize.Hug, height = UiSize.Hug, state = UiState.Default, a11y = a)
            roundTrip(what = "a11y", model = wrap(d))
        }
    }

    @Test
    fun collectionSlotsNullEmptyFilled() {
        val c = allNodeSamples().filterIsInstance<UiCollection>().single()
        val variants =
            listOf(
                CollectionSlots(empty = null, loading = null, error = null),
                CollectionSlots(empty = emptyList(), loading = emptyList(), error = emptyList()),
                c.slots,
            )
        for (slots in variants) roundTrip(what = "slots $slots", model = wrap(c.copy(slots = slots)))
    }

    @Test
    fun focusReturnBothForms() {
        for (fr in listOf(FocusReturn.Element(id = "x"), FocusReturn.ScreenStart)) {
            val model =
                UiModel(
                    name = "n",
                    lang = "de",
                    screens = listOf(testScreen().copy(dialogs = listOf(testDialog().copy(returnFocusTo = fr)))),
                )
            roundTrip(what = "focus return $fr", model = model)
        }
    }

    @Test
    fun unknownDiscriminatorFails() {
        val text = UiJson.encode(wrap(allNodeSamples().first())).replace("\"section\"", "\"nonsense\"")
        shouldThrow<SerializationException> { UiJson.decode(text) }
    }

    @Test
    fun unsupportedSchemaVersionFailsOnDecode() {
        val text =
            UiJson
                .encode(
                    UiModel(name = "n", lang = "de", screens = emptyList()),
                ).replace("\"schemaVersion\":1", "\"schemaVersion\":9")
        shouldThrow<IllegalArgumentException> { UiJson.decode(text) }
    }
}
