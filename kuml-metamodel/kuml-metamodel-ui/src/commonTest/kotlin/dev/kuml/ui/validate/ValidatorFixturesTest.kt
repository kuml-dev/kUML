package dev.kuml.ui.validate

import dev.kuml.ui.dsl.print.allPrintFixtures
import io.kotest.matchers.shouldBe
import kotlin.test.Test

/**
 * The findings of every builder fixture, pinned. A new rule in a later wave (UI-VOC, UI-STA, UI-A11Y)
 * changes these lists visibly; that is the point. Some printer fixtures are deliberately odd (an empty
 * dialog, a numbered slug), so not every fixture is clean, but no realistic example has an error.
 */
class ValidatorFixturesTest {
    private fun describe(model: dev.kuml.ui.UiModel): List<String> =
        diagnose(model = model).map { "${it.ruleId}@${it.screenId}/${it.elementId}/${it.variant}" }

    private val expected: Map<String, List<String>> =
        mapOf(
            "login" to
                listOf(
                    "UI-ID-004@anmelden/anmelden.hilfe-zur-anmeldung/null",
                    "UI-ID-004@anmelden/anmelden.willkommen-zurueck.mit-konto-anmelden.e-mail/Fehler",
                    "UI-ID-004@anmelden/anmelden.hilfe-zur-anmeldung/Hilfe offen",
                ),
            "dashboard" to listOf("UI-ID-002@dashboard/dashboard.notice-2/null"),
            "tabs" to emptyList(),
            "form" to listOf("UI-ID-002@profil-bearbeiten/profil-bearbeiten.profil.row.spacer-2/null"),
            "references" to
                listOf(
                    "UI-DLG-004@start/start.zweiter-dialog/null",
                    "UI-ID-004@start/start.dialog/null",
                    "UI-DLG-004@zweiter/zweiter.fokus/null",
                    "UI-DLG-004@zweiter/zweiter.noch-ein-dialog/null",
                    "UI-ID-004@zweiter/zweiter.fokus/null",
                    "UI-ID-004@zweiter/zweiter.noch-ein-dialog/null",
                ),
            "a11y" to
                listOf(
                    "UI-DLG-004@zugaenglich/zugaenglich.dialog/null",
                    "UI-ID-002@zugaenglich/zugaenglich.form-2/null",
                ),
            "escape" to
                listOf(
                    "UI-ID-002@sonder-zeichen-x/sonder-zeichen-x.text-2/null",
                    "UI-ID-002@sonder-zeichen-x/sonder-zeichen-x.text-3/null",
                    "UI-ID-002@sonder-zeichen-x/sonder-zeichen-x.text-4/null",
                ),
            "ids" to
                listOf(
                    "UI-ID-002@foo-2/foo-2.gleich-2/null",
                    "UI-STR-004@foo-3/null/null",
                    "UI-STR-004@gleich-2/null/null",
                ),
            "empty" to listOf("UI-DLG-004@inhalt-und-dialog/inhalt-und-dialog.leerer-dialog/null"),
            "dialog" to
                listOf(
                    "UI-DLG-005@dialogseite/dialogseite.loeschen/null",
                    "UI-DLG-009@dialogseite/dialogseite.loeschen/null",
                ),
            "layout" to emptyList(),
            "variants" to
                listOf(
                    "UI-DLG-004@varianten/varianten.bestaetigen/null",
                    "UI-ID-004@varianten/varianten.bestaetigen/Bestätigen",
                    "UI-ID-004@varianten/varianten.name/Bestätigen",
                    "UI-ID-004@varianten/varianten.ansicht/Zweiter Tab",
                    "UI-ID-004@varianten/varianten.ansicht/Zweiter Tab",
                ),
        )

    @Test
    fun everyFixtureIsPinned() {
        allPrintFixtures().keys shouldBe expected.keys
    }

    @Test
    fun theFindingsOfEveryFixtureAreAsPinned() {
        for ((name, make) in allPrintFixtures()) {
            name to describe(model = make()) shouldBe (name to expected.getValue(name))
        }
    }

    @Test
    fun theRealisticExamplesHaveNoErrors() {
        for (name in listOf("login", "dashboard", "tabs", "form", "layout")) {
            val errors = diagnose(model = allPrintFixtures().getValue(name)()).filter { it.level == DiagnosticLevel.Error }
            name to errors.map { it.ruleId } shouldBe (name to emptyList())
        }
    }

    @Test
    fun noFixtureTripsAStructureRule() {
        for ((name, make) in allPrintFixtures()) {
            name to ruleIdsOf(model = make(), prefix = "UI-STR").filter { it != "UI-STR-004" } shouldBe (name to emptyList())
        }
    }
}
