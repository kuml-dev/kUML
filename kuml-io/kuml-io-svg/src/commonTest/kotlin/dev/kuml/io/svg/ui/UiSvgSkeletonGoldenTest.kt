package dev.kuml.io.svg.ui

import io.kotest.matchers.shouldBe
import kotlin.test.Test

/**
 * Skeleton golden of the login example (ADR-0019 6.1, desktop, de): element order, roles, `data-kuml-id` and
 * rectangle geometry. Deliberately free of glyphs, text widths and colors, so it is identical on every platform
 * and font set (see the golden convention of the project).
 */
class UiSvgSkeletonGoldenTest {
    @Test
    fun loginSkeletonMatchesTheGolden() {
        val res = render(model = loginModel()).second
        val reset = res.screens.first { it.screenId == "reset" }
        val login = res.screens.first { it.screenId == "anmelden" }
        skeleton(reset.svg) shouldBe LOGIN_RESET_SKELETON
        skeleton(login.svg) shouldBe LOGIN_SKELETON
        skeleton(login.dialogs.single().svg) shouldBe LOGIN_DIALOG_SKELETON
    }
}

internal val LOGIN_RESET_SKELETON: String =
    """
reset role=- rects=0,0 1280x800
  reset/title role=heading
  reset.content role=main
    reset.passwort-zuruecksetzen role=form
      reset.passwort-zuruecksetzen/title role=heading
      reset.passwort-zuruecksetzen.e-mail role=-
        reset.passwort-zuruecksetzen.e-mail/labelRow role=-
          reset.passwort-zuruecksetzen.e-mail/label role=-
          reset.passwort-zuruecksetzen.e-mail/required role=-
        reset.passwort-zuruecksetzen.e-mail/input role=textbox rects=16,152 1248x40
      reset.passwort-zuruecksetzen.link-anfordern role=button rects=16,208 144x40
""".trimStart('\n')

internal val LOGIN_SKELETON: String =
    """
anmelden role=- rects=0,0 1280x800
  anmelden/title role=heading
  anmelden.content role=main
    anmelden.willkommen-zurueck role=group rects=403,95 480x486;400,92 480x486
      anmelden.willkommen-zurueck/title role=heading
      anmelden.willkommen-zurueck.notice role=note rects=416,144 448x80;416,144 4x80
        anmelden.willkommen-zurueck.notice/icon role=-
        anmelden.willkommen-zurueck.notice/content role=-
          anmelden.willkommen-zurueck.notice/head role=-
            anmelden.willkommen-zurueck.notice/severity role=-
          anmelden.willkommen-zurueck.notice/message role=-
      anmelden.willkommen-zurueck.mit-konto-anmelden role=form
        anmelden.willkommen-zurueck.mit-konto-anmelden/title role=heading
        anmelden.willkommen-zurueck.mit-konto-anmelden.e-mail role=-
          anmelden.willkommen-zurueck.mit-konto-anmelden.e-mail/labelRow role=-
            anmelden.willkommen-zurueck.mit-konto-anmelden.e-mail/label role=-
            anmelden.willkommen-zurueck.mit-konto-anmelden.e-mail/required role=-
          anmelden.willkommen-zurueck.mit-konto-anmelden.e-mail/input role=textbox rects=416,296 448x40
          anmelden.willkommen-zurueck.mit-konto-anmelden.e-mail/hint role=-
        anmelden.willkommen-zurueck.mit-konto-anmelden.passwort role=-
          anmelden.willkommen-zurueck.mit-konto-anmelden.passwort/labelRow role=-
            anmelden.willkommen-zurueck.mit-konto-anmelden.passwort/label role=-
            anmelden.willkommen-zurueck.mit-konto-anmelden.passwort/required role=-
          anmelden.willkommen-zurueck.mit-konto-anmelden.passwort/input role=textbox rects=416,398 448x40
        anmelden.willkommen-zurueck.mit-konto-anmelden.angemeldet-bleiben role=-
          anmelden.willkommen-zurueck.mit-konto-anmelden.angemeldet-bleiben/input role=switch
            anmelden.willkommen-zurueck.mit-konto-anmelden.angemeldet-bleiben/track role=- rects=416,454 40x24
            anmelden.willkommen-zurueck.mit-konto-anmelden.angemeldet-bleiben/label role=-
        anmelden.willkommen-zurueck.mit-konto-anmelden.anmelden role=button rects=416,494 96x40
      anmelden.willkommen-zurueck.row role=-
        anmelden.willkommen-zurueck.row.passwort-vergessen role=link
        anmelden.willkommen-zurueck.row.hilfe role=link
""".trimStart('\n')

internal val LOGIN_DIALOG_SKELETON: String =
    """
anmelden.hilfe-zur-anmeldung role=dialog rects=0,0 480x188
  anmelden.hilfe-zur-anmeldung/title role=heading
  anmelden.hilfe-zur-anmeldung.text role=-
  anmelden.hilfe-zur-anmeldung/footer role=group
    close role=button rects=352,124 104x40
""".trimStart('\n')
