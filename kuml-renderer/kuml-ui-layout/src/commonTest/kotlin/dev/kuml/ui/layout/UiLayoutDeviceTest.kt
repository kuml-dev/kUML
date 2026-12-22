package dev.kuml.ui.layout

import dev.kuml.ui.Device
import dev.kuml.ui.FormLayout
import dev.kuml.ui.RegionKind
import dev.kuml.ui.SectionLayout
import dev.kuml.ui.dsl.ui
import io.kotest.matchers.shouldBe
import kotlin.test.Test

class UiLayoutDeviceTest {
    private fun navModel(device: Device) =
        ui(name = "m", lang = "en") {
            screen(title = "S", device = device, id = "s") {
                region(kind = RegionKind.Navigation, label = "Main", id = "nav") { text(content = "Home", id = "home") }
                region(kind = RegionKind.Content, id = "content") { text(content = "Body", id = "body") }
            }
        }

    @Test
    fun navigationIsALeftColumnOnDesktop() {
        val r = UiLayout.layout(model = navModel(Device.Desktop))
        r.node("nav").x shouldBe 0
        r.node("nav").w shouldBe 240
        r.node("content").x shouldBe 240
        r.node("content").y shouldBe r.node("nav").y
        r.screens
            .single()
            .readingOrder
            .indexOf("nav") shouldBe 1
    }

    @Test
    fun navigationIsAboveContentOnPhone() {
        val r = UiLayout.layout(model = navModel(Device.Phone))
        r.node("nav").w shouldBe 390
        (r.node("content").y >= r.node("nav").y + r.node("nav").h) shouldBe true
        r.node("content").x shouldBe 0
        r.screens
            .single()
            .readingOrder
            .indexOf("nav") shouldBe 1
    }

    @Test
    fun phoneAdaptsTwoColumnFormAndWideGrid() {
        val r =
            layoutOf(device = Device.Phone) {
                form(title = "F", layout = FormLayout.TwoColumn, id = "f") {
                    field(label = "A", id = "a")
                    field(label = "B", id = "b")
                }
                section(layout = SectionLayout.Grid(4), id = "g") {
                    repeat(4) { stat(label = "L", value = "V", id = "st$it") }
                }
            }
        r.warnings.count { it.code == UiLayoutCodes.DEVICE_ADAPTED } shouldBe 2
        r.warnings.all { it.severity == UiLayoutSeverity.Info || it.code != UiLayoutCodes.DEVICE_ADAPTED } shouldBe true
        (r.node("b").y > r.node("a").y) shouldBe true
        r.node("st0").y shouldBe r.node("st1").y
        (r.node("st2").y > r.node("st0").y) shouldBe true
    }

    @Test
    fun desktopDoesNotAdapt() {
        val r =
            layoutOf {
                form(title = "F", layout = FormLayout.TwoColumn, id = "f") { field(label = "A", id = "a") }
                section(layout = SectionLayout.Grid(4), id = "g") { repeat(4) { stat(label = "L", value = "V") } }
            }
        r.warnings.none { it.code == UiLayoutCodes.DEVICE_ADAPTED } shouldBe true
    }

    @Test
    fun phoneScreenIs390WideAndDialogs358() {
        val r = UiLayout.layout(model = loginModel(device = Device.Phone))
        r.screens
            .last()
            .frame.w shouldBe 390
        r.screens
            .last()
            .dialogs
            .single()
            .w shouldBe 358
    }
}
