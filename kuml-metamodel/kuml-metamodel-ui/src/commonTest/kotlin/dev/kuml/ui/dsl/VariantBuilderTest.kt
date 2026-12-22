package dev.kuml.ui.dsl

import dev.kuml.ui.ElementRef
import dev.kuml.ui.FocusReturn
import dev.kuml.ui.FocusTarget
import dev.kuml.ui.Patch
import dev.kuml.ui.RegionKind
import dev.kuml.ui.ScreenVariant
import dev.kuml.ui.UiModel
import dev.kuml.ui.UiState
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.collections.shouldHaveSize
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import kotlin.test.Test

class VariantBuilderTest {
    private fun screenModel(block: ScreenScope.() -> Unit): UiModel = ui(name = "m", lang = "en") { screen(title = "S", block = block) }

    private fun loginScreen(withVariants: Boolean): UiModel =
        ui(name = "m", lang = "de") {
            screen(title = "Anmelden") {
                lateinit var email: ElementRef
                lateinit var help: ElementRef
                region(kind = RegionKind.Content) {
                    email = field(label = "E-Mail")
                    action(label = "Hilfe")
                }
                help = dialog(title = "Hilfe", returnFocusTo = FocusTarget.ScreenStart) { text(content = "Text") }
                if (withVariants) {
                    variant(name = "Fehler") { patch(target = email) { state = UiState.Error(message = "Kein Konto") } }
                    variant(name = "Hilfe offen") { patch(target = help) { open = true } }
                }
            }
        }

    @Test
    fun theLoginVariantsAreResolvedToFinalIds() {
        val model = loginScreen(withVariants = true)
        val screen = model.screens.single()
        val email =
            screen.regions
                .single()
                .children
                .first()
                .id
        screen.variants shouldBe
            listOf(
                ScreenVariant(
                    name = "Fehler",
                    screenState = null,
                    patches =
                        listOf(
                            Patch(targetId = email, state = UiState.Error(message = "Kein Konto"), open = null, selectedTabId = null),
                        ),
                ),
                ScreenVariant(
                    name = "Hilfe offen",
                    screenState = null,
                    patches = listOf(Patch(targetId = screen.dialogs.single().id, state = null, open = true, selectedTabId = null)),
                ),
            )
    }

    @Test
    fun variantsConsumeNoBuildKeysSoIdsStayTheSame() {
        allIds(model = loginScreen(withVariants = true)) shouldBe allIds(model = loginScreen(withVariants = false))
        loginScreen(withVariants = true).screens.single().let { it.copy(variants = emptyList()) } shouldBe
            loginScreen(withVariants = false).screens.single()
    }

    @Test
    fun aHandleAndAnElementRefGiveTheSamePatch() {
        val viaHandle =
            screenModel {
                val f = field(label = "E-Mail", id = "email")
                variant(name = "v") { patch(target = f) { state = UiState.Disabled } }
            }
        val viaRef =
            screenModel {
                field(label = "E-Mail", id = "email")
                variant(name = "v") { patch(target = elementRef(id = "email")) { state = UiState.Disabled } }
            }
        viaHandle.screens.single().variants shouldBe viaRef.screens.single().variants
        viaHandle.screens
            .single()
            .variants
            .single()
            .patches
            .single()
            .targetId shouldBe "email"
    }

    @Test
    fun orderOfVariantsAndPatchesIsKept() {
        val model =
            screenModel {
                val a = field(label = "A")
                val b = field(label = "B")
                variant(name = "z") {
                    patch(target = b) { state = UiState.Disabled }
                    patch(target = a) { state = UiState.Disabled }
                }
                variant(name = "a") { }
            }
        val variants = model.screens.single().variants
        variants.map { it.name } shouldBe listOf("z", "a")
        variants[0].patches.map { it.targetId } shouldBe listOf("s.b", "s.a")
    }

    @Test
    fun aDuplicateVariantNameIsRejected() {
        expectRule(ruleId = "UI-STA-002") {
            screenModel {
                variant(name = "x") { }
                variant(name = "x") { }
            }
        }
    }

    @Test
    fun theSameTargetTwiceIsRejectedAlsoWhenHandleAndRefAreMixed() {
        expectRule(ruleId = "UI-STA-002") {
            screenModel {
                val f = field(label = "A", id = "a")
                variant(name = "v") {
                    patch(target = f) { state = UiState.Disabled }
                    patch(target = f) { state = UiState.Disabled }
                }
            }
        }
        expectRule(ruleId = "UI-STA-002") {
            screenModel {
                val f = field(label = "A", id = "a")
                variant(name = "v") {
                    patch(target = f) { state = UiState.Disabled }
                    patch(target = elementRef(id = "a")) { state = UiState.Focused }
                }
            }
        }
    }

    @Test
    fun theSameTargetInTwoVariantsIsFine() {
        screenModel {
            val f = field(label = "A")
            variant(name = "one") { patch(target = f) { state = UiState.Disabled } }
            variant(name = "two") { patch(target = f) { state = UiState.Focused } }
        }
    }

    @Test
    fun theNameErrorNeedsAnErrorScreenState() {
        expectRule(ruleId = "UI-STA-004") { screenModel { variant(name = "error") { } } }
        expectRule(ruleId = "UI-STA-004") { screenModel { variant(name = "error", screenState = UiState.Loading) { } } }
        expectRule(ruleId = "UI-STA-003") { screenModel { variant(name = "error", screenState = UiState.Error(message = "")) { } } }
        screenModel { variant(name = "error", screenState = UiState.Error(message = "Boom")) { } }
    }

    @Test
    fun errorIsReservedCaseSensitive() {
        screenModel { variant(name = "Error") { } }
    }

    @Test
    fun loadingAndEmptyAreFreeNames() {
        screenModel {
            variant(name = "loading") { }
            variant(name = "empty") { }
        }
    }

    @Test
    fun anEmptyErrorMessageIsRejectedEverywhere() {
        expectRule(ruleId = "UI-STA-003") { screenModel { variant(name = "v", screenState = UiState.Error(message = "")) { } } }
        expectRule(ruleId = "UI-STA-003") {
            screenModel {
                val f = field(label = "A")
                variant(name = "v") { patch(target = f) { state = UiState.Error(message = "") } }
            }
        }
    }

    @Test
    fun aPatchThatChangesNothingIsRejected() {
        expectRule(ruleId = "UI-STA-002") {
            screenModel {
                val f = field(label = "A")
                variant(name = "v") { patch(target = f) { } }
            }
        }
    }

    @Test
    fun aScreenStateTheMatrixForbidsIsRejected() {
        expectRule(ruleId = "UI-STA-001") { screenModel { variant(name = "v", screenState = UiState.Disabled) { } } }
        expectRule(ruleId = "UI-STA-001") { screenModel { variant(name = "v", screenState = UiState.Selected) { } } }
    }

    @Test
    fun anUnknownTargetSuggestsAnId() {
        val e =
            expectRule(ruleId = "UI-ID-003") {
                screenModel {
                    field(label = "Email", id = "email")
                    variant(name = "v") { patch(target = elementRef(id = "emial")) { state = UiState.Disabled } }
                }
            }
        e.message!! shouldContain "did you mean `email`?"
        e.message!! shouldContain "patch target of variant"
    }

    @Test
    fun aTargetOfAnotherScreenIsUnknown() {
        expectRule(ruleId = "UI-ID-003") {
            ui(name = "m", lang = "en") {
                screen(title = "A") { field(label = "x", id = "other-field") }
                screen(title = "B") {
                    variant(name = "v") { patch(target = elementRef(id = "other-field")) { state = UiState.Disabled } }
                }
            }
        }
    }

    @Test
    fun aDetailEntryCannotBePatched() {
        val e =
            expectRule(ruleId = "UI-STA-002") {
                screenModel {
                    detail { entry(label = "k", value = "v", id = "e1") }
                    variant(name = "v") { patch(target = elementRef(id = "e1")) { state = UiState.Disabled } }
                }
            }
        e.message!! shouldContain "cannot be patched"
    }

    @Test
    fun openOnANonDialogIsRejected() {
        expectRule(ruleId = "UI-STA-007") {
            screenModel {
                val f = field(label = "A")
                variant(name = "v") { patch(target = f) { open = true } }
            }
        }
    }

    @Test
    fun selectedTabOnlyOnTabsAndOnTheirOwnTab() {
        expectRule(ruleId = "UI-STA-008") {
            screenModel {
                val f = field(label = "A")
                val t = tabs { tab(label = "one") { } }
                variant(name = "v") { patch(target = f) { selectedTab = elementRef(id = "s.tabs.one") } }
                check(t.id.isNotEmpty())
            }
        }
        expectRule(ruleId = "UI-STA-008") {
            screenModel {
                val first = tabs { tab(label = "one") { } }
                lateinit var foreign: ElementRef
                tabs { foreign = tab(label = "two") { } }
                variant(name = "v") { patch(target = first) { selectedTab = foreign } }
            }
        }
    }

    @Test
    fun selectedTabMovesTheSelection() {
        val model =
            screenModel {
                lateinit var second: ElementRef
                val t =
                    tabs {
                        tab(label = "one") { }
                        second = tab(label = "two") { }
                    }
                variant(name = "v") { patch(target = t) { selectedTab = second } }
            }
        val screen = model.screens.single()
        val patch =
            screen.variants
                .single()
                .patches
                .single()
        patch.selectedTabId shouldBe "s.tabs.two"
        patch.targetId shouldBe "s.tabs"
    }

    @Test
    fun aTabCannotBeSelectedThroughItsState() {
        val e =
            expectRule(ruleId = "UI-STA-001") {
                screenModel {
                    lateinit var second: ElementRef
                    tabs {
                        tab(label = "one") { }
                        second = tab(label = "two") { }
                    }
                    variant(name = "v") { patch(target = second) { state = UiState.Selected } }
                }
            }
        e.message!! shouldContain "selectedTab"
    }

    @Test
    fun stateAndOpenCombineOnADialog() {
        val model =
            screenModel {
                val d = dialog(title = "D", returnFocusTo = FocusTarget.ScreenStart) { }
                variant(name = "v") {
                    patch(target = d) {
                        state = UiState.Loading
                        open = true
                    }
                }
            }
        val patch =
            model.screens
                .single()
                .variants
                .single()
                .patches
                .single()
        patch.state shouldBe UiState.Loading
        patch.open shouldBe true
    }

    @Test
    fun regionsDialogsAndSampleRowsCanBePatched() {
        val model =
            screenModel {
                val r = region(kind = RegionKind.Content) { collection { sampleRow("c", id = "row") } }
                val d = dialog(title = "D", returnFocusTo = FocusTarget.ScreenStart) { }
                variant(name = "v") {
                    patch(target = r) { state = UiState.Loading }
                    patch(target = d) { state = UiState.Error(message = "x") }
                    patch(target = elementRef(id = "row")) { state = UiState.Selected }
                }
            }
        model.screens
            .single()
            .variants
            .single()
            .patches shouldHaveSize 3
    }

    @Test
    fun twoOpenDialogsInOneVariantAreRejected() {
        expectRule(ruleId = "UI-DLG-007") {
            screenModel {
                val a = dialog(title = "A", returnFocusTo = FocusTarget.ScreenStart) { }
                val b = dialog(title = "B", returnFocusTo = FocusTarget.ScreenStart) { }
                variant(name = "v") {
                    patch(target = a) { open = true }
                    patch(target = b) { open = true }
                }
            }
        }
        expectRule(ruleId = "UI-DLG-007") {
            screenModel {
                dialog(title = "A", returnFocusTo = FocusTarget.ScreenStart, open = true) { }
                val b = dialog(title = "B", returnFocusTo = FocusTarget.ScreenStart) { }
                variant(name = "v") { patch(target = b) { open = true } }
            }
        }
    }

    @Test
    fun closingTheOpenDialogAndOpeningAnotherIsFine() {
        screenModel {
            val a = dialog(title = "A", returnFocusTo = FocusTarget.ScreenStart, open = true) { }
            val b = dialog(title = "B", returnFocusTo = FocusTarget.ScreenStart) { }
            variant(name = "v") {
                patch(target = a) { open = false }
                patch(target = b) { open = true }
            }
        }
    }

    @Test
    fun anOpenDialogKeepsItsFocusTargetsOnTheScreen() {
        val model =
            screenModel {
                val opener = action(label = "Hilfe")
                val d =
                    dialog(title = "Hilfe", returnFocusTo = opener, initialFocus = elementRef(id = "close")) {
                        footer { action(label = "Zu", id = "close") }
                    }
                variant(name = "offen") { patch(target = d) { open = true } }
            }
        val screen = model.screens.single()
        val dialog = screen.dialogs.single()
        dialog.initialFocus shouldBe "close"
        (dialog.returnFocusTo as FocusReturn.Element).id shouldBe
            screen.regions
                .single()
                .children
                .single()
                .id
    }

    @Test
    fun aDerivedIdInAnElementRefWarnsButAHandleAndAnExplicitIdDoNot() {
        val derived =
            ui(name = "m", lang = "en") { screen(title = "S") { field(label = "Mail") } }
                .screens
                .single()
                .regions
                .single()
                .children
                .single()
                .id
        val warned =
            resolved {
                screen(title = "S") {
                    field(label = "Mail")
                    variant(name = "v") { patch(target = elementRef(id = derived)) { state = UiState.Disabled } }
                }
            }
        warned.warnings.filter { it.ruleId == "UI-ID-004" } shouldHaveSize 1
        val handle =
            resolved {
                screen(title = "S") {
                    val f = field(label = "Mail")
                    variant(name = "v") { patch(target = f) { state = UiState.Disabled } }
                }
            }
        handle.warnings.filter { it.ruleId == "UI-ID-004" }.shouldBeEmpty()
        val explicit =
            resolved {
                screen(title = "S") {
                    field(label = "Mail", id = "mail")
                    variant(name = "v") { patch(target = elementRef(id = "mail")) { state = UiState.Disabled } }
                }
            }
        explicit.warnings.filter { it.ruleId == "UI-ID-004" }.shouldBeEmpty()
    }
}
