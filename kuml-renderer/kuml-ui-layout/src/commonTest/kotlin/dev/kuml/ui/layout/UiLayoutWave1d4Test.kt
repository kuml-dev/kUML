package dev.kuml.ui.layout

import dev.kuml.ui.ActionIntent
import dev.kuml.ui.AspectRatio
import dev.kuml.ui.CollectionView
import dev.kuml.ui.CrossAlign
import dev.kuml.ui.Device
import dev.kuml.ui.HAlign
import dev.kuml.ui.MainArrange
import dev.kuml.ui.PlaceholderKind
import dev.kuml.ui.RegionKind
import dev.kuml.ui.dsl.ContentScope
import dev.kuml.ui.dsl.fill
import dev.kuml.ui.dsl.fixed
import dev.kuml.ui.dsl.ui
import io.kotest.matchers.shouldBe
import io.kotest.matchers.shouldNotBe
import kotlin.test.Test

/** ADR-0019 wave 1d-4: column alignment, header row, media with a fixed aspect ratio. Geometry only, font independent. */
class UiLayoutWave1d4Test {
    private fun headerListLayout(device: Device = Device.Desktop): UiLayoutResult =
        UiLayout.layout(
            model =
                ui(name = "m", lang = "de") {
                    screen(title = "Mitglieder", id = "s", device = device) {
                        region(kind = RegionKind.Header, id = "hdr") {
                            row(arrange = MainArrange.SpaceBetween, id = "hrow") {
                                text(content = "Mitglieder", id = "ht")
                                action(label = "Neu anlegen", intent = ActionIntent.Primary, id = "hbtn")
                            }
                        }
                        region(kind = RegionKind.Content, id = "cnt") {
                            collection(title = "Alle", presentation = CollectionView.Table, id = "tbl") {
                                col(header = "Name", id = "c1")
                                col(header = "Seit", align = HAlign.End, id = "c2")
                                col(header = "Mitte", align = HAlign.Center, id = "c3")
                                sampleRow("Anna", "2021", "x")
                                sampleRow("Ben", "2023", "y")
                            }
                        }
                    }
                },
        )

    @Test
    fun tableCellsCarryColumnAlignment() {
        val r = headerListLayout()
        r.node("c1/header").text!!.align shouldBe HAlign.Start
        r.node("c2/header").text!!.align shouldBe HAlign.End
        r.node("c3/header").text!!.align shouldBe HAlign.Center
        val cells = r.all().filter { it.kind == UiLayoutKind.TableCell }
        cells.size shouldBe 6
        cells.map { it.text!!.align }.distinct().toSet() shouldBe setOf(HAlign.Start, HAlign.End, HAlign.Center)
        cells.filter { it.id.endsWith("cell-2") }.all { it.text!!.align == HAlign.End } shouldBe true
        cells.filter { it.id.endsWith("cell-1") }.all { it.text!!.align == HAlign.Start } shouldBe true
    }

    @Test
    fun headerRowSpansRegionAndTitleSharesTheEdge() {
        val r = headerListLayout()
        val hdr = r.node("hdr")
        val btn = r.node("hbtn")
        val first = r.node("ht")
        first.x shouldBe hdr.x + 8
        btn.x + btn.w shouldBe hdr.x + hdr.w - 8
        r.node("s/title").x + 8 shouldBe first.x
        r.node("s/title").text shouldNotBe null
    }

    @Test
    fun noChildLeavesItsContainerForReferenceShapes() {
        for (device in listOf(Device.Desktop, Device.Phone)) {
            val r = headerListLayout(device)
            for (s in r.screens) {
                fun check(n: UiLayoutNode) {
                    for (c in n.children) {
                        if (c.rect.x < n.rect.x || c.rect.x + c.rect.width > n.rect.x + n.rect.width) {
                            throw AssertionError("${c.id} leaves ${n.id}: ${c.rect} vs ${n.rect}")
                        }
                        check(c)
                    }
                }
                check(s.frame)
            }
        }
    }

    private fun media(
        device: Device = Device.Desktop,
        block: ContentScope.() -> Unit,
    ): UiLayoutResult = layoutOf(device = device, block = block)

    @Test
    fun placeholderHugsAt480WithRatio() {
        val r = media { placeholder(label = "Chart", kind = PlaceholderKind.Chart, ratio = AspectRatio.R16x9, id = "p") }
        r.node("p").w shouldBe 480
        r.node("p").h shouldBe 270
    }

    @Test
    fun placeholderOnPhoneUsesAvailableWidth() {
        val r = media(device = Device.Phone) { placeholder(label = "Chart", ratio = AspectRatio.R16x9, id = "p") }
        val frame = r.screens.single().frame
        r.node("p").w shouldBe r.node("p").w.coerceAtMost(frame.rect.width)
        (r.node("p").w < 480) shouldBe true
        r.node("p").h shouldBe r.node("p").w * 9 / 16
    }

    @Test
    fun fillWidthTakesAllAndRatioDecidesHeight() {
        val r = media { placeholder(label = "Chart", ratio = AspectRatio.R16x9, width = fill(), id = "p") }
        (r.node("p").w > 480) shouldBe true
        r.node("p").h shouldBe r.node("p").w * 9 / 16
    }

    @Test
    fun otherRatios() {
        val r =
            media {
                placeholder(label = "A", ratio = AspectRatio.R4x3, id = "a")
                placeholder(label = "B", ratio = AspectRatio.Square, id = "b")
            }
        r.node("a").w shouldBe 480
        r.node("a").h shouldBe 360
        r.node("b").w shouldBe 480
        r.node("b").h shouldBe 480
    }

    @Test
    fun explicitHeightWinsWidthStays() {
        val r = media { placeholder(label = "A", ratio = AspectRatio.R16x9, height = fixed(dp = 100), id = "a") }
        r.node("a").w shouldBe 480
        r.node("a").h shouldBe 100
    }

    @Test
    fun imageBehavesLikePlaceholder() {
        val r = media { image(alt = "Bild", ratio = AspectRatio.R16x9, id = "i") }
        r.node("i").w shouldBe 480
        r.node("i").h shouldBe 270
    }

    @Test
    fun stretchColumnDoesNotStretchRatioMedia() {
        val r =
            media {
                column(align = CrossAlign.Stretch, id = "col") {
                    placeholder(label = "A", ratio = AspectRatio.R16x9, id = "a")
                }
            }
        r.node("a").w shouldBe 480
        r.node("a").h shouldBe 270
    }
}
