package dev.kuml.ui.layout

import io.kotest.matchers.shouldBe
import kotlin.test.Test

/** Anchors of the login example (ADR-0019 6.1) on desktop. */
class UiLayoutLoginAnchorTest {
    private val r = UiLayout.layout(model = loginModel())
    private val p = "anmelden.willkommen-zurueck"
    private val f = "$p.mit-konto-anmelden"

    @Test
    fun titleAndCard() {
        r.node("anmelden/title").h shouldBe 68
        r.node(p).x shouldBe 400
        r.node(p).w shouldBe 480
    }

    @Test
    fun noticeHasTwoLines() {
        r
            .node("$p.notice/message")
            .text!!
            .lines.size shouldBe 2
    }

    @Test
    fun fieldHeights() {
        r.node("$f.e-mail").h shouldBe 86
        r.node("$f.passwort").h shouldBe 64
    }

    @Test
    fun buttonSize() {
        r.node("$f.anmelden").w shouldBe 96
        r.node("$f.anmelden").h shouldBe 40
    }

    @Test
    fun dialogIsLaidOutEvenWhenClosed() {
        val d =
            r.screens
                .last()
                .dialogs
                .single()
        d.w shouldBe 480
        d.x shouldBe 0
        val close = r.node("close")
        close.x shouldBe 352
        close.w shouldBe 104
    }

    @Test
    fun interactiveBoxesCarryTheirFrame() {
        val boxes = r.screens.last().interactive
        boxes.first { it.id == "close" }.frameId shouldBe "anmelden.hilfe-zur-anmeldung"
        boxes.first { it.id == "$f.anmelden" }.frameId shouldBe "anmelden"
        boxes.first { it.id == "$f.angemeldet-bleiben/input" }.kind shouldBe UiLayoutKind.Toggle
    }

    @Test
    fun contentRegionBoxIsReported() {
        val regions = r.screens.last().regions
        regions.single().kind shouldBe dev.kuml.ui.RegionKind.Content
        regions.single().rect.width shouldBe 1280
    }

    @Test
    fun errorStateAddsErrorTextAndSummary() {
        val withError = UiLayout.layout(model = loginModel(emailError = "Zu dieser Adresse gibt es kein Konto."))
        withError
            .node("$f.e-mail/error")
            .text!!
            .lines
            .joinToString(" ") shouldBe "Fehler: Zu dieser Adresse gibt es kein Konto."
        withError.has("$f/errorSummary") shouldBe true
        (withError.node("$f.e-mail").h > r.node("$f.e-mail").h) shouldBe true
    }
}
