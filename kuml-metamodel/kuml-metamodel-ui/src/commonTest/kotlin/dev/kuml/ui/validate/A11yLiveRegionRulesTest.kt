package dev.kuml.ui.validate

import dev.kuml.ui.ElementRef
import dev.kuml.ui.ErrorSummary
import dev.kuml.ui.RegionKind
import dev.kuml.ui.Severity
import dev.kuml.ui.UiModel
import dev.kuml.ui.UiState
import dev.kuml.ui.dsl.ContentScope
import dev.kuml.ui.dsl.ui
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import kotlin.test.Test

/** UI-A11Y-017: more than one assertive announcement at once. */
class A11yLiveRegionRulesTest {
    private val bad = UiState.Error(message = "bad")

    private fun page(block: ContentScope.() -> Unit): UiModel =
        ui(name = "T", lang = "en") {
            screen(title = "Home", id = "home") { region(kind = RegionKind.Content) { block() } }
        }

    private fun UiModel.fired(variant: String? = null): List<UiDiagnostic> =
        diagnose(model = this).filter { it.ruleId == "UI-A11Y-017" && it.variant == variant }

    @Test
    fun anErrorNoticeAndAFieldErrorOutsideAFormAreTwoAnnouncements() {
        val model =
            page {
                notice(message = "Failed", severity = Severity.Error, id = "n")
                field(label = "Name", state = bad, id = "f")
            }
        val found = model.fired().single()
        found.elementId shouldBe "f"
        found.message shouldContain "2 assertive"
    }

    @Test
    fun oneAnnouncementIsFine() {
        page { notice(message = "Failed", severity = Severity.Error) }.fired().shouldBeEmpty()
        page { notice(message = "Heads up", severity = Severity.Warning) }.fired().shouldBeEmpty()
        page { field(label = "Name", state = bad) }.fired().shouldBeEmpty()
    }

    @Test
    fun anErrorSummaryTakesOverTheFieldErrorsOfItsForm() {
        val top =
            page {
                form(title = "F", errorSummary = ErrorSummary.Top, id = "f") {
                    field(label = "A", state = bad, id = "a")
                    field(label = "B", state = bad, id = "b")
                    action(label = "Go", id = "go")
                }
            }
        top.fired().shouldBeEmpty()
    }

    @Test
    fun withoutAnErrorSummaryEveryFieldErrorAnnounces() {
        val none =
            page {
                form(title = "F", errorSummary = ErrorSummary.None, id = "f") {
                    field(label = "A", state = bad, id = "a")
                    field(label = "B", state = bad, id = "b")
                    action(label = "Go", id = "go")
                }
            }
        none.fired().single().elementId shouldBe "b"
    }

    @Test
    fun aFormInTheErrorStateWithoutASummaryAddsAnAnnouncement() {
        val model =
            page {
                form(title = "F", errorSummary = ErrorSummary.None, state = bad, id = "f") {
                    field(label = "A", state = bad, id = "a")
                    action(label = "Go", id = "go")
                }
            }
        model.fired().single().elementId shouldBe "a"
    }

    @Test
    fun aClosedDialogDoesNotAnnounceButAVariantThatOpensItDoes() {
        val model =
            ui(name = "T", lang = "en") {
                screen(title = "Home", id = "home") {
                    lateinit var help: ElementRef
                    lateinit var dlg: ElementRef
                    region(kind = RegionKind.Content) {
                        help = action(label = "Help", id = "help")
                        notice(message = "Failed", severity = Severity.Error, id = "n")
                    }
                    dlg =
                        dialog(title = "Help", returnFocusTo = help, id = "dlg") {
                            notice(message = "Inner", severity = Severity.Error, id = "inner")
                            footer { action(label = "Close", id = "close") }
                        }
                    variant(name = "Help open") { patch(target = dlg) { open = true } }
                }
            }
        model.fired().shouldBeEmpty()
        val open = model.fired(variant = "Help open").single()
        open.elementId shouldBe "inner"
    }

    @Test
    fun anAnnouncementInAnUnselectedTabCountsOnlyWhenTheTabIsSelected() {
        val model =
            ui(name = "T", lang = "en") {
                screen(title = "Home", id = "home") {
                    lateinit var tbs: ElementRef
                    lateinit var second: ElementRef
                    region(kind = RegionKind.Content) {
                        notice(message = "Failed", severity = Severity.Error, id = "n")
                        tbs =
                            tabs(label = "Views", id = "tbs") {
                                tab(label = "One", selected = true, id = "t1") { }
                                second = tab(label = "Two", id = "t2") { notice(message = "Other", severity = Severity.Error, id = "in2") }
                            }
                    }
                    variant(name = "Second") { patch(target = tbs) { selectedTab = second } }
                }
            }
        model.fired().shouldBeEmpty()
        model.fired(variant = "Second").single().elementId shouldBe "in2"
    }

    @Test
    fun aCollectionErrorSlotCountsAsOneAnnouncementWhole() {
        val model =
            page {
                collection(title = "Tickets", state = bad, id = "col") {
                    col(header = "H")
                    whenError { notice(message = "Could not load", severity = Severity.Error, id = "slot-notice") }
                }
            }
        model.fired().shouldBeEmpty()
        val withOther =
            page {
                notice(message = "Failed", severity = Severity.Error, id = "n")
                collection(title = "Tickets", state = bad, id = "col") {
                    col(header = "H")
                    whenError { notice(message = "Could not load", severity = Severity.Error, id = "slot-notice") }
                }
            }
        withOther.fired().single().elementId shouldBe "col"
    }

    @Test
    fun aSlotOfACollectionThatIsNotInTheErrorStateIsNotOnTheScreen() {
        val model =
            page {
                notice(message = "Failed", severity = Severity.Error, id = "n")
                collection(title = "Tickets", id = "col") {
                    col(header = "H")
                    whenEmpty { notice(message = "Nothing", severity = Severity.Error, id = "slot-notice") }
                }
            }
        model.fired().shouldBeEmpty()
    }

    @Test
    fun aVariantWithAnUnknownTargetIsSkipped() {
        val base = page { notice(message = "Failed", severity = Severity.Error, id = "n") }
        val broken =
            base.mapScreen {
                it.copy(variants = listOf(variant(name = "ghost", patch(target = "nope", state = bad))))
            }
        broken.fired(variant = "ghost").shouldBeEmpty()
        diagnose(model = broken).any { it.ruleId == "UI-ID-003" } shouldBe true
    }

    @Test
    fun aScreenInTheErrorStateAddsAnAnnouncement() {
        val model =
            ui(name = "T", lang = "en") {
                screen(title = "Home", id = "home") {
                    region(kind = RegionKind.Content) { notice(message = "Failed", severity = Severity.Error, id = "n") }
                    variant(name = "error", screenState = bad) { }
                }
            }
        val found = model.fired(variant = "error").single()
        found.elementId shouldBe null
        found.message shouldContain "the screen"
    }

    @Test
    fun aHiddenAnnouncementDoesNotCount() {
        val model =
            page {
                notice(message = "Failed", severity = Severity.Error, id = "n")
                section(
                    title = "Gone",
                    id = "gone",
                    a11y =
                        dev.kuml.ui.dsl
                            .a11y(hidden = true),
                ) {
                    notice(message = "Hidden", severity = Severity.Error, id = "h")
                }
            }
        model.fired().shouldBeEmpty()
    }
}
