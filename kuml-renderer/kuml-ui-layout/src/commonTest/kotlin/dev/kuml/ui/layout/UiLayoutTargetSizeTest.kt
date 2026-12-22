package dev.kuml.ui.layout

import dev.kuml.ui.ActionEmphasis
import dev.kuml.ui.CollectionView
import dev.kuml.ui.Device
import dev.kuml.ui.RowDensity
import dev.kuml.ui.UiState
import io.kotest.matchers.shouldBe
import kotlin.test.Test

class UiLayoutTargetSizeTest {
    @Test
    fun deviceProfilesCarryTheConfirmedTargetSizes() {
        val d = UiLayoutTokens.profile(Device.Desktop)
        listOf(d.targetMin, d.controlHeight, d.tabHeight, d.linkHitHeight, d.chipHitHeight, d.rowCompact) shouldBe
            listOf(24, 40, 40, 24, 32, 36)
        val p = UiLayoutTokens.profile(Device.Phone)
        listOf(p.targetMin, p.controlHeight, p.tabHeight, p.linkHitHeight, p.chipHitHeight, p.rowCompact) shouldBe
            listOf(48, 48, 48, 48, 48, 48)
    }

    @Test
    fun phoneControlsAreFortyEightHigh() {
        val r =
            layoutOf(device = Device.Phone) {
                field(label = "A", id = "f")
                action(label = "Go", id = "b")
            }
        r.node("f/input").h shouldBe 48
        r.node("b").h shouldBe 48
    }

    @Test
    fun desktopControlsStayFortyHigh() {
        val r =
            layoutOf {
                field(label = "A", id = "f")
                action(label = "Go", id = "b")
            }
        r.node("f/input").h shouldBe 40
        r.node("b").h shouldBe 40
    }

    @Test
    fun compactRowsOnPhoneAreAdaptedAndReported() {
        val r =
            layoutOf(device = Device.Phone) {
                collection(presentation = CollectionView.Table, density = RowDensity.Compact, id = "c") {
                    col(header = "A")
                    sampleRow("x", id = "r")
                }
            }
        r.node("r").h shouldBe 48
        r.warnings.count { it.code == UiLayoutCodes.DEVICE_ADAPTED && it.elementId == "c" && "Compact" in it.message } shouldBe 1
        val desktop =
            layoutOf {
                collection(presentation = CollectionView.Table, density = RowDensity.Compact, id = "c") {
                    col(header = "A")
                    sampleRow("x", id = "r")
                }
            }
        desktop.node("r").h shouldBe 36
        desktop.warnings.none { "Compact" in it.message } shouldBe true
    }

    @Test
    fun everyInteractiveBoxReachesTheTargetMinimumOnBothDevices() {
        for (device in Device.entries) {
            val min = UiLayoutTokens.profile(device).targetMin
            val r = UiLayout.layout(model = kitchenSink(device))
            for (s in r.screens) {
                s.interactive.isNotEmpty() shouldBe true
                for (b in s.interactive) {
                    (b.id to (b.rect.width >= min && b.rect.height >= min)) shouldBe (b.id to true)
                }
            }
        }
    }

    @Test
    fun phoneChipAndLinkKeepTheirLookButGetALargeHitBox() {
        val r =
            layoutOf(device = Device.Phone) {
                chip(label = "T", selectable = true, id = "chip")
                action(label = "Go", emphasis = ActionEmphasis.Link, id = "link")
            }
        r.node("chip").h shouldBe 32
        r.node("link").h shouldBe 20
        val boxes = r.screens.single().interactive
        boxes.first { it.id == "chip" }.rect.height shouldBe 48
        boxes.first { it.id == "link" }.rect.height shouldBe 48
    }

    @Test
    fun selectedChipReservesRoomForItsCheckMark() {
        val plain = layoutOf { chip(label = "Tag", selectable = true, id = "c") }.node("c").w
        val selected = layoutOf { chip(label = "Tag", selectable = true, state = UiState.Selected, id = "c") }.node("c").w
        selected shouldBe plain + UiLayoutTokens.ICON_SIZE + UiLayoutTokens.ICON_GAP
    }
}
