package dev.kuml.ui.validate

import dev.kuml.ui.A11yRole
import dev.kuml.ui.ErrorSummary
import dev.kuml.ui.FieldKind
import dev.kuml.ui.RegionKind
import dev.kuml.ui.UiAction
import dev.kuml.ui.UiBox
import dev.kuml.ui.UiChip
import dev.kuml.ui.UiField
import dev.kuml.ui.UiIcon
import dev.kuml.ui.UiImage
import dev.kuml.ui.UiModel
import dev.kuml.ui.UiTabs
import dev.kuml.ui.dsl.ContentScope
import dev.kuml.ui.dsl.a11y
import dev.kuml.ui.dsl.nodeOf
import dev.kuml.ui.dsl.ui
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import kotlin.test.Test

/** UI-A11Y rules that need only the model (wave 1d-1), except the live-region rule and the hostile inputs. */
class A11yRulesTest {
    private fun page(
        lang: String = "en",
        block: ContentScope.() -> Unit,
    ): UiModel =
        ui(name = "T", lang = lang) {
            screen(title = "Home", id = "home") {
                region(kind = RegionKind.Content) { block() }
            }
        }

    private fun UiModel.of(ruleId: String): List<UiDiagnostic> = diagnose(model = this).filter { it.ruleId == ruleId }

    private fun UiModel.ids(ruleId: String): List<String?> = of(ruleId = ruleId).map { it.elementId }

    // UI-A11Y-001

    @Test
    fun anActionWithoutAnyNameIsAnError() {
        val named = nodeOf<UiAction> { action(label = "Go") }
        val nameless = named.copy(id = "go", label = "", a11y = named.a11y.copy(label = ""))
        content(nameless).ids(ruleId = "UI-A11Y-001") shouldBe listOf("go")
        content(named).of(ruleId = "UI-A11Y-001").shouldBeEmpty()
    }

    @Test
    fun aBlankOverrideNameCountsAsNoName() {
        val named = nodeOf<UiAction> { action(label = "Go", a11y = a11y(label = "")) }
        named.a11y.label shouldBe ""
        content(named.copy(id = "go")).ids(ruleId = "UI-A11Y-001") shouldBe listOf("go")
    }

    @Test
    fun aFieldFallsBackToItsLabelWhenTheA11yLabelIsMissing() {
        val field = nodeOf<UiField> { field(label = "Name") }
        content(field.copy(id = "f", a11y = field.a11y.copy(label = null))).of(ruleId = "UI-A11Y-001").shouldBeEmpty()
        content(field.copy(id = "f", a11y = field.a11y.copy(label = ""))).ids(ruleId = "UI-A11Y-001") shouldBe listOf("f")
    }

    @Test
    fun aTabWithoutALabelIsAnError() {
        val tabs = nodeOf<UiTabs> { tabs(label = "T") { tab(label = "One", selected = true) { } } }
        val broken = tabs.copy(id = "tb", tabs = tabs.tabs.map { it.copy(id = "t1", label = "") })
        content(broken).ids(ruleId = "UI-A11Y-001") shouldBe listOf("t1")
        content(tabs.copy(id = "tb")).of(ruleId = "UI-A11Y-001").shouldBeEmpty()
    }

    @Test
    fun onlyASelectableChipNeedsAName() {
        val chip = nodeOf<UiChip> { chip(label = "c") }
        val bare = chip.copy(label = "", a11y = chip.a11y.copy(label = ""))
        content(bare.copy(id = "plain", selectable = false)).of(ruleId = "UI-A11Y-001").shouldBeEmpty()
        content(bare.copy(id = "sel", selectable = true)).ids(ruleId = "UI-A11Y-001") shouldBe listOf("sel")
    }

    @Test
    fun aLinkRowWithAnEmptyFirstCellHasNoName() {
        val link = hCollection(id = "col", rows = listOf(hSampleRow(id = "r1", cells = listOf(""))), rowTarget = "home")
        val ok = hCollection(id = "col", rows = listOf(hSampleRow(id = "r1", cells = listOf("A"))), rowTarget = "home")
        content(link.copy(title = "T")).ids(ruleId = "UI-A11Y-001") shouldBe listOf("r1")
        content(ok.copy(title = "T")).of(ruleId = "UI-A11Y-001").shouldBeEmpty()
        content(link.copy(title = "T", rowTarget = null)).of(ruleId = "UI-A11Y-001").shouldBeEmpty()
    }

    @Test
    fun anEmptyFieldLabelIsReportedOnlyAsUiA11y005() {
        val field = nodeOf<UiField> { field(label = "L") }
        val empty = field.copy(id = "f", label = "", a11y = field.a11y.copy(label = ""))
        val model = content(empty)
        model.ids(ruleId = "UI-A11Y-005") shouldBe listOf("f")
        model.of(ruleId = "UI-A11Y-001").shouldBeEmpty()
        val overridden = field.copy(id = "g", a11y = field.a11y.copy(label = ""))
        content(overridden).ids(ruleId = "UI-A11Y-001") shouldBe listOf("g")
        content(overridden).of(ruleId = "UI-A11Y-005").shouldBeEmpty()
    }

    // UI-A11Y-004

    @Test
    fun anEmptyAltTextIsAnErrorButADecorativeImageIsNot() {
        val image = nodeOf<UiImage> { image(alt = "Logo") }
        content(image.copy(id = "i", alt = "")).ids(ruleId = "UI-A11Y-004") shouldBe listOf("i")
        content(image.copy(id = "i", alt = "   ")).ids(ruleId = "UI-A11Y-004") shouldBe listOf("i")
        content(image.copy(id = "i", alt = null)).of(ruleId = "UI-A11Y-004").shouldBeEmpty()
        content(image.copy(id = "i", alt = "Logo")).of(ruleId = "UI-A11Y-004").shouldBeEmpty()
    }

    // UI-A11Y-008 / -020 / -021

    @Test
    fun aSecretFieldWithAutocompleteOffIsAWarning() {
        page { field(label = "Password", kind = FieldKind.Secret, autocomplete = "off", id = "pw") }.ids(ruleId = "UI-A11Y-008") shouldBe
            listOf("pw")
        page { field(label = "Password", kind = FieldKind.Secret, autocomplete = " OFF ", id = "pw") }.ids(ruleId = "UI-A11Y-008") shouldBe
            listOf("pw")
        page { field(label = "Password", kind = FieldKind.Secret, autocomplete = "current-password") }
            .of(ruleId = "UI-A11Y-008")
            .shouldBeEmpty()
        page { field(label = "Name", autocomplete = "off") }.of(ruleId = "UI-A11Y-008").shouldBeEmpty()
    }

    @Test
    fun aFieldPurposeFromTheLabelIsHinted() {
        val de = page(lang = "de") { field(label = "Vorname", id = "vn") }
        de.ids(ruleId = "UI-A11Y-020") shouldBe listOf("vn")
        de.of(ruleId = "UI-A11Y-020").single().message shouldContain "given-name"
        page { field(label = "Postal code", id = "pc") }.of(ruleId = "UI-A11Y-020").single().message shouldContain "postal-code"
        page(lang = "de") { field(label = "Benutzername", id = "u") }.of(ruleId = "UI-A11Y-020").single().message shouldContain "username"
        page(lang = "de") { field(label = "E-Mail-Adresse", kind = FieldKind.Text, id = "m") }
            .of(ruleId = "UI-A11Y-020")
            .single()
            .message shouldContain "\"email\""
    }

    @Test
    fun theFieldPurposeHeuristicAvoidsItsFalsePositives() {
        // "ort" is a word of its own, not a part of "Passwort"
        page(lang = "de") { field(label = "Passwort", kind = FieldKind.Text) }.of(ruleId = "UI-A11Y-020").shouldBeEmpty()
        page(lang = "de") { field(label = "Dateiname", kind = FieldKind.Text) }.of(ruleId = "UI-A11Y-020").shouldBeEmpty()
        page(lang = "de") { field(label = "Vorname", autocomplete = "") }.of(ruleId = "UI-A11Y-020").shouldBeEmpty()
        page(lang = "de") { field(label = "Vorname", autocomplete = "given-name") }.of(ruleId = "UI-A11Y-020").shouldBeEmpty()
        page(lang = "fr") { field(label = "Vorname") }.of(ruleId = "UI-A11Y-020").shouldBeEmpty()
        page(lang = "de") { field(label = "Vorname", kind = FieldKind.Secret) }.of(ruleId = "UI-A11Y-020").shouldBeEmpty()
    }

    @Test
    fun aToggleNeverSuggestsAnInputPurpose() {
        page(lang = "de") { field(label = "Name", kind = FieldKind.Toggle(on = true)) }.of(ruleId = "UI-A11Y-020").shouldBeEmpty()
    }

    @Test
    fun severalCurrentPasswordFieldsInOneFormAreHinted() {
        val two =
            page {
                form(title = "Sign up", id = "f") {
                    field(label = "Password", kind = FieldKind.Secret, autocomplete = "current-password", id = "a")
                    field(label = "Repeat", kind = FieldKind.Secret, autocomplete = "current-password", id = "b")
                    action(label = "Go", id = "go")
                }
            }
        two.ids(ruleId = "UI-A11Y-021") shouldBe listOf("f")
        val fixed =
            page {
                form(title = "Sign up", id = "f") {
                    field(label = "Password", kind = FieldKind.Secret, autocomplete = "new-password", id = "a")
                    field(label = "Repeat", kind = FieldKind.Secret, autocomplete = "current-password", id = "b")
                    action(label = "Go", id = "go")
                }
            }
        fixed.of(ruleId = "UI-A11Y-021").shouldBeEmpty()
        val one =
            page {
                form(title = "Sign in", id = "f") {
                    field(label = "Password", kind = FieldKind.Secret, autocomplete = "current-password", id = "a")
                    action(label = "Go", id = "go")
                }
            }
        one.of(ruleId = "UI-A11Y-021").shouldBeEmpty()
    }

    // UI-A11Y-009

    @Test
    fun aBoxWithSeveralChildrenNeedsAReadingOrderOnEveryChild() {
        val box = nodeOf<UiBox> { box { text(content = "a", id = "a") } }
        val a = handText(id = "a")
        val b = handText(id = "b")

        fun ordered(node: dev.kuml.ui.UiText) = node.copy(a11y = node.a11y.copy(readingOrder = 1))
        content(box.copy(id = "bx", children = listOf(ordered(a), b))).ids(ruleId = "UI-A11Y-009") shouldBe listOf("bx")
        content(box.copy(id = "bx", children = listOf(ordered(a), ordered(b)))).of(ruleId = "UI-A11Y-009").shouldBeEmpty()
        content(box.copy(id = "bx", children = listOf(a))).of(ruleId = "UI-A11Y-009").shouldBeEmpty()
    }

    // UI-A11Y-010

    @Test
    fun theSameFieldOnTwoScreensIsAModelWideHint() {
        val model =
            ui(name = "T", lang = "en") {
                screen(title = "One", id = "one") { field(label = "Email", kind = FieldKind.Email, id = "e1") }
                screen(title = "Two", id = "two") { field(label = "email ", kind = FieldKind.Email, id = "e2") }
            }
        val found = model.of(ruleId = "UI-A11Y-010").single()
        found.screenId shouldBe null
        found.elementId shouldBe null
        found.message shouldContain "\"one\""
        found.message shouldContain "\"two\""
    }

    @Test
    fun aRepeatedSecretFieldOrDifferentKindsAreFine() {
        val secrets =
            ui(name = "T", lang = "en") {
                screen(title = "One", id = "one") { field(label = "Password", kind = FieldKind.Secret, id = "p1") }
                screen(title = "Two", id = "two") { field(label = "Password", kind = FieldKind.Secret, id = "p2") }
            }
        secrets.of(ruleId = "UI-A11Y-010").shouldBeEmpty()
        val kinds =
            ui(name = "T", lang = "en") {
                screen(title = "One", id = "one") { field(label = "Value", kind = FieldKind.Text, id = "p1") }
                screen(title = "Two", id = "two") { field(label = "Value", kind = FieldKind.Number, id = "p2") }
            }
        kinds.of(ruleId = "UI-A11Y-010").shouldBeEmpty()
    }

    @Test
    fun theScreenListOfAModelWideHintIsCut() {
        val model =
            ui(name = "T", lang = "en") {
                for (i in 1..8) screen(title = "Screen $i", id = "s$i") { field(label = "Email", kind = FieldKind.Email, id = "e") }
            }
        val message = model.of(ruleId = "UI-A11Y-010").single().message
        message shouldContain "\"s5\""
        (message.contains("\"s6\"")) shouldBe false
        message shouldContain "8 times"
    }

    // UI-A11Y-012 / -013

    @Test
    fun aFocusableHiddenElementIsAnErrorAlsoThroughAHiddenAncestor() {
        val action = nodeOf<UiAction> { action(label = "Go") }
        val hiddenAction = action.copy(id = "go", a11y = action.a11y.copy(hidden = true))
        content(hiddenAction).ids(ruleId = "UI-A11Y-012") shouldBe listOf("go")
        val section = hSection(id = "sec", layout = dev.kuml.ui.SectionLayout.Stack)
        val hiddenSection = section.copy(a11y = section.a11y.copy(hidden = true), children = listOf(action.copy(id = "inner")))
        val found = content(hiddenSection).of(ruleId = "UI-A11Y-012").single()
        found.elementId shouldBe "inner"
        found.message shouldContain "sec"
        content(action.copy(id = "go")).of(ruleId = "UI-A11Y-012").shouldBeEmpty()
    }

    @Test
    fun aHiddenSpacerIsNotFocusable() {
        page { spacer() }.of(ruleId = "UI-A11Y-012").shouldBeEmpty()
    }

    @Test
    fun aPositiveTabIndexIsAHint() {
        val action = nodeOf<UiAction> { action(label = "Go") }

        fun withIndex(value: Int?) = content(action.copy(id = "go", a11y = action.a11y.copy(tabIndex = value)))
        withIndex(1).ids(ruleId = "UI-A11Y-013") shouldBe listOf("go")
        withIndex(0).of(ruleId = "UI-A11Y-013").shouldBeEmpty()
        withIndex(-1).of(ruleId = "UI-A11Y-013").shouldBeEmpty()
        withIndex(null).of(ruleId = "UI-A11Y-013").shouldBeEmpty()
        val onScreen = validModel().mapScreen { it.copy(a11y = it.a11y.copy(tabIndex = 3)) }
        onScreen.of(ruleId = "UI-A11Y-013").single().elementId shouldBe null
    }

    // UI-A11Y-014

    @Test
    fun aThirdTitledLevelOutsideADialogWouldBeH4() {
        val deep =
            page {
                section(title = "A") {
                    section(title = "B") {
                        section(title = "C", id = "c") { text(content = "x") }
                    }
                }
            }
        val found = deep.of(ruleId = "UI-A11Y-014").single()
        found.elementId shouldBe "c"
        found.message shouldContain "H4"
        // the stored level is capped, the rule still sees the real depth
        (
            deep.screens
                .single()
                .regions
                .single()
                .children
                .single() as dev.kuml.ui.UiSection
        ).let {
            ((it.children.single() as dev.kuml.ui.UiSection).children.single() as dev.kuml.ui.UiSection).a11y.headingLevel shouldBe 3
        }
        page { section(title = "A") { section(title = "B") { text(content = "x") } } }.of(ruleId = "UI-A11Y-014").shouldBeEmpty()
    }

    @Test
    fun anUntitledContainerDoesNotDeepenTheHeadings() {
        page { section(title = "A") { section { section(title = "B") { text(content = "x") } } } }
            .of(ruleId = "UI-A11Y-014")
            .shouldBeEmpty()
    }

    @Test
    fun inADialogTheSecondTitledLevelIsAlreadyTooDeep() {
        val model =
            ui(name = "T", lang = "en") {
                screen(title = "Home", id = "home") {
                    lateinit var help: dev.kuml.ui.ElementRef
                    region(kind = RegionKind.Content) { help = action(label = "Help", id = "help") }
                    dialog(title = "Help", returnFocusTo = help, id = "dlg") {
                        section(title = "A") { section(title = "B", id = "b") { text(content = "x") } }
                        footer { action(label = "Close", id = "close") }
                    }
                }
            }
        model.ids(ruleId = "UI-A11Y-014") shouldBe listOf("b")
    }

    @Test
    fun aCollectionIsALeafButItselfCanBeTooDeep() {
        val model =
            page {
                section(title = "A") {
                    section(title = "B") {
                        collection(title = "C", id = "col") { col(header = "H") }
                    }
                }
            }
        model.ids(ruleId = "UI-A11Y-014") shouldBe listOf("col")
    }

    // UI-A11Y-015

    @Test
    fun aCollectionOrTabsWithoutAnyNameIsAWarning() {
        val bare = page { collection(id = "col") { col(header = "H") } }
        bare.ids(ruleId = "UI-A11Y-015") shouldBe listOf("col")
        page { collection(title = "Tickets", id = "col") { col(header = "H") } }.of(ruleId = "UI-A11Y-015").shouldBeEmpty()
        page { tabs(id = "tb") { tab(label = "One", selected = true) { } } }.ids(ruleId = "UI-A11Y-015") shouldBe listOf("tb")
        page { tabs(label = "Views", id = "tb") { tab(label = "One", selected = true) { } } }.of(ruleId = "UI-A11Y-015").shouldBeEmpty()
    }

    @Test
    fun aNameInheritedFromTheTitledAncestorCounts() {
        page {
            section(title = "Tickets") { collection(id = "col") { col(header = "H") } }
        }.of(ruleId = "UI-A11Y-015").shouldBeEmpty()
    }

    // UI-A11Y-018

    @Test
    fun aScreenNeedsAnH1() {
        validModel().mapScreen { it.copy(title = "  ") }.ids(ruleId = "UI-A11Y-018") shouldBe listOf(null)
        validModel().mapScreen { it.copy(title = "  ") }.of(ruleId = "UI-STR-001").size shouldBe 1
        validModel().mapScreen { it.copy(a11y = it.a11y.copy(hidden = true)) }.ids(ruleId = "UI-A11Y-018") shouldBe listOf(null)
        validModel().of(ruleId = "UI-A11Y-018").shouldBeEmpty()
    }

    // UI-A11Y-019

    @Test
    fun aPresentationalRoleOnAMeaningfulElementIsAnError() {
        val presentational = { n: dev.kuml.ui.A11y -> n.copy(role = A11yRole.Presentational) }
        val image = nodeOf<UiImage> { image(alt = "Logo") }
        content(image.copy(id = "i", a11y = presentational(image.a11y))).ids(ruleId = "UI-A11Y-019") shouldBe listOf("i")
        val icon = nodeOf<UiIcon> { icon(name = "x", label = "Close") }
        content(icon.copy(id = "ic", a11y = presentational(icon.a11y))).ids(ruleId = "UI-A11Y-019") shouldBe listOf("ic")
        val action = nodeOf<UiAction> { action(label = "Go") }
        content(action.copy(id = "go", a11y = presentational(action.a11y))).ids(ruleId = "UI-A11Y-019") shouldBe listOf("go")
        val decorative = nodeOf<UiIcon> { icon(name = "x") }
        content(decorative.copy(id = "d")).of(ruleId = "UI-A11Y-019").shouldBeEmpty()
        val text = handText(id = "t")
        content(text.copy(a11y = presentational(text.a11y).copy(label = "named"))).ids(ruleId = "UI-A11Y-019") shouldBe listOf("t")
    }

    // misc

    @Test
    fun aFormWithAnErrorSummaryNeedsNoExtraAssumptions() {
        page { form(title = "F", errorSummary = ErrorSummary.Top, id = "f") { action(label = "Go", id = "go") } }
            .of(ruleId = "UI-A11Y-017")
            .shouldBeEmpty()
    }

    @Test
    fun theRulesNeverFireOnTheBaselineModel() {
        diagnose(model = validModel()).filter { it.ruleId.startsWith("UI-A11Y") }.shouldBeEmpty()
    }
}
