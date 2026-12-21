package dev.kuml.ui.dsl

import dev.kuml.ui.A11yRole
import dev.kuml.ui.Dimension
import dev.kuml.ui.LiveRegion
import dev.kuml.ui.SectionLayout
import dev.kuml.ui.UiSize
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.matchers.shouldBe
import kotlin.test.Test

class HelpersTest {
    @Test
    fun sizes() {
        hug shouldBe UiSize.Hug
        fill() shouldBe UiSize.Fill(weight = 1)
        fill(weight = 2) shouldBe UiSize.Fill(weight = 2)
        fixed(token = Dimension.L) shouldBe UiSize.FixedToken(token = Dimension.L)
        fixed(dp = 120) shouldBe UiSize.FixedDp(dp = 120)
    }

    @Test
    fun invalidSizesFailInTheModelConstructor() {
        shouldThrow<IllegalArgumentException> { fill(weight = 0) }
        shouldThrow<IllegalArgumentException> { fixed(dp = 0) }
    }

    @Test
    fun gridIsNotValidatedHere() {
        grid(columns = 3) shouldBe SectionLayout.Grid(columns = 3)
        grid(columns = 0) shouldBe SectionLayout.Grid(columns = 0)
    }

    @Test
    fun a11ySetsOnlyGivenFields() {
        a11y() shouldBe A11yOverride()
        val a = a11y(role = A11yRole.Region, label = "L", focusable = false, liveRegion = LiveRegion.Polite)
        a.role shouldBe A11yRole.Region
        a.label shouldBe "L"
        a.focusable shouldBe false
        a.liveRegion shouldBe LiveRegion.Polite
        a.description shouldBe null
        a.tabIndex shouldBe null
        a.readingOrder shouldBe null
        a.hidden shouldBe null
    }

    @Test
    fun a11yOverrideIsDistinctFromTheDefaultPlaceholder() {
        // focusable = false must stay visible as an author setting, not vanish into a placeholder.
        a11y(focusable = false).focusable shouldBe false
        a11y().focusable shouldBe null
    }
}
