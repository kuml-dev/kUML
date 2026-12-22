package dev.kuml.ui.dsl

import dev.kuml.ui.A11yRole
import dev.kuml.ui.ActionEmphasis
import dev.kuml.ui.ActionIntent
import dev.kuml.ui.CrossAlign
import dev.kuml.ui.Dimension
import dev.kuml.ui.Elevation
import dev.kuml.ui.ErrorSummary
import dev.kuml.ui.FieldKind
import dev.kuml.ui.FocusReturn
import dev.kuml.ui.FocusTarget
import dev.kuml.ui.FormLayout
import dev.kuml.ui.MainArrange
import dev.kuml.ui.RegionKind
import dev.kuml.ui.Severity
import dev.kuml.ui.Spacing
import dev.kuml.ui.UiAction
import dev.kuml.ui.UiCard
import dev.kuml.ui.UiField
import dev.kuml.ui.UiForm
import dev.kuml.ui.UiJson
import dev.kuml.ui.UiNotice
import dev.kuml.ui.UiRow
import dev.kuml.ui.UiSize
import dev.kuml.ui.UiText
import dev.kuml.ui.dsl.print.loginExample
import io.kotest.matchers.shouldBe
import kotlin.test.Test

/** The detailed login example of ADR-0019 6.1 (without the two `variant` lines, wave 1c), named arguments. */
class AuthorNotationTest {
    @Test
    fun resetScreenUsesTheShortForm() {
        val reset = loginExample().screens[0]
        reset.id shouldBe "reset"
        reset.regions.single().kind shouldBe RegionKind.Content
        val form =
            reset.regions
                .single()
                .children
                .single() as UiForm
        form.title shouldBe "Passwort zurücksetzen"
        form.layout shouldBe FormLayout.Stacked
        form.errorSummary shouldBe ErrorSummary.Top
        (form.children[0] as UiField).kind shouldBe FieldKind.Email
        (form.children[0] as UiField).autocomplete shouldBe "email"
        (form.children[1] as UiAction).intent shouldBe ActionIntent.Primary
    }

    @Test
    fun loginScreenStructure() {
        val model = loginExample()
        val screen = model.screens[1]
        screen.title shouldBe "Anmelden"
        screen.regions.size shouldBe 1
        val region = screen.regions.single()
        region.align shouldBe CrossAlign.Center
        region.padding shouldBe Spacing.L
        val card = region.children.single() as UiCard
        card.elevation shouldBe Elevation.Raised
        card.width shouldBe UiSize.FixedToken(token = Dimension.L)
        (card.children[0] as UiNotice).severity shouldBe Severity.Info
        val form = card.children[1] as UiForm
        form.children.size shouldBe 4
        (form.children[0] as UiField).autocomplete shouldBe "username"
        (form.children[1] as UiField).autocomplete shouldBe "current-password"
        (form.children[2] as UiField).kind shouldBe FieldKind.Toggle(on = false)
        val row = card.children[2] as UiRow
        row.arrange shouldBe MainArrange.SpaceBetween
        (row.children[0] as UiAction).emphasis shouldBe ActionEmphasis.Link
    }

    @Test
    fun referencesPointAtTheRightIds() {
        val model = loginExample()
        val screen = model.screens[1]
        val card =
            screen.regions
                .single()
                .children
                .single() as UiCard
        val row = card.children[2] as UiRow
        val forgot = row.children[0] as UiAction
        val help = row.children[1] as UiAction
        forgot.target shouldBe "reset"
        val dialog = screen.dialogs.single()
        dialog.returnFocusTo shouldBe FocusReturn.Element(id = help.id)
        help.id shouldBe "anmelden.willkommen-zurueck.row.hilfe"
        dialog.initialFocus shouldBe "close"
        dialog.footer.single().id shouldBe "close"
        dialog.open shouldBe false
        (dialog.children.single() as UiText).content.startsWith("Haben Sie") shouldBe true
        (dialog.returnFocusTo is FocusReturn.Element) shouldBe true
        FocusTarget.ScreenStart shouldBe FocusTarget.ScreenStart
    }

    @Test
    fun idsAreUniqueAndRoundTripThroughJson() {
        val model = loginExample()
        val ids = allIds(model)
        ids.size shouldBe ids.toSet().size
        UiJson.decode(UiJson.encode(model)) shouldBe model
    }

    @Test
    fun finalIdsAndAccessibilityEndToEnd() {
        val model = loginExample()
        allIds(model) shouldBe
            listOf(
                "reset",
                "reset.content",
                "reset.passwort-zuruecksetzen",
                "reset.passwort-zuruecksetzen.e-mail",
                "reset.passwort-zuruecksetzen.link-anfordern",
                "anmelden",
                "anmelden.content",
                "anmelden.willkommen-zurueck",
                "anmelden.willkommen-zurueck.notice",
                "anmelden.willkommen-zurueck.mit-konto-anmelden",
                "anmelden.willkommen-zurueck.mit-konto-anmelden.e-mail",
                "anmelden.willkommen-zurueck.mit-konto-anmelden.passwort",
                "anmelden.willkommen-zurueck.mit-konto-anmelden.angemeldet-bleiben",
                "anmelden.willkommen-zurueck.mit-konto-anmelden.anmelden",
                "anmelden.willkommen-zurueck.row",
                "anmelden.willkommen-zurueck.row.passwort-vergessen",
                "anmelden.willkommen-zurueck.row.hilfe",
                "anmelden.hilfe-zur-anmeldung",
                "anmelden.hilfe-zur-anmeldung.text",
                "close",
            )
        val anmelden = model.screens[1]
        val card = model.nodeById(id = "anmelden.willkommen-zurueck")
        val form = model.nodeById(id = "anmelden.willkommen-zurueck.mit-konto-anmelden")
        anmelden.a11y.headingLevel shouldBe 1
        card.a11y.headingLevel shouldBe 2
        form.a11y.headingLevel shouldBe 3
        form.a11y.role shouldBe A11yRole.Form
        anmelden.dialogs
            .single()
            .a11y.headingLevel shouldBe 2
        anmelden.dialogs
            .single()
            .a11y.role shouldBe A11yRole.Dialog
        model.nodeById(id = "anmelden.willkommen-zurueck.mit-konto-anmelden.e-mail").a11y.let {
            it.role shouldBe A11yRole.TextBox
            it.focusable shouldBe true
            it.description shouldBe "Die Adresse Ihres Kontos"
        }
        val forgot = model.nodeById(id = "anmelden.willkommen-zurueck.row.passwort-vergessen") as UiAction
        forgot.target shouldBe "reset"
        forgot.a11y.role shouldBe A11yRole.Link
        anmelden.dialogs.single().returnFocusTo shouldBe FocusReturn.Element(id = "anmelden.willkommen-zurueck.row.hilfe")
        UiJson.decode(UiJson.encode(model)) shouldBe model
    }
}
