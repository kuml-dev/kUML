package dev.kuml.desktop.preview

import dev.kuml.desktop.i18n.Strings
import dev.kuml.desktop.render.UiViewInfo
import dev.kuml.io.svg.ui.UiArtefactKind
import dev.kuml.io.svg.ui.UiCatalog
import dev.kuml.io.svg.ui.UiCatalogEntry
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain

internal fun uiEntry(
    key: String,
    kind: UiArtefactKind = UiArtefactKind.Screen,
    screenTitle: String = key,
    title: String = screenTitle,
) = UiCatalogEntry(
    key = key,
    kind = kind,
    screenId = key.substringBefore('+').substringBefore('@'),
    screenTitle = screenTitle,
    variantName = null,
    dialogId = null,
    title = title,
)

internal fun uiState(
    keys: List<String> = listOf("home", "orders", "orders+empty"),
    shown: String = "home",
    answered: String? = null,
    total: Int = keys.size,
    serial: Int = 0,
): UiViewState =
    UiViewState(
        info =
            UiViewInfo(
                catalog = UiCatalog(entries = keys.map { uiEntry(key = it) }, total = total, duplicateKey = false),
                shownKey = shown,
                warnings = emptyList(),
            ),
        answeredKey = answered,
        documentSerial = serial,
    )

class UiViewLogicTest :
    FunSpec({
        val strings = Strings.forLanguage("en").previewView.uiViews

        test("no list for a model with one view, a list for several") {
            uiViewModel(view = uiState(keys = listOf("home")), wantedKey = null, hasError = false).visible shouldBe false
            val model = uiViewModel(view = uiState(), wantedKey = null, hasError = false)
            model.visible shouldBe true
            model.markedKey shouldBe "home"
            model.notice shouldBe UiViewNotice.NONE
            model.canPrevious shouldBe false
            model.canNext shouldBe true
        }

        test("a view list of another document is not shown") {
            uiViewModel(view = uiState(serial = 1), wantedKey = null, hasError = false, currentSerial = 2).visible shouldBe false
            uiViewModel(view = null, wantedKey = "x", hasError = true).visible shouldBe false
        }

        test("a choice that is not rendered yet is marked and announced as pending") {
            val model = uiViewModel(view = uiState(), wantedKey = "orders", hasError = false)
            model.markedKey shouldBe "orders"
            model.shownKey shouldBe "home"
            model.notice shouldBe UiViewNotice.PENDING
            uiViewNoticeText(model = model, strings = strings) shouldBe "Updating preview: orders."
        }

        test("a choice that waits for a fixed script names what is shown and exported") {
            val model = uiViewModel(view = uiState(), wantedKey = "orders", hasError = true)
            model.notice shouldBe UiViewNotice.PENDING_ERROR
            uiViewNoticeText(model = model, strings = strings) shouldBe
                "orders will be shown once the script error is fixed. Shown and exported: home."
        }

        test("a removed view falls back, also when only one view is left") {
            val view = uiState(keys = listOf("home"), shown = "home", answered = "orders")
            val model = uiViewModel(view = view, wantedKey = "orders", hasError = false)
            model.visible shouldBe true
            model.notice shouldBe UiViewNotice.FALLBACK
            model.markedKey shouldBe "home"
            uiViewNoticeText(model = model, strings = strings).orEmpty() shouldContain "Showing home."
            // After "Keep this view" the choice is the shown one: notice and list are gone.
            uiViewModel(view = view.copy(answeredKey = "home"), wantedKey = "home", hasError = false).visible shouldBe false
        }

        test("stepping starts at the choice, else at the shown view, and does not wrap") {
            stepViewKey(view = uiState(), wantedKey = null, delta = 1) shouldBe "orders"
            stepViewKey(view = uiState(), wantedKey = "orders", delta = 1) shouldBe "orders+empty"
            stepViewKey(view = uiState(), wantedKey = "gone", delta = 1) shouldBe "orders"
            stepViewKey(view = uiState(), wantedKey = "orders+empty", delta = 1) shouldBe null
            stepViewKey(view = uiState(), wantedKey = null, delta = -1) shouldBe null
            stepViewKey(view = null, wantedKey = null, delta = 1) shouldBe null
        }

        test("labels name the screen, and the id when two screens have the same title") {
            val entries = listOf(uiEntry(key = "a", screenTitle = "List"), uiEntry(key = "b", screenTitle = "List"))
            val ambiguous = ambiguousScreenTitles(entries)
            uiViewLabel(entry = entries[1], ambiguous = ambiguous, strings = strings) shouldBe "List [b]"
            val variant = uiEntry(key = "a+empty", kind = UiArtefactKind.Variant, screenTitle = "List", title = "empty")
            uiViewLabel(entry = variant, ambiguous = emptySet(), strings = strings) shouldBe "Variant: empty (List)"
            uiViewRowText(entry = variant, ambiguous = emptySet(), strings = strings) shouldBe "Variant: empty"
        }

        test("a hostile screen id is shown without control and bidi characters") {
            val entry = uiEntry(key = "x\u202Ey\n", screenTitle = "List")
            uiViewLabel(entry = entry, ambiguous = setOf("List"), strings = strings) shouldBe "List [xy]"
        }
    })
