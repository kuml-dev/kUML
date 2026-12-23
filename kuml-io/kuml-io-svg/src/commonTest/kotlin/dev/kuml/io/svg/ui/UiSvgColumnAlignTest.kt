package dev.kuml.io.svg.ui

import dev.kuml.ui.CollectionView
import dev.kuml.ui.HAlign
import dev.kuml.ui.RegionKind
import dev.kuml.ui.dsl.ui
import dev.kuml.ui.layout.UiLayoutKind
import dev.kuml.ui.layout.UiLayoutNode
import dev.kuml.ui.layout.UiLayoutTokens
import io.kotest.matchers.shouldBe
import kotlin.test.Test

/** ADR-0019 wave 1d-4: table columns honour `HAlign` via `text-anchor`; structure assertions only. */
class UiSvgColumnAlignTest {
    private val model =
        ui(name = "t", lang = "de") {
            screen(title = "Liste", id = "s") {
                region(kind = RegionKind.Content) {
                    collection(title = "Alle", presentation = CollectionView.Table) {
                        col(header = "Name", id = "c1")
                        col(header = "Seit", align = HAlign.End, id = "c2")
                        col(header = "Mitte", align = HAlign.Center, id = "c3")
                        sampleRow("Anna", "2021", "x")
                    }
                }
            }
        }

    private fun textOf(
        root: XElem,
        content: String,
    ): XElem = root.flatten().first { it.name == "text" && it.text.toString() == content }

    @Test
    fun endCenterAndStartColumns() {
        val (layout, svg) = render(model = model)
        val root = MiniXml.parse(svg.screens.single().svg)
        val nodes = flat(layout.screens.single().frame)
        val pad = UiLayoutTokens.CELL_PAD_X

        val endCell = nodes.first { it.kind == UiLayoutKind.TableCell && it.text!!.lines == listOf("2021") }.rect
        val end = textOf(root = root, content = "2021")
        end.attr("text-anchor") shouldBe "end"
        end.attr("x") shouldBe (endCell.x + endCell.width - pad).toString()

        val endHead = nodes.first { it.id == "c2/header" }.rect
        val endH = textOf(root = root, content = "Seit")
        endH.attr("text-anchor") shouldBe "end"
        endH.attr("x") shouldBe (endHead.x + endHead.width - pad).toString()

        val midCell = nodes.first { it.kind == UiLayoutKind.TableCell && it.text!!.lines == listOf("x") }.rect
        val mid = textOf(root = root, content = "x")
        mid.attr("text-anchor") shouldBe "middle"
        mid.attr("x") shouldBe (midCell.x + midCell.width / 2).toString()

        val startCell = nodes.first { it.kind == UiLayoutKind.TableCell && it.text!!.lines == listOf("Anna") }.rect
        val start = textOf(root = root, content = "Anna")
        start.attr("text-anchor") shouldBe null
        start.attr("x") shouldBe (startCell.x + pad).toString()
    }

    @Test
    fun titleAndHeaderContentShareOneEdge() {
        val m =
            ui(name = "t", lang = "de") {
                screen(title = "Liste", id = "s") {
                    region(kind = RegionKind.Header) { text(content = "Kopf") }
                }
            }
        val (layout, svg) = render(model = m)
        val root = MiniXml.parse(svg.screens.single().svg)
        val header = flat(layout.screens.single().frame).first { it.kind == UiLayoutKind.Region }
        textOf(root = root, content = "Liste").attr("x") shouldBe (UiLayoutTokens.spacing(dev.kuml.ui.Spacing.S)).toString()
        textOf(root = root, content = "Kopf").attr("x") shouldBe (header.rect.x + 8).toString()
    }

    private fun flat(n: UiLayoutNode): List<UiLayoutNode> = listOf(n) + n.children.flatMap { flat(it) }
}
