package dev.kuml.ui.validate

import dev.kuml.ui.dsl.print.allPrintFixtures
import io.kotest.matchers.shouldBe
import kotlin.test.Test

/**
 * The findings of every builder fixture, pinned. A new rule in a later wave
 * changes these lists visibly; that is the point (wave 1d-1 added the UI-A11Y findings, each checked by hand). Some printer fixtures are deliberately odd (an empty
 * dialog, a numbered slug), so not every fixture is clean, but no realistic example has an error.
 */
class ValidatorFixturesTest {
    private fun describe(model: dev.kuml.ui.UiModel): List<String> =
        diagnose(model = model).map { "${it.ruleId}@${it.screenId}/${it.elementId}/${it.variant}" }

    private val expected: Map<String, List<String>> =
        mapOf(
            // "E-Mail" is asked for on two screens (UI-A11Y-010 hint, WCAG 3.3.7)
            "login" to
                listOf(
                    "UI-A11Y-010@null/null/null",
                    "UI-ID-004@anmelden/anmelden.hilfe-zur-anmeldung/null",
                    "UI-ID-004@anmelden/anmelden.willkommen-zurueck.mit-konto-anmelden.e-mail/Fehler",
                    "UI-ID-004@anmelden/anmelden.hilfe-zur-anmeldung/Hilfe offen",
                ),
            "dashboard" to listOf("UI-ID-002@dashboard/dashboard.notice-2/null"),
            // the fixed 120 dp column is a deliberate fixed width (UI-VOC-014 hint)
            "tabs" to listOf("UI-VOC-014@ticketliste/ticketliste.ansicht.liste.tickets.col.aufwand/null"),
            // "Suche" is focused in the base model (UI-STA-006 hint), "Leer" is a choice without options (UI-VOC-010),
            // the box holds two children without a reading order (UI-A11Y-009) and "Name" / "Geburtstag" suggest an
            // input purpose (UI-A11Y-020 hints)
            "form" to
                listOf(
                    "UI-A11Y-009@profil-bearbeiten/profil-bearbeiten.profil.column.box/null",
                    "UI-A11Y-020@profil-bearbeiten/profil-bearbeiten.profil.geburtstag/null",
                    "UI-A11Y-020@profil-bearbeiten/profil-bearbeiten.profil.name/null",
                    "UI-ID-002@profil-bearbeiten/profil-bearbeiten.profil.row.spacer-2/null",
                    "UI-STA-006@profil-bearbeiten/profil-bearbeiten.profil.suche/null",
                    "UI-VOC-010@profil-bearbeiten/profil-bearbeiten.profil.leer/null",
                ),
            "references" to
                listOf(
                    "UI-DLG-004@start/start.zweiter-dialog/null",
                    "UI-ID-004@start/start.dialog/null",
                    "UI-VOC-008@start/start.selbst/null",
                    "UI-DLG-004@zweiter/zweiter.fokus/null",
                    "UI-DLG-004@zweiter/zweiter.noch-ein-dialog/null",
                    "UI-ID-004@zweiter/zweiter.fokus/null",
                    "UI-ID-004@zweiter/zweiter.noch-ein-dialog/null",
                    "UI-VOC-012@zweiter/zweiter.nachtraeglich/null",
                ),
            // the section carries a deliberate positive tabIndex (UI-A11Y-013 hint)
            "a11y" to
                listOf(
                    "UI-A11Y-013@zugaenglich/zugaenglich.abschnitt/null",
                    "UI-DLG-004@zugaenglich/zugaenglich.dialog/null",
                    "UI-ID-002@zugaenglich/zugaenglich.form-2/null",
                    "UI-VOC-012@zugaenglich/zugaenglich.form/null",
                    "UI-VOC-012@zugaenglich/zugaenglich.form-2/null",
                    "UI-VOC-012@zugaenglich/zugaenglich.mit-titel/null",
                ),
            "escape" to
                listOf(
                    "UI-ID-002@sonder-zeichen-x/sonder-zeichen-x.text-2/null",
                    "UI-ID-002@sonder-zeichen-x/sonder-zeichen-x.text-3/null",
                    "UI-ID-002@sonder-zeichen-x/sonder-zeichen-x.text-4/null",
                    "UI-VOC-011@sonder-zeichen-x/sonder-zeichen-x.fehlerfeld/null",
                    "UI-VOC-011@sonder-zeichen-x/sonder-zeichen-x.wahl/null",
                    "UI-VOC-011@sonder-zeichen-x/sonder-zeichen-x.wert/null",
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
            // deliberately odd layout fixture: an empty collection and empty tabs (errors, also without a name),
            // an empty detail, fixed sizes, and a section and a placeholder in the error state at once (UI-A11Y-017)
            "layout" to
                listOf(
                    "UI-A11Y-015@layoutseite/layoutseite.collection/null",
                    "UI-A11Y-015@layoutseite/layoutseite.tabs/null",
                    "UI-A11Y-017@layoutseite/layoutseite.bild/null",
                    "UI-VOC-001@layoutseite/layoutseite.collection/null",
                    "UI-VOC-004@layoutseite/layoutseite.tabs/null",
                    "UI-VOC-012@layoutseite/layoutseite.leer/null",
                    "UI-VOC-014@layoutseite/layoutseite.content/null",
                    "UI-VOC-014@layoutseite/layoutseite.raster.divider/null",
                    "UI-VOC-014@layoutseite/layoutseite.raster.divider/null",
                ),
            "variants" to
                listOf(
                    "UI-A11Y-020@varianten/varianten.name/null",
                    "UI-DLG-004@varianten/varianten.bestaetigen/null",
                    "UI-VOC-011@varianten/varianten.name/null",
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
        for (name in listOf("login", "dashboard", "tabs")) {
            val errors = diagnose(model = allPrintFixtures().getValue(name)()).filter { it.level == DiagnosticLevel.Error }
            name to errors.map { it.ruleId } shouldBe (name to emptyList())
        }
    }

    @Test
    fun theOddFixturesHaveOnlyTheirDeliberateErrors() {
        fun errors(name: String) = diagnose(model = allPrintFixtures().getValue(name)()).filter { it.level == DiagnosticLevel.Error }
        errors("form").map { it.ruleId } shouldBe listOf("UI-VOC-010")
        errors("layout").map { it.ruleId } shouldBe listOf("UI-VOC-001", "UI-VOC-004")
    }

    @Test
    fun noFixtureTripsAStructureRule() {
        for ((name, make) in allPrintFixtures()) {
            name to ruleIdsOf(model = make(), prefix = "UI-STR").filter { it != "UI-STR-004" } shouldBe (name to emptyList())
        }
    }
}
