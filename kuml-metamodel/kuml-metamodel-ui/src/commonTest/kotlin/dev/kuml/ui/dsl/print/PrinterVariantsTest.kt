package dev.kuml.ui.dsl.print

import dev.kuml.ui.FocusTarget
import dev.kuml.ui.Patch
import dev.kuml.ui.ScreenVariant
import dev.kuml.ui.UiModel
import dev.kuml.ui.UiState
import dev.kuml.ui.dsl.elementRef
import dev.kuml.ui.dsl.ui
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.string.shouldNotContain
import kotlin.test.Test

class PrinterVariantsTest {
    private fun base(): UiModel =
        ui(name = "M", lang = "de") {
            screen(title = "A") {
                field(label = "x", id = "x")
                tabs(id = "tabs") {
                    tab(label = "eins", id = "eins") { }
                    tab(label = "zwei", id = "zwei") { }
                }
                dialog(title = "D", returnFocusTo = FocusTarget.ScreenStart, id = "dlg") { }
            }
        }

    private fun withVariants(vararg variants: ScreenVariant): UiModel {
        val model = base()
        return model.copy(screens = listOf(model.screens.single().copy(variants = variants.toList())))
    }

    private fun patch(
        target: String,
        state: UiState? = null,
        open: Boolean? = null,
        tab: String? = null,
    ) = Patch(targetId = target, state = state, open = open, selectedTabId = tab)

    private fun variant(
        name: String = "v",
        screenState: UiState? = null,
        patches: List<Patch> = emptyList(),
    ) = ScreenVariant(name = name, screenState = screenState, patches = patches)

    private fun printed(vararg variants: ScreenVariant): String = UiDslPrinter.print(model = withVariants(*variants))

    private fun rejects(
        part: String,
        vararg variants: ScreenVariant,
    ) {
        shouldThrow<UiPrintException> { UiDslPrinter.print(model = withVariants(*variants)) }.message.orEmpty() shouldContain part
    }

    @Test
    fun anElementWithoutAHandleBeforeTheVariantGetsOneBecauseItIsAlreadyDeclared() {
        val text = printed(variant(patches = listOf(patch(target = "x", state = UiState.Disabled))))
        text shouldContain "variant(\"v\") {\n"
        text shouldContain "patch(field0) { state = UiState.Disabled }"
    }

    @Test
    fun aPatchWithSeveralFieldsIsABlockInTheFixedFieldOrder() {
        val text =
            printed(
                variant(
                    screenState = UiState.Loading,
                    patches =
                        listOf(
                            patch(target = "dlg", state = UiState.Loading, open = true),
                            patch(target = "tabs", tab = "zwei"),
                        ),
                ),
            )
        text shouldContain "variant(\"v\", screenState = UiState.Loading) {"
        text shouldContain "patch(dialog0) {\n                state = UiState.Loading\n                open = true\n            }"
        text shouldContain "patch(tabs0) { selectedTab = tab1 }"
    }

    @Test
    fun anEmptyVariantIsWrittenInOneLine() {
        printed(variant(name = "leer")) shouldContain "variant(\"leer\") { }"
    }

    @Test
    fun errorMessagesAreEscaped() {
        val text = printed(variant(name = "error", screenState = UiState.Error(message = "a \"b\" \$c \\ d\nnext")))
        text shouldContain "UiState.Error(\"a \\\"b\\\" \\\$c \\\\ d\\nnext\")"
    }

    @Test
    fun variantsComeAfterTheDialogs() {
        val text = printed(variant(patches = listOf(patch(target = "dlg", open = true))))
        (text.indexOf("dialog(") < text.indexOf("variant(")) shouldBe true
        text shouldNotContain "elementRef(\"dlg\")"
    }

    @Test
    fun rejectsAVariantTheBuilderCouldNotHaveProduced() {
        rejects(part = "UI-STA-004", variant(name = "error"))
        rejects(part = "UI-STA-003", variant(name = "error", screenState = UiState.Error(message = "")))
        rejects(part = "UI-STA-001", variant(screenState = UiState.Disabled))
        rejects(part = "UI-STA-002", variant(patches = listOf(patch(target = "x"))))
        rejects(
            part = "UI-STA-002",
            variant(patches = listOf(patch(target = "x", state = UiState.Disabled), patch(target = "x", state = UiState.Focused))),
        )
        rejects(part = "UI-STA-002", variant(), variant())
        rejects(part = "UI-STA-001", variant(patches = listOf(patch(target = "x", state = UiState.Loading))))
        rejects(part = "UI-STA-003", variant(patches = listOf(patch(target = "x", state = UiState.Error(message = "")))))
        rejects(part = "UI-STA-007", variant(patches = listOf(patch(target = "x", open = true))))
        rejects(part = "UI-STA-008", variant(patches = listOf(patch(target = "x", tab = "zwei"))))
        rejects(part = "UI-STA-008", variant(patches = listOf(patch(target = "tabs", tab = "x"))))
    }

    @Test
    fun rejectsAnUnknownTarget() {
        rejects(part = "no element of this screen", variant(patches = listOf(patch(target = "nope", state = UiState.Disabled))))
        rejects(part = "no element of this screen", variant(patches = listOf(patch(target = "tabs", tab = "nope"))))
    }

    @Test
    fun twoOpenDialogsAreRejected() {
        val model = withVariants(variant(patches = listOf(patch(target = "dlg", open = true))))
        val screen = model.screens.single()
        val second = screen.dialogs.single().copy(id = "dlg2", open = true)
        val broken = model.copy(screens = listOf(screen.copy(dialogs = screen.dialogs + second)))
        shouldThrow<UiPrintException> { UiDslPrinter.print(model = broken) }.message.orEmpty() shouldContain "UI-DLG-007"
    }

    @Test
    fun aTargetWithoutAHandleUsesElementRef() {
        val model =
            ui(name = "M", lang = "de") {
                screen(title = "A") {
                    collection(id = "list") { sampleRow("c", id = "row") }
                    variant(name = "v") { patch(target = elementRef(id = "row")) { state = UiState.Selected } }
                }
            }
        UiDslPrinter.print(model = model) shouldContain "patch(elementRef(\"row\")) { state = UiState.Selected }"
    }
}
