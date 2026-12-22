package dev.kuml.io.svg.ui.validate

import dev.kuml.io.svg.ui.dashboardModel
import dev.kuml.io.svg.ui.detailModel
import dev.kuml.io.svg.ui.formModel
import dev.kuml.io.svg.ui.kitchenSink
import dev.kuml.io.svg.ui.listModel
import dev.kuml.io.svg.ui.loginModel
import dev.kuml.io.svg.ui.statesModel
import dev.kuml.ui.Device
import dev.kuml.ui.RegionKind
import dev.kuml.ui.UiModel
import dev.kuml.ui.layout.UiInteractiveBox
import dev.kuml.ui.layout.UiLayout
import dev.kuml.ui.layout.UiLayoutKind
import dev.kuml.ui.layout.UiLayoutNode
import dev.kuml.ui.layout.UiRect
import dev.kuml.ui.layout.UiRegionBox
import dev.kuml.ui.layout.UiScreenLayout
import dev.kuml.ui.validate.UiDiagnostic
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import kotlin.test.Test

class UiLayoutRulesTest {
    private fun frame() =
        UiLayoutNode(
            id = "s",
            sourceId = "s",
            kind = UiLayoutKind.Screen,
            rect = UiRect(x = 0, y = 0, width = 1, height = 1),
            text = null,
            visuallyHidden = false,
            children = emptyList(),
        )

    private fun layout(
        device: Device = Device.Desktop,
        regions: List<UiRegionBox> = emptyList(),
        interactive: List<UiInteractiveBox> = emptyList(),
    ) = UiScreenLayout(
        screenId = "s",
        device = device,
        frame = frame(),
        dialogs = emptyList(),
        readingOrder = emptyList(),
        interactive = interactive,
        regions = regions,
    )

    private fun region(
        id: String,
        kind: RegionKind,
        x: Int,
        y: Int,
        w: Int,
        h: Int,
    ) = UiRegionBox(id = id, kind = kind, rect = UiRect(x = x, y = y, width = w, height = h))

    private fun target(
        id: String,
        x: Int,
        y: Int,
        w: Int,
        h: Int,
        frameId: String = "s",
    ) = UiInteractiveBox(
        id = "$id/box",
        sourceId = id,
        kind = UiLayoutKind.Button,
        frameId = frameId,
        rect = UiRect(x = x, y = y, width = w, height = h),
    )

    private fun check(layout: UiScreenLayout): List<UiDiagnostic> =
        mutableListOf<UiDiagnostic>().also {
            UiLayoutRules.check(layout = layout, out = it)
        }

    // UI-A11Y-016

    @Test
    fun aFooterAboveTheContentIsReported() {
        val found =
            check(
                layout(
                    regions =
                        listOf(
                            region(id = "foot", kind = RegionKind.Footer, x = 0, y = 0, w = 100, h = 50),
                            region(id = "main", kind = RegionKind.Content, x = 0, y = 50, w = 100, h = 200),
                        ),
                ),
            )
        found.map { it.ruleId } shouldBe listOf("UI-A11Y-016")
        found.single().elementId shouldBe "foot"
        found.single().screenId shouldBe "s"
    }

    @Test
    fun aContentRegionAboveANavigationOnThePhoneIsReported() {
        val found =
            check(
                layout(
                    device = Device.Phone,
                    regions =
                        listOf(
                            region(id = "main", kind = RegionKind.Content, x = 0, y = 0, w = 100, h = 200),
                            region(id = "nav", kind = RegionKind.Navigation, x = 0, y = 200, w = 100, h = 50),
                        ),
                ),
            )
        found.single().elementId shouldBe "main"
    }

    @Test
    fun aNavigationBesideTheContentOnTheDesktopIsFine() {
        check(
            layout(
                regions =
                    listOf(
                        region(id = "head", kind = RegionKind.Header, x = 0, y = 0, w = 300, h = 40),
                        region(id = "nav", kind = RegionKind.Navigation, x = 0, y = 40, w = 100, h = 200),
                        region(id = "main", kind = RegionKind.Content, x = 100, y = 40, w = 200, h = 200),
                        region(id = "foot", kind = RegionKind.Footer, x = 0, y = 240, w = 300, h = 40),
                    ),
            ),
        ).shouldBeEmpty()
    }

    @Test
    fun aContentRegionLeftOfTheNavigationIsReported() {
        val found =
            check(
                layout(
                    regions =
                        listOf(
                            region(id = "main", kind = RegionKind.Content, x = 0, y = 0, w = 100, h = 200),
                            region(id = "nav", kind = RegionKind.Navigation, x = 100, y = 0, w = 100, h = 200),
                        ),
                ),
            )
        found.single().elementId shouldBe "main"
    }

    @Test
    fun twoNavigationsAreNotComparedAndEmptyRegionsAreSkipped() {
        check(
            layout(
                regions =
                    listOf(
                        region(id = "n1", kind = RegionKind.Navigation, x = 0, y = 100, w = 100, h = 50),
                        region(id = "n2", kind = RegionKind.Navigation, x = 0, y = 0, w = 100, h = 50),
                        region(id = "gone", kind = RegionKind.Footer, x = 0, y = 0, w = 100, h = 0),
                        region(id = "main", kind = RegionKind.Content, x = 0, y = 200, w = 100, h = 50),
                    ),
            ),
        ).shouldBeEmpty()
    }

    @Test
    fun aHugeNumberOfRegionsIsCutByTheBudget() {
        val regions = (0 until 400).map { region(id = "r$it", kind = RegionKind.Content, x = 0, y = it * 10, w = 10, h = 10) }
        val found = check(layout(regions = regions))
        found.last().message shouldContain "partly"
        found.size shouldBe 1
    }

    // UI-A11Y-022

    @Test
    fun aSmallDesktopTargetWithoutNeighborsIsExempt() {
        check(layout(interactive = listOf(target(id = "a", x = 0, y = 0, w = 20, h = 20)))).shouldBeEmpty()
    }

    @Test
    fun aSmallDesktopTargetNextToAnotherTargetIsReported() {
        val found =
            check(
                layout(
                    interactive =
                        listOf(
                            target(id = "small", x = 0, y = 0, w = 20, h = 20),
                            target(id = "big", x = 21, y = 0, w = 40, h = 40),
                        ),
                ),
            )
        found.single().elementId shouldBe "small"
        found.single().message shouldContain "20x20"
    }

    @Test
    fun aSmallDesktopTargetWithTenDpOfAirIsExempt() {
        // the 24 dp circle around the center of a 20 dp box reaches 2 dp beyond the box
        val interactive = listOf(target(id = "small", x = 0, y = 0, w = 20, h = 20), target(id = "big", x = 30, y = 0, w = 40, h = 40))
        check(layout(interactive = interactive)).shouldBeEmpty()
    }

    @Test
    fun twoSmallTargetsNeedTheirCirclesNotToIntersect() {
        val apart =
            layout(interactive = listOf(target(id = "a", x = 0, y = 0, w = 20, h = 20), target(id = "b", x = 14, y = 0, w = 20, h = 20)))
        check(apart).map { it.elementId } shouldBe listOf("a", "b")
        // centers exactly 24 apart: the circles touch but do not intersect
        val touching =
            layout(interactive = listOf(target(id = "a", x = 0, y = 0, w = 20, h = 20), target(id = "b", x = 24, y = 0, w = 20, h = 20)))
        check(touching).shouldBeEmpty()
    }

    @Test
    fun aSmallTargetNextToAnUndersizedButLongTargetIsReported() {
        // the long link is only too short, not too narrow: its center is far away, but its box touches the circle
        val interactive =
            listOf(target(id = "a", x = 0, y = 0, w = 20, h = 20), target(id = "link", x = 0, y = 15, w = 200, h = 10))
        check(layout(interactive = interactive)).map { it.elementId }.contains("a") shouldBe true
    }

    @Test
    fun onTheDesktopTheTargetsOfAnotherFrameDoNotCount() {
        val interactive =
            listOf(target(id = "a", x = 0, y = 0, w = 20, h = 20), target(id = "b", x = 22, y = 0, w = 40, h = 40, frameId = "dlg"))
        check(layout(interactive = interactive)).shouldBeEmpty()
    }

    @Test
    fun onThePhoneThereIsNoSpacingException() {
        check(
            layout(device = Device.Phone, interactive = listOf(target(id = "a", x = 0, y = 0, w = 100, h = 40))),
        ).single().elementId shouldBe
            "a"
        check(
            layout(device = Device.Phone, interactive = listOf(target(id = "a", x = 0, y = 0, w = 47, h = 48))),
        ).single().elementId shouldBe
            "a"
        check(layout(device = Device.Phone, interactive = listOf(target(id = "a", x = 0, y = 0, w = 48, h = 48)))).shouldBeEmpty()
    }

    @Test
    fun aDesktopTargetOfTheMinimumSizeIsFine() {
        check(
            layout(interactive = listOf(target(id = "a", x = 0, y = 0, w = 24, h = 24), target(id = "b", x = 25, y = 0, w = 24, h = 24))),
        ).shouldBeEmpty()
    }

    // real layouts

    private fun fixtures(): List<Pair<String, UiModel>> =
        listOf(
            "login" to loginModel(),
            "login-phone" to loginModel(device = Device.Phone),
            "login-error" to loginModel(emailError = "bad", openDialog = true),
            "list" to listModel(),
            "list-phone" to listModel(device = Device.Phone),
            "detail" to detailModel(),
            "form" to formModel(),
            "form-phone" to formModel(device = Device.Phone),
            "dashboard" to dashboardModel(),
            "dashboard-phone" to dashboardModel(device = Device.Phone),
            "states" to statesModel(),
            "sink" to kitchenSink(),
            "sink-phone" to kitchenSink(device = Device.Phone),
        )

    @Test
    fun theStandardLayoutOfEveryFixtureHasNoLayoutFinding() {
        for ((name, model) in fixtures()) {
            val result = UiLayout.layout(model = model)
            val found = result.screens.flatMap { check(it) }
            name to found.map { "${it.ruleId}@${it.elementId}: ${it.message}" } shouldBe (name to emptyList())
        }
    }
}
