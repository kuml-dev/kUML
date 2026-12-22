package dev.kuml.ui.dsl.print

import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import kotlin.test.Test

class PrinterReferencesTest {
    private val text = UiDslPrinter.print(model = referencesExample())

    @Test
    fun aBackwardsReferenceUsesAHandleDeclaredAtItsStatement() {
        text shouldContain "val action1 = action(\"Hilfe\""
        text shouldContain "returnFocusTo = action1"
    }

    @Test
    fun aForwardReferenceInsideAScreenUsesALateinitHandle() {
        text shouldContain "lateinit var field0: ElementRef"
        text shouldContain "field0 = field(\"Zielfeld\")"
        text shouldContain "returnFocusTo = field0"
    }

    @Test
    fun aForwardOrSelfScreenReferenceUsesScreenRef() {
        text shouldContain "target = screenRef(\"zweiter\")"
        text shouldContain "target = screenRef(\"start\")"
    }

    @Test
    fun aBackwardsScreenReferenceUsesTheHandleOfTheScreen() {
        text shouldContain "val screen0 = screen(\"Erster\", id = \"start\")"
        text shouldContain "action(\"Zurück\", target = screen0)"
    }

    @Test
    fun aReferenceToAFooterElementIsWrittenAsElementRef() {
        text shouldContain "initialFocus = elementRef(\"ok\")"
        text shouldContain "action(\"OK\", id = \"ok\")"
    }

    @Test
    fun noHandleIsDeclaredForAnUnreferencedElement() {
        check("val action2" !in text)
        text.lines().count { it.trim().startsWith("lateinit var") } shouldBe 1
    }
}

class PrinterIdsTest {
    private val text = UiDslPrinter.print(model = idsExample())

    @Test
    fun derivedIdsAreNeverPrinted() {
        check("id = \"gleich\"" !in text)
        check("id = \"gleich-2\"" !in text)
    }

    @Test
    fun anExplicitIdThatDiffersFromTheDerivedOneIsPrinted() {
        text shouldContain "section(\"Eltern\", id = \"eltern\")"
        text shouldContain "action(\"Anmelden\", id = \"anmelden\")"
        text shouldContain "screen(\"Anmelden\", id = \"foo\")"
    }

    @Test
    fun childrenOfAnExplicitParentStayDerived() {
        text shouldContain "action(\"Kind\")"
        text shouldContain "text(\"ohne Label\")"
    }

    @Test
    fun aFixtureWithIdCollisionsRoundTripsIdsThroughTheAudit() {
        val model = idsExample()
        val audit = IdAudit.run(model = model)
        check(audit.explicitScreens.isNotEmpty())
        audit.explicitElements.getValue(model.screens[0].id).containsAll(listOf("eltern", "anmelden")) shouldBe true
    }

    @Test
    fun aModelWithOnlyDerivedIdsHasNoExplicitOnes() {
        val audit = IdAudit.run(model = dashboardExample())
        audit.explicitScreens.isEmpty() shouldBe true
        audit.explicitElements.values.all { it.isEmpty() } shouldBe true
    }
}

class PrinterA11yTest {
    private val text = UiDslPrinter.print(model = a11yExample())

    @Test
    fun overridesArePrintedAsA11yCalls() {
        text shouldContain "a11y = a11y(label = \"Eigener Name\", description = \"Beschreibung\")"
        text shouldContain "a11y = a11y(hidden = true)"
        text shouldContain "a11y = a11y(role = A11yRole.Group, tabIndex = 2)"
        text shouldContain "a11y = a11y(focusable = false, readingOrder = 3)"
    }

    @Test
    fun standardA11yIsNeverPrinted() {
        text.lines().count { "a11y" in it } shouldBe 10
        check("field(\"Ohne Titel\", a11y" !in text)
    }

    @Test
    fun aFormLabelOverrideRebuildsTheFormRoleRule() {
        text shouldContain "form(\"Mit Titel\", a11y = a11y(label = \"Anderer Formularname\"))"
        text shouldContain "form(a11y = a11y(label = \"Formularname ohne Titel\"))"
    }

    @Test
    fun aStateDrivenLiveRegionIsNotAnOverride() {
        text shouldContain "action(\"Laden\", state = UiState.Loading)"
    }
}

class PrinterDefaultsTest {
    @Test
    fun theLayoutFixtureWritesOnlyDeviations() {
        val text = UiDslPrinter.print(model = layoutExample())
        text shouldContain "width = fill(2)"
        text shouldContain "height = fixed(dp = 600)"
        text shouldContain "layout = grid(columns = 2)"
        text shouldContain "state = UiState.Error(\"Teilweise\")"
        text shouldContain "text(\"Breit\", width = fill(), height = fixed(Dimension.Xl))"
        text shouldContain "divider(width = fixed(dp = 3), height = fixed(dp = 1))"
    }

    @Test
    fun dialogsAlwaysNameTheFocusReturnAndOnlyDeviatingOptions() {
        val text = UiDslPrinter.print(model = dialogExample())
        text shouldContain "returnFocusTo = FocusTarget.ScreenStart"
        text shouldContain "actions = DialogActions.Stretch"
        text shouldContain "closeOnEscape = false"
        text shouldContain "open = true"
    }

    @Test
    fun aRegionWithDefaultsPrintsOnlyItsKind() {
        UiDslPrinter.print(model = a11yExample()) shouldContain "region(RegionKind.Content) {"
    }
}
