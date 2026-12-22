package dev.kuml.ui.layout

import dev.kuml.ui.MainArrange
import dev.kuml.ui.layout.internal.arrangeOffsets
import dev.kuml.ui.layout.internal.distribute
import io.kotest.matchers.shouldBe
import kotlin.test.Test

class DistributeTest {
    @Test
    fun equalWeightsGiveRemainderToLowestIndexes() {
        distribute(rest = 100, weights = listOf(1, 1, 1)) shouldBe listOf(34, 33, 33)
    }

    @Test
    fun weightedDistribution() {
        distribute(rest = 448, weights = listOf(3, 1)) shouldBe listOf(336, 112)
        distribute(rest = 10, weights = listOf(3, 1, 1)).sum() shouldBe 10
    }

    @Test
    fun negativeRestIsZero() {
        distribute(rest = -5, weights = listOf(1, 2)) shouldBe listOf(0, 0)
    }

    @Test
    fun arrangeOffsetsFloorAndSpread() {
        arrangeOffsets(arrange = MainArrange.Start, free = 10, count = 3).start shouldBe 0
        arrangeOffsets(arrange = MainArrange.Center, free = 11, count = 3).start shouldBe 5
        arrangeOffsets(arrange = MainArrange.End, free = 11, count = 3).start shouldBe 11
        val sb = arrangeOffsets(arrange = MainArrange.SpaceBetween, free = 7, count = 4)
        listOf(1, 2, 3).map { sb.extraBefore(it) } shouldBe listOf(3, 2, 2)
        arrangeOffsets(arrange = MainArrange.SpaceBetween, free = 7, count = 1).extraBefore(1) shouldBe 0
    }
}
