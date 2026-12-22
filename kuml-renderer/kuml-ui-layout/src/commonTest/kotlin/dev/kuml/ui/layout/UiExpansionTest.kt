package dev.kuml.ui.layout

import dev.kuml.ui.AspectRatio
import dev.kuml.ui.CollectionView
import dev.kuml.ui.Device
import dev.kuml.ui.Dimension
import dev.kuml.ui.ErrorSummary
import dev.kuml.ui.FieldKind
import dev.kuml.ui.FormLayout
import dev.kuml.ui.RowDensity
import dev.kuml.ui.SectionLayout
import dev.kuml.ui.Severity
import dev.kuml.ui.Spacing
import dev.kuml.ui.Trend
import dev.kuml.ui.UiState
import dev.kuml.ui.dsl.a11y
import dev.kuml.ui.dsl.fill
import dev.kuml.ui.dsl.fixed
import io.kotest.matchers.shouldBe
import io.kotest.matchers.shouldNotBe
import kotlin.test.Test

/** One test per building block: slot ids, kinds and the key boxes. */
class UiExpansionTest {
    @Test
    fun section() {
        val r = layoutOf { section(title = "T", id = "sec") { text(content = "a", id = "a") } }
        r.node("sec/title").kind shouldBe UiLayoutKind.Heading
        r.node("sec/title").text!!.style shouldBe UiTextStyle.H2
        r.node("a").kind shouldBe UiLayoutKind.Text
        (r.node("a").y > r.node("sec/title").y) shouldBe true
    }

    @Test
    fun sectionGridUsesColumns() {
        val r =
            layoutOf {
                section(layout = SectionLayout.Grid(2), id = "g") {
                    repeat(4) { stat(label = "L$it", value = "V", id = "st$it") }
                }
            }
        r.has("g/grid") shouldBe true
        r.node("st0").x shouldBe r.node("g/grid").x
        r.node("st1").x shouldBe r.node("g/grid").x + r.node("st0").w + 16
        r.node("st2").y shouldBe r.node("st0").y + r.node("st0").h + 16
    }

    @Test
    fun card() {
        val r = layoutOf { card(title = "C", id = "c", width = fixed(Dimension.M)) { text(content = "x", id = "x") } }
        r.node("c").w shouldBe 240
        r.node("c/title").x shouldBe r.node("c").x + 16
        r.node("x").w shouldBe 240 - 32
    }

    @Test
    fun dividerInColumnAndRow() {
        val r =
            layoutOf {
                column(id = "col") { divider(id = "d1") }
                row(id = "row", height = fixed(dp = 50)) { divider(id = "d2") }
            }
        r.node("d1").h shouldBe 1
        r.node("d1").w shouldBe r.node("col").w
        r.node("d2").w shouldBe 1
        r.node("d2").h shouldBe 50
    }

    @Test
    fun text() {
        val r = layoutOf { text(content = "Hello world", id = "t") }
        r.node("t").text!!.lines shouldBe listOf("Hello world")
        r.node("t").h shouldBe 20
    }

    @Test
    fun icon() {
        val r = layoutOf { icon(name = "star", label = "Star", id = "i") }
        r.node("i").w shouldBe 24
        r.node("i").h shouldBe 24
    }

    @Test
    fun image() {
        val r = layoutOf { column(width = fixed(dp = 320)) { image(alt = "Alt", ratio = AspectRatio.R16x9, id = "im") } }
        r.node("im").w shouldBe 320
        r.node("im").h shouldBe 180
    }

    @Test
    fun placeholder() {
        val r = layoutOf { column(width = fixed(dp = 400)) { placeholder(label = "Chart", ratio = AspectRatio.R4x3, id = "p") } }
        r.node("p").h shouldBe 300
        val label = r.node("p/label")
        (kotlin.math.abs(label.x + label.w / 2 - (r.node("p").x + 200)) <= 1) shouldBe true
        (kotlin.math.abs(label.y + label.h / 2 - (r.node("p").y + 150)) <= 1) shouldBe true
    }

    @Test
    fun stat() {
        val r = layoutOf { stat(label = "Revenue", value = "1.2M", delta = "+4%", trend = Trend.Up, id = "st") }
        r.node("st/value").text!!.style shouldBe UiTextStyle.H2
        r.node("st/delta").text!!.lines shouldBe listOf("+4%")
        r.node("st/trend").text!!.lines shouldBe listOf("rising")
        r.node("st/trend").y shouldBe r.node("st/delta").y
        (r.node("st/value").y > r.node("st/label").y) shouldBe true
    }

    @Test
    fun notice() {
        val r = layoutOf(lang = "de") { notice(message = "Msg", severity = Severity.Warning, title = "Titel", id = "n") }
        r.node("n/severity").text!!.lines shouldBe listOf("Warnung")
        r.node("n/title").y shouldBe r.node("n/severity").y
        (r.node("n/message").y > r.node("n/severity").y) shouldBe true
        r.node("n/icon").w shouldBe 24
    }

    @Test
    fun detailDesktopAndPhone() {
        val build: dev.kuml.ui.dsl.ContentScope.() -> Unit = {
            detail(title = "D", id = "d") { entry(label = "Name", value = "Value", id = "e1") }
        }
        val desktop = layoutOf(block = build)
        desktop.node("e1/value").y shouldBe desktop.node("e1/label").y
        (desktop.node("e1/value").x > desktop.node("e1/label").x) shouldBe true
        val phone = layoutOf(device = Device.Phone, block = build)
        (phone.node("e1/value").y > phone.node("e1/label").y) shouldBe true
        phone.codes().contains(UiLayoutCodes.DEVICE_ADAPTED) shouldBe true
    }

    @Test
    fun formWithErrorSummary() {
        val r =
            layoutOf {
                form(title = "F", errorSummary = ErrorSummary.Top, id = "f") {
                    field(label = "Mail", kind = FieldKind.Email, id = "m", state = UiState.Error("bad"))
                    field(label = "Name", id = "n")
                }
            }
        r.node("f/errorSummary").kind shouldBe UiLayoutKind.ErrorSummary
        r.node("f/errorSummary/1").kind shouldBe UiLayoutKind.Link
        r
            .node("f/errorSummary/1")
            .text!!
            .lines
            .joinToString(" ") shouldBe "Mail: bad"
        (r.node("m").y > r.node("f/errorSummary").y) shouldBe true
        r.has("f/errorSummary/2") shouldBe false
        val s = r.screens.single()
        s.interactive.any { it.id == "f/errorSummary/1" && it.sourceId == "m" } shouldBe true
    }

    @Test
    fun formWithoutErrorsHasNoSummary() {
        val r = layoutOf { form(title = "F", id = "f") { field(label = "Name", id = "n") } }
        r.has("f/errorSummary") shouldBe false
    }

    @Test
    fun fieldKindsAndStates() {
        val r =
            layoutOf {
                column(width = fixed(dp = 400)) {
                    field(label = "A", required = true, hint = "hint", id = "a")
                    field(label = "B", kind = FieldKind.Multiline, id = "b")
                    field(label = "C", kind = FieldKind.Toggle(on = true), id = "c")
                    field(label = "D", kind = FieldKind.Choice(options = listOf("x", "y"), selected = listOf("x")), id = "d")
                    field(label = "E", kind = FieldKind.Secret, value = "abc", id = "e")
                    field(label = "F", id = "f", state = UiState.Error("oops"))
                }
            }
        r.node("a/required").text!!.lines shouldBe listOf("Required")
        r.node("a/hint").kind shouldBe UiLayoutKind.Text
        r.node("a/input").h shouldBe 40
        r.node("b/input").h shouldBe 88
        r.node("c/input").kind shouldBe UiLayoutKind.Toggle
        r.node("c/track").w shouldBe 40
        r.node("c/track").h shouldBe 24
        r.node("d/input").text!!.lines shouldBe listOf("x")
        r.node("e/input").text!!.lines shouldBe listOf("\u2022\u2022\u2022")
        r
            .node("f/error")
            .text!!
            .lines
            .joinToString(" ") shouldBe "Error: oops"
    }

    @Test
    fun actionButtonAndLink() {
        val r =
            layoutOf {
                action(label = "OK", id = "b")
                action(label = "More", emphasis = dev.kuml.ui.ActionEmphasis.Link, id = "l")
            }
        r.node("b").kind shouldBe UiLayoutKind.Button
        r.node("b").w shouldBe 2 * 8 + 32
        r.node("b").h shouldBe 40
        r.node("l").kind shouldBe UiLayoutKind.Link
        r.node("l").h shouldBe 20
        r.screens
            .single()
            .interactive
            .first { it.id == "l" }
            .rect.height shouldBe 24
    }

    @Test
    fun actionFillWidthStretches() {
        val r = layoutOf { column(width = fixed(dp = 300)) { action(label = "Go", width = fill(), id = "b") } }
        r.node("b").w shouldBe 300
    }

    @Test
    fun collectionTable() {
        val r =
            layoutOf {
                collection(title = "T", presentation = CollectionView.Table, id = "c") {
                    col(header = "Name", width = fill(1), id = "c1")
                    col(header = "Qty", width = fixed(dp = 100), id = "c2")
                    sampleRow("Apple", "3", id = "r1")
                }
            }
        r.node("c1/header").kind shouldBe UiLayoutKind.TableHeaderCell
        r.node("r1").kind shouldBe UiLayoutKind.TableRow
        r.node("r1/cell-1").kind shouldBe UiLayoutKind.TableCell
        r.node("r1/cell-2").w shouldBe 100
        r.node("r1").h shouldBe 48
        r.node("c1/header").x shouldBe r.node("r1/cell-1").x
        r.screens
            .single()
            .interactive
            .none { it.sourceId == "r1" } shouldBe true
    }

    @Test
    fun collectionCompactAndRowTarget() {
        val model =
            dev.kuml.ui.dsl.ui(name = "m", lang = "en") {
                val target = screen(title = "Other", id = "other") { text(content = "x") }
                screen(title = "S", id = "s") {
                    collection(title = "T", density = RowDensity.Compact, rowTarget = target, id = "c") {
                        col(header = "Name", id = "c1")
                        sampleRow("Apple", id = "r1")
                    }
                }
            }
        val r = UiLayout.layout(model = model)
        r.node("r1").h shouldBe 36
        r.node("r1/cell-1").kind shouldBe UiLayoutKind.Link
        r.screens
            .last()
            .interactive
            .count { it.sourceId == "r1" } shouldBe 1
    }

    @Test
    fun collectionListAndCards() {
        val build: dev.kuml.ui.dsl.ContentScope.(CollectionView) -> Unit = { view ->
            collection(title = "T", presentation = view, id = "c") {
                col(header = "A", id = "a")
                col(header = "B", id = "b")
                repeat(3) { sampleRow("n$it", "m$it", id = "r$it") }
            }
        }
        val list = layoutOf { build(CollectionView.List) }
        list.node("r0").kind shouldBe UiLayoutKind.ListRow
        list.node("r0/cell-2").text!!.style shouldBe UiTextStyle.Caption
        val cards = layoutOf { build(CollectionView.Cards) }
        cards.node("r0").kind shouldBe UiLayoutKind.CardItem
        cards.node("r1").y shouldBe cards.node("r0").y
        (cards.node("r1").x > cards.node("r0").x) shouldBe true
        val phone = layoutOf(device = Device.Phone) { build(CollectionView.Cards) }
        (phone.node("r1").y > phone.node("r0").y) shouldBe true
        phone.codes().contains(UiLayoutCodes.DEVICE_ADAPTED) shouldBe true
    }

    @Test
    fun collectionStatesUseSlotsOrTexts() {
        val r =
            layoutOf(lang = "de") {
                collection(title = "A", id = "ca", state = UiState.Empty) { col(header = "X", id = "xa") }
                collection(title = "B", id = "cb", state = UiState.Loading) { col(header = "X", id = "xb") }
                collection(title = "C", id = "cc", state = UiState.Empty) {
                    col(header = "X", id = "xc")
                    whenEmpty { text(content = "custom", id = "cust") }
                }
            }
        r
            .node("ca/empty")
            .text!!
            .lines
            .joinToString(" ") shouldBe "Keine Einträge"
        r
            .node("cb/loading")
            .text!!
            .lines
            .joinToString(" ") shouldBe "Wird geladen"
        r.node("cc/empty").kind shouldBe UiLayoutKind.Container
        r.node("cust").kind shouldBe UiLayoutKind.Text
        r.has("ca/table") shouldBe false
    }

    @Test
    fun tabsShowOnlySelectedPanel() {
        val r =
            layoutOf {
                tabs(label = "T", id = "ts") {
                    tab(label = "One", id = "t1") { text(content = "in one", id = "o1") }
                    tab(label = "Two", selected = true, id = "t2") { text(content = "in two", id = "o2") }
                }
            }
        r.node("ts/list").kind shouldBe UiLayoutKind.TabList
        r.node("t1").kind shouldBe UiLayoutKind.Tab
        r.node("t1").h shouldBe 40
        r.has("t2/panel") shouldBe true
        r.has("t1/panel") shouldBe false
        r.has("o2") shouldBe true
        r.has("o1") shouldBe false
    }

    @Test
    fun chip() {
        val r = layoutOf { chip(label = "Tag", selectable = true, id = "c1") }
        r.node("c1").kind shouldBe UiLayoutKind.Chip
        r.node("c1").h shouldBe 32
        r.node("c1").w shouldBe 3 * 8 + 24
        r.screens
            .single()
            .interactive
            .any { it.id == "c1" } shouldBe true
        layoutOf { chip(label = "Tag", id = "c2") }
            .screens
            .single()
            .interactive
            .isEmpty() shouldBe true
    }

    @Test
    fun columnAndRow() {
        val r =
            layoutOf {
                row(spacing = Spacing.S, id = "r") {
                    text(content = "a", id = "a")
                    text(content = "b", id = "b")
                }
                column(spacing = Spacing.L, id = "c") {
                    text(content = "a", id = "ca")
                    text(content = "b", id = "cb")
                }
            }
        r.node("b").x shouldBe r.node("a").x + r.node("a").w + 8
        r.node("cb").y shouldBe r.node("ca").y + 20 + 24
    }

    @Test
    fun boxOverlaps() {
        val r =
            layoutOf {
                box(id = "bx", padding = Spacing.S) {
                    column(width = fixed(dp = 100), height = fixed(dp = 40), id = "p") {}
                    column(width = fixed(dp = 60), height = fixed(dp = 80), id = "q") {}
                }
            }
        r.node("bx").kind shouldBe UiLayoutKind.Overlay
        r.node("p").x shouldBe r.node("q").x
        r.node("bx").h shouldBe 80 + 16
        r.node("p").x shouldBe r.node("bx").x + 8
    }

    @Test
    fun spacerFlexibleAndFixed() {
        val r =
            layoutOf {
                row(width = fixed(dp = 300), spacing = Spacing.None, id = "r") {
                    column(width = fixed(dp = 50), height = fixed(dp = 10), id = "a") {}
                    spacer(id = "sp")
                    column(width = fixed(dp = 50), height = fixed(dp = 10), id = "b") {}
                }
                column(spacing = Spacing.None, id = "col") {
                    text(content = "t", id = "t")
                    spacer(size = Spacing.L, id = "sp2")
                    text(content = "u", id = "u")
                }
            }
        r.node("sp").w shouldBe 200
        r.node("b").x shouldBe r.node("r").x + 250
        r.node("sp2").h shouldBe 24
        r.node("u").y shouldBe r.node("t").y + 20 + 24
    }

    @Test
    fun screenTitleHiddenButFirstInReadingOrder() {
        val model =
            dev.kuml.ui.dsl.ui(name = "m", lang = "en") {
                screen(title = "Hidden", showTitle = false, id = "s") { text(content = "x", id = "x") }
            }
        val s = UiLayout.layout(model = model).screens.single()
        val title = s.frame.children.first()
        title.id shouldBe "s/title"
        title.visuallyHidden shouldBe true
        title.h shouldBe 0
        s.readingOrder.first() shouldBe "s/title"
    }

    @Test
    fun nodeStatesAddMarkers() {
        val r =
            layoutOf(lang = "de") {
                card(id = "a", state = UiState.Loading) {}
                card(id = "b", state = UiState.Empty) {}
                card(id = "c", state = UiState.Error("kaputt")) {}
            }
        r
            .node("a/loading")
            .text!!
            .lines
            .joinToString(" ") shouldBe "Wird geladen"
        r
            .node("b/empty")
            .text!!
            .lines
            .joinToString(" ") shouldBe "Keine Daten"
        r
            .node("c/error")
            .text!!
            .lines
            .joinToString(" ") shouldBe "Fehler: kaputt"
        r.node("a/loading") shouldNotBe null
    }

    @Test
    fun hiddenAndDecorativeFilterReadingOrder() {
        val model =
            dev.kuml.ui.dsl.ui(name = "m", lang = "en") {
                screen(title = "S", id = "s") {
                    text(content = "shown", id = "shown")
                    text(content = "gone", id = "gone", a11y = a11y(hidden = true))
                    icon(name = "star", label = null, id = "deco")
                    image(alt = null, id = "pic")
                }
            }
        val order =
            UiLayout
                .layout(model = model)
                .screens
                .single()
                .readingOrder
        order.contains("shown") shouldBe true
        order.contains("gone") shouldBe false
        order.contains("deco") shouldBe false
        order.contains("pic") shouldBe false
    }

    @Test
    fun boxReadingOrderFollowsOverride() {
        val model =
            dev.kuml.ui.dsl.ui(name = "m", lang = "en") {
                screen(title = "S", id = "s") {
                    box(id = "bx") {
                        text(content = "first declared", id = "one", a11y = a11y(readingOrder = 2))
                        text(content = "second declared", id = "two", a11y = a11y(readingOrder = 1))
                    }
                }
            }
        val order =
            UiLayout
                .layout(model = model)
                .screens
                .single()
                .readingOrder
        (order.indexOf("two") < order.indexOf("one")) shouldBe true
    }

    @Test
    fun formLayoutsInlineAndTwoColumn() {
        val inline =
            layoutOf {
                form(title = "F", layout = FormLayout.Inline, id = "f") {
                    field(label = "A", id = "a")
                    field(label = "B", id = "b")
                    action(label = "Go", id = "go")
                }
            }
        inline.node("a").y shouldBe inline.node("b").y
        (inline.node("b").x > inline.node("a").x) shouldBe true
        inline.node("go").h shouldBe 40
        val two =
            layoutOf {
                form(title = "F", layout = FormLayout.TwoColumn, id = "f") {
                    field(label = "A", id = "a")
                    field(label = "B", id = "b")
                    field(label = "C", id = "c")
                    action(label = "Go", id = "go")
                }
            }
        two.node("a").y shouldBe two.node("b").y
        (two.node("c").y > two.node("a").y) shouldBe true
        two.node("c").x shouldBe two.node("a").x
        (two.node("go").y > two.node("c").y) shouldBe true
    }
}
