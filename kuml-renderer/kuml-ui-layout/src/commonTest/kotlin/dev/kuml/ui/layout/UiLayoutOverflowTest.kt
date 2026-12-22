package dev.kuml.ui.layout

import dev.kuml.ui.CrossAlign
import dev.kuml.ui.Dimension
import dev.kuml.ui.SectionLayout
import dev.kuml.ui.Spacing
import dev.kuml.ui.dsl.ContentScope
import dev.kuml.ui.dsl.fill
import dev.kuml.ui.dsl.fixed
import io.kotest.matchers.shouldBe
import kotlin.test.Test

class UiLayoutOverflowTest {
    @Test
    fun overlongWordWarnsAboutTextOverflow() {
        val r = layoutOf { column(width = fixed(Dimension.Xs)) { text(content = "a".repeat(100), id = "t") } }
        r.warnings.any { it.code == UiLayoutCodes.TEXT_OVERFLOW && it.elementId == "t" } shouldBe true
        r
            .node("t")
            .text!!
            .lines
            .single()
            .length shouldBe 100
    }

    @Test
    fun wideChildrenWarnAboutHorizontalOverflow() {
        val r =
            layoutOf {
                row(spacing = Spacing.None, id = "r") {
                    repeat(3) { column(width = fixed(Dimension.Xl)) {} }
                }
            }
        r.codes().contains(UiLayoutCodes.HORIZONTAL_OVERFLOW) shouldBe true
    }

    @Test
    fun fixedHeightTooSmallWarnsAboutVerticalOverflow() {
        val r =
            layoutOf {
                column(height = fixed(dp = 10), id = "c") {
                    text(content = "a")
                    text(content = "b")
                }
            }
        r.warnings.any { it.code == UiLayoutCodes.VERTICAL_OVERFLOW && it.elementId == "c" } shouldBe true
        r.node("c").h shouldBe 10
    }

    @Test
    fun tooDeepNestingIsCutOff() {
        fun ContentScope.nest(n: Int) {
            if (n > 0) column(id = "n$n") { nest(n - 1) }
        }
        val r = layoutOf { nest(200) }
        r.codes().contains(UiLayoutCodes.TOO_DEEP) shouldBe true
        r.has("n200") shouldBe true
    }

    @Test
    fun hugeFixedDpIsClamped() {
        val r = layoutOf { column(width = fixed(dp = 1_000_000_000), id = "c") {} }
        r.codes().contains(UiLayoutCodes.DP_CLAMPED) shouldBe true
        r.node("c").w shouldBe UiLayoutTokens.MAX_DP
    }

    @Test
    fun overflowReportedOnceForRepeatedLayout() {
        val r = layoutOf { column(width = fixed(Dimension.Xs)) { text(content = "a".repeat(100), id = "t") } }
        r.warnings.count { it.code == UiLayoutCodes.TEXT_OVERFLOW } shouldBe 1
    }

    @Test
    fun hugeTextStaysLinear() {
        val r = layoutOf { text(content = "word ".repeat(20_000), id = "t") }
        (
            r
                .node("t")
                .text!!
                .lines.size > 100
        ) shouldBe true
    }

    @Test
    fun nestedRowsThatReactToHeightStayFast() {
        // Every level asks its children to stretch; without the work budget this would double per level.
        fun ContentScope.nest(n: Int) {
            if (n > 0) {
                row(align = CrossAlign.Stretch, id = "r$n") {
                    text(content = "t$n")
                    column(arrange = dev.kuml.ui.MainArrange.Center) { nest(n - 1) }
                }
            }
        }
        val r = layoutOf { nest(60) }
        r.has("r60") shouldBe true
    }

    @Test
    fun wideFlatTreeIsLaidOut() {
        val r = layoutOf { repeat(3000) { text(content = "item $it", id = "i$it") } }
        r.node("i2999").y shouldBe r.node("i0").y + 2999 * (20 + 16)
    }
}

class UiLayoutReviewFixesTest {
    @Test
    fun hugGridKeepsFullColumnWidthWhenFewChildren() {
        val r =
            layoutOf {
                column(align = CrossAlign.Start) {
                    section(layout = SectionLayout.Grid(3), id = "g") {
                        action(label = "Alpha", id = "a")
                        action(label = "Bravo", id = "b")
                    }
                }
            }
        r.codes().contains(UiLayoutCodes.TEXT_OVERFLOW) shouldBe false
        (r.node("a").w >= 72) shouldBe true
    }

    @Test
    fun iconButtonInNarrowBoxWarnsAboutTextOverflow() {
        val r = layoutOf { action(label = "Speichern", icon = "save", width = fixed(110), id = "save") }
        r.warnings.any { it.code == UiLayoutCodes.TEXT_OVERFLOW && it.elementId == "save" } shouldBe true
    }

    @Test
    fun fillChildTallerThanItsShareWarns() {
        val r =
            layoutOf {
                column(height = fixed(200)) {
                    text(content = "a", height = fixed(100))
                    column(id = "inner", height = fill()) { text(content = "b", height = fixed(300)) }
                }
            }
        r.warnings.any { it.code == UiLayoutCodes.VERTICAL_OVERFLOW && it.elementId == "inner" } shouldBe true
    }
}
