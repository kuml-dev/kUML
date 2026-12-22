package dev.kuml.ui.layout

import dev.kuml.ui.CrossAlign
import dev.kuml.ui.MainArrange
import dev.kuml.ui.Spacing
import dev.kuml.ui.dsl.ContentScope
import dev.kuml.ui.dsl.fill
import dev.kuml.ui.dsl.fixed
import io.kotest.matchers.shouldBe
import kotlin.test.Test

class UiLayoutIntentsTest {
    private fun ContentScope.box(
        id: String,
        w: Int = 50,
        h: Int = 20,
    ) {
        column(width = fixed(dp = w), height = fixed(dp = h), id = id) {}
    }

    @Test
    fun fillWeightsShareTheRest() {
        val r =
            layoutOf {
                row(width = fixed(dp = 448), spacing = Spacing.None, id = "r") {
                    column(width = fill(3), id = "a") { text(content = "a") }
                    column(width = fill(1), id = "b") { text(content = "b") }
                }
            }
        r.node("a").w shouldBe 336
        r.node("b").w shouldBe 112
        r.node("b").x shouldBe r.node("a").x + 336
    }

    @Test
    fun equalFillGivesRemainderToFirstChildren() {
        val r =
            layoutOf {
                row(width = fixed(dp = 100), spacing = Spacing.None, id = "r") {
                    repeat(3) { i -> column(width = fill(), id = "c$i") { } }
                }
            }
        listOf("c0", "c1", "c2").map { r.node(it).w } shouldBe listOf(34, 33, 33)
    }

    @Test
    fun fixedAndHug() {
        val r =
            layoutOf {
                row(spacing = Spacing.None, id = "r") {
                    box(id = "f", w = 70)
                    text(content = "abcd", id = "h")
                }
            }
        r.node("f").w shouldBe 70
        r.node("h").w shouldBe 32
        r.node("h").x shouldBe r.node("f").x + 70
    }

    @Test
    fun rowArrange() {
        fun xs(a: MainArrange): List<Int> {
            val r =
                layoutOf {
                    row(width = fixed(dp = 400), spacing = Spacing.None, arrange = a, id = "r") {
                        box(id = "a")
                        box(id = "b")
                    }
                }
            val base = r.node("r").x
            return listOf(r.node("a").x - base, r.node("b").x - base)
        }
        xs(MainArrange.Start) shouldBe listOf(0, 50)
        xs(MainArrange.Center) shouldBe listOf(150, 200)
        xs(MainArrange.End) shouldBe listOf(300, 350)
        xs(MainArrange.SpaceBetween) shouldBe listOf(0, 350)
    }

    @Test
    fun columnArrange() {
        fun ys(a: MainArrange): List<Int> {
            val r =
                layoutOf {
                    column(height = fixed(dp = 100), spacing = Spacing.None, arrange = a, id = "c") {
                        box(id = "a")
                        box(id = "b")
                    }
                }
            val base = r.node("c").y
            return listOf(r.node("a").y - base, r.node("b").y - base)
        }
        ys(MainArrange.Start) shouldBe listOf(0, 20)
        ys(MainArrange.Center) shouldBe listOf(30, 50)
        ys(MainArrange.End) shouldBe listOf(60, 80)
        ys(MainArrange.SpaceBetween) shouldBe listOf(0, 80)
    }

    @Test
    fun rowCrossAlign() {
        fun y(a: CrossAlign): Int {
            val r =
                layoutOf {
                    row(height = fixed(dp = 100), align = a, id = "r") { box(id = "a") }
                }
            return r.node("a").y - r.node("r").y
        }
        y(CrossAlign.Start) shouldBe 0
        y(CrossAlign.Center) shouldBe 40
        y(CrossAlign.End) shouldBe 80
        y(CrossAlign.Stretch) shouldBe 0
    }

    @Test
    fun rowStretchStretchesStretchableChildren() {
        val r =
            layoutOf {
                row(height = fixed(dp = 100), align = CrossAlign.Stretch, id = "r") {
                    column(width = fixed(dp = 50), id = "stch") {}
                }
            }
        r.node("stch").h shouldBe 100
    }

    @Test
    fun columnCrossAlign() {
        fun x(a: CrossAlign): Int {
            val r =
                layoutOf {
                    column(width = fixed(dp = 200), align = a, id = "c") { box(id = "a") }
                }
            return r.node("a").x - r.node("c").x
        }
        x(CrossAlign.Start) shouldBe 0
        x(CrossAlign.Center) shouldBe 75
        x(CrossAlign.End) shouldBe 150
        x(CrossAlign.Stretch) shouldBe 0
    }

    @Test
    fun columnStretchWidensHugChildren() {
        val r =
            layoutOf {
                column(width = fixed(dp = 200), align = CrossAlign.Stretch, id = "c") { text(content = "x", id = "t") }
            }
        r.node("t").w shouldBe 200
        val start =
            layoutOf {
                column(width = fixed(dp = 200), align = CrossAlign.Start, id = "c") { text(content = "x", id = "t") }
            }
        start.node("t").w shouldBe 8
    }

    @Test
    fun gridRowsFollowColumns() {
        val r =
            layoutOf {
                section(
                    layout =
                        dev.kuml.ui.SectionLayout
                            .Grid(2),
                    spacing = Spacing.S,
                    id = "g",
                ) {
                    repeat(3) { column(id = "k$it") { text(content = "t$it") } }
                }
            }
        r.node("k0").y shouldBe r.node("k1").y
        (r.node("k2").y > r.node("k0").y) shouldBe true
        r.node("k2").x shouldBe r.node("k0").x
        (r.node("k0").w + r.node("k1").w + 8) shouldBe r.node("g/grid").w
    }
}
