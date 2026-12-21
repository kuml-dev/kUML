package dev.kuml.ui.dsl

import dev.kuml.ui.CollectionCol
import dev.kuml.ui.CollectionView
import dev.kuml.ui.HAlign
import dev.kuml.ui.RowDensity
import dev.kuml.ui.UiCollection
import dev.kuml.ui.UiSize
import dev.kuml.ui.UiState
import dev.kuml.ui.UiTabs
import dev.kuml.ui.UiText
import io.kotest.matchers.shouldBe
import kotlin.test.Test

class CollectionTabsBuilderTest {
    @Test
    fun colDefaults() {
        val c =
            nodeOf<UiCollection> {
                collection {
                    col(header = "Title")
                    col(header = "Status", width = fixed(token = dev.kuml.ui.Dimension.S), align = HAlign.End, id = "st")
                }
            }
        c.cols[0].width shouldBe UiSize.Fill(weight = 1)
        c.cols[0].align shouldBe HAlign.Start
        c.cols[1] shouldBe
            CollectionCol(id = "st", header = "Status", width = UiSize.FixedToken(token = dev.kuml.ui.Dimension.S), align = HAlign.End)
    }

    @Test
    fun collectionDefaultsAndExplicitValues() {
        val d = nodeOf<UiCollection> { collection { } }
        d.presentation shouldBe CollectionView.Table
        d.density shouldBe RowDensity.Regular
        d.rowTarget shouldBe null
        d.title shouldBe null

        lateinit var detail: dev.kuml.ui.ScreenRef
        val model =
            ui(name = "m", lang = "en") {
                detail = screen(title = "Detail", id = "detail") { }
                screen(title = "S") {
                    collection(
                        title = "Tickets",
                        presentation = CollectionView.Cards,
                        density = RowDensity.Compact,
                        rowTarget = detail,
                    ) { }
                }
            }
        val c = model.screens[1].content().single() as UiCollection
        c.title shouldBe "Tickets"
        c.presentation shouldBe CollectionView.Cards
        c.density shouldBe RowDensity.Compact
        c.rowTarget shouldBe "detail"
    }

    @Test
    fun sampleRows() {
        val c =
            nodeOf<UiCollection> {
                collection {
                    col(header = "A")
                    col(header = "B")
                    sampleRow("a1", "b1")
                    sampleRow("a2", "b2", state = UiState.Selected, id = "second")
                }
            }
        c.rows.size shouldBe 2
        c.rows[0].cells shouldBe listOf("a1", "b1")
        c.rows[0].state shouldBe UiState.Default
        c.rows[1].state shouldBe UiState.Selected
        c.rows[1].id shouldBe "second"
    }

    @Test
    fun cellCountMismatchIsNotABuilderError() {
        val c =
            nodeOf<UiCollection> {
                collection {
                    col(header = "A")
                    sampleRow("1", "2", "3")
                }
            }
        c.rows
            .single()
            .cells.size shouldBe 3
    }

    @Test
    fun slots() {
        val none = nodeOf<UiCollection> { collection { } }
        none.slots.empty shouldBe null
        none.slots.loading shouldBe null
        none.slots.error shouldBe null

        val c =
            nodeOf<UiCollection> {
                collection {
                    whenEmpty { text(content = "nothing") }
                    whenLoading { }
                    whenError {
                        text(content = "oops")
                        action(label = "Retry")
                    }
                }
            }
        (c.slots.empty!!.single() as UiText).content shouldBe "nothing"
        c.slots.loading shouldBe emptyList()
        c.slots.error!!.size shouldBe 2
    }

    @Test
    fun secondSlotCallIsRejected() {
        expectRule(ruleId = null) {
            contentModel {
                collection {
                    whenEmpty { }
                    whenEmpty { }
                }
            }
        }
        expectRule(ruleId = null) {
            contentModel {
                collection {
                    whenLoading { }
                    whenLoading { }
                }
            }
        }
        expectRule(ruleId = null) {
            contentModel {
                collection {
                    whenError { }
                    whenError { }
                }
            }
        }
    }

    @Test
    fun sampleRowStateMatrix() {
        expectRule(ruleId = "UI-STA-001") { contentModel { collection { sampleRow("x", state = UiState.Disabled) } } }
    }

    @Test
    fun tabsSelectFirstByDefault() {
        val t =
            nodeOf<UiTabs> {
                tabs(label = "View") {
                    tab(label = "One") { text(content = "1") }
                    tab(label = "Two") { }
                }
            }
        t.label shouldBe "View"
        t.tabs.map { it.selected } shouldBe listOf(true, false)
        t.tabs[0].children.size shouldBe 1
    }

    @Test
    fun explicitSelectionIsKept() {
        val t =
            nodeOf<UiTabs> {
                tabs {
                    tab(label = "One") { }
                    tab(label = "Two", selected = true) { }
                }
            }
        t.tabs.map { it.selected } shouldBe listOf(false, true)
    }

    @Test
    fun twoSelectedStayUntouched() {
        val t =
            nodeOf<UiTabs> {
                tabs {
                    tab(label = "One", selected = true) { }
                    tab(label = "Two", selected = true) { }
                }
            }
        t.tabs.map { it.selected } shouldBe listOf(true, true)
    }

    @Test
    fun emptyTabs() {
        nodeOf<UiTabs> { tabs { } }.tabs shouldBe emptyList()
    }

    @Test
    fun tabStateAndHandle() {
        expectRule(ruleId = "UI-STA-001") { contentModel { tabs { tab(label = "x", state = UiState.Selected) { } } } }
        lateinit var ref: dev.kuml.ui.ElementRef
        val t =
            nodeOf<UiTabs> {
                tabs { ref = tab(label = "One", id = "one", state = UiState.Disabled) { } }
            }
        ref.id.startsWith("~") shouldBe true
        t.tabs.single().id shouldBe "one"
        t.tabs.single().state shouldBe UiState.Disabled
        t.tabs.single().icon shouldBe null
    }
}
