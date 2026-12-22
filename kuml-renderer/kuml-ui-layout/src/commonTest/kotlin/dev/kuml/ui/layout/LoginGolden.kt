package dev.kuml.ui.layout

/** Golden dump of the login example (ADR-0019 6.1) on desktop, language de, text scale 100. Identical on JVM, JS and Wasm. */
internal val LOGIN_DESKTOP_GOLDEN: String =
    """
screen reset Desktop
  reset Screen 0,0 1280x800
    reset/title ScreenTitle 0,0 1280x68 "Passwort zurücksetzen"
    reset.content Region 0,68 1280x732
      reset.passwort-zuruecksetzen Container 16,84 1248x164
        reset.passwort-zuruecksetzen/title Heading 16,84 1248x28 "Passwort zurücksetzen"
        reset.passwort-zuruecksetzen.e-mail Container 16,128 1248x64
          reset.passwort-zuruecksetzen.e-mail/labelRow Container 16,128 133x20
            reset.passwort-zuruecksetzen.e-mail/label Text 16,128 48x20 "E-Mail"
            reset.passwort-zuruecksetzen.e-mail/required Text 72,130 77x18 "Pflichtfeld"
          reset.passwort-zuruecksetzen.e-mail/input Input 16,152 1248x40
        reset.passwort-zuruecksetzen.link-anfordern Button 16,208 144x40 "Link anfordern"
reading:
  reset/title
  reset.content
  reset.passwort-zuruecksetzen
  reset.passwort-zuruecksetzen.e-mail
  reset.passwort-zuruecksetzen.link-anfordern
interactive:
  reset.passwort-zuruecksetzen.e-mail/input Input 16,152 1248x40
  reset.passwort-zuruecksetzen.link-anfordern Button 16,208 144x40
screen anmelden Desktop
  anmelden Screen 0,0 1280x800
    anmelden/title ScreenTitle 0,0 1280x68 "Anmelden"
    anmelden.content Region 0,68 1280x732
      anmelden.willkommen-zurueck Container 400,92 480x486
        anmelden.willkommen-zurueck/title Heading 416,108 448x28 "Willkommen zurück"
        anmelden.willkommen-zurueck.notice Container 416,144 448x80
          anmelden.willkommen-zurueck.notice/icon Icon 424,152 24x24
          anmelden.willkommen-zurueck.notice/content Container 456,152 400x64
            anmelden.willkommen-zurueck.notice/head Container 456,152 56x20
              anmelden.willkommen-zurueck.notice/severity Text 456,152 56x20 "Hinweis"
            anmelden.willkommen-zurueck.notice/message Text 456,176 400x40 "Ihr Konto wird nach drei Fehlversuchen kurz|gesperrt."
        anmelden.willkommen-zurueck.mit-konto-anmelden Container 416,232 448x302
          anmelden.willkommen-zurueck.mit-konto-anmelden/title Heading 416,232 448x24 "Mit Konto anmelden"
          anmelden.willkommen-zurueck.mit-konto-anmelden.e-mail Container 416,272 448x86
            anmelden.willkommen-zurueck.mit-konto-anmelden.e-mail/labelRow Container 416,272 133x20
              anmelden.willkommen-zurueck.mit-konto-anmelden.e-mail/label Text 416,272 48x20 "E-Mail"
              anmelden.willkommen-zurueck.mit-konto-anmelden.e-mail/required Text 472,274 77x18 "Pflichtfeld"
            anmelden.willkommen-zurueck.mit-konto-anmelden.e-mail/input Input 416,296 448x40
            anmelden.willkommen-zurueck.mit-konto-anmelden.e-mail/hint Text 416,340 448x18 "Die Adresse Ihres Kontos"
          anmelden.willkommen-zurueck.mit-konto-anmelden.passwort Container 416,374 448x64
            anmelden.willkommen-zurueck.mit-konto-anmelden.passwort/labelRow Container 416,374 149x20
              anmelden.willkommen-zurueck.mit-konto-anmelden.passwort/label Text 416,374 64x20 "Passwort"
              anmelden.willkommen-zurueck.mit-konto-anmelden.passwort/required Text 488,376 77x18 "Pflichtfeld"
            anmelden.willkommen-zurueck.mit-konto-anmelden.passwort/input Input 416,398 448x40
          anmelden.willkommen-zurueck.mit-konto-anmelden.angemeldet-bleiben Container 416,454 448x24
            anmelden.willkommen-zurueck.mit-konto-anmelden.angemeldet-bleiben/input Toggle 416,454 448x24
              anmelden.willkommen-zurueck.mit-konto-anmelden.angemeldet-bleiben/track ToggleTrack 416,454 40x24
              anmelden.willkommen-zurueck.mit-konto-anmelden.angemeldet-bleiben/label Text 464,456 144x20 "Angemeldet bleiben"
          anmelden.willkommen-zurueck.mit-konto-anmelden.anmelden Button 416,494 96x40 "Anmelden"
        anmelden.willkommen-zurueck.row Container 416,542 448x20
          anmelden.willkommen-zurueck.row.passwort-vergessen Link 416,542 152x20 "Passwort vergessen?"
          anmelden.willkommen-zurueck.row.hilfe Link 824,542 40x20 "Hilfe"
  dialog anmelden.hilfe-zur-anmeldung
    anmelden.hilfe-zur-anmeldung Dialog 0,0 480x188
      anmelden.hilfe-zur-anmeldung/title Heading 24,24 432x28 "Hilfe zur Anmeldung"
      anmelden.hilfe-zur-anmeldung.text Text 24,68 432x40 "Haben Sie Ihr Passwort vergessen, fordern Sie einen|Link zum Zurücksetzen an."
      anmelden.hilfe-zur-anmeldung/footer DialogFooter 24,124 432x40
        close Button 352,124 104x40 "Schließen"
reading:
  anmelden/title
  anmelden.content
  anmelden.willkommen-zurueck
  anmelden.willkommen-zurueck.notice
  anmelden.willkommen-zurueck.mit-konto-anmelden
  anmelden.willkommen-zurueck.mit-konto-anmelden.e-mail
  anmelden.willkommen-zurueck.mit-konto-anmelden.passwort
  anmelden.willkommen-zurueck.mit-konto-anmelden.angemeldet-bleiben
  anmelden.willkommen-zurueck.mit-konto-anmelden.anmelden
  anmelden.willkommen-zurueck.row
  anmelden.willkommen-zurueck.row.passwort-vergessen
  anmelden.willkommen-zurueck.row.hilfe
  anmelden.hilfe-zur-anmeldung
  anmelden.hilfe-zur-anmeldung.text
  close
interactive:
  anmelden.willkommen-zurueck.mit-konto-anmelden.e-mail/input Input 416,296 448x40
  anmelden.willkommen-zurueck.mit-konto-anmelden.passwort/input Input 416,398 448x40
  anmelden.willkommen-zurueck.mit-konto-anmelden.angemeldet-bleiben/input Toggle 416,454 448x24
  anmelden.willkommen-zurueck.mit-konto-anmelden.anmelden Button 416,494 96x40
  anmelden.willkommen-zurueck.row.passwort-vergessen Link 416,540 152x24
  anmelden.willkommen-zurueck.row.hilfe Link 824,540 40x24
  close Button 352,124 104x40
warnings:
""".trimStart('\n')
